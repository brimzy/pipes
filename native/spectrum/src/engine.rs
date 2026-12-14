use super::*;
use jni::objects::{JByteBuffer, JIntArray, JString};

#[derive(Default, Clone, Copy)]
struct Peak {
    b0: f32,
    b1: f32,
    b2: f32,
    a2: f32,
    z1: [f32; 2],
    z2: [f32; 2],
}
impl Peak {
    fn tune(&mut self, hz: f32, db: f32, rate: f32) {
        let w = TAU * hz / rate;
        let a = 10f32.powf(db / 40.);
        let alpha = w.sin() / 2.8;
        let norm = 1. / (1. + alpha / a);
        self.b0 = (1. + alpha * a) * norm;
        self.b1 = -2. * w.cos() * norm;
        self.b2 = (1. - alpha * a) * norm;
        self.a2 = (1. - alpha / a) * norm;
        self.z1 = [0.; 2];
        self.z2 = [0.; 2];
    }
    fn filter(&mut self, x: f32, c: usize) -> f32 {
        let y = self.b0 * x + self.z1[c];
        self.z1[c] = self.b1 * (x - y) + self.z2[c];
        self.z2[c] = self.b2 * x - self.a2 * y;
        y
    }
}

struct Engine {
    spectrum: Spectrum,
    cursor: usize,
    remaining: usize,
    filters: [Peak; 10],
    settings: [f32; 14],
    rate: i32,
    rms: f32,
    gain: f32,
    sensitivity: f32,
    envelope: [f32; 49],
}
impl Engine {
    fn new() -> Self {
        Self {
            spectrum: Spectrum::new(),
            cursor: 0,
            remaining: SIZE,
            filters: [Peak::default(); 10],
            settings: [0.; 14],
            rate: 0,
            rms: 0.01,
            gain: 1.,
            sensitivity: 1.,
            envelope: [0.; 49],
        }
    }
    fn analyze(&mut self, l: f32, r: f32) -> bool {
        let s = &mut self.spectrum;
        s.left[self.cursor] = l;
        s.right[self.cursor] = r;
        self.cursor = (self.cursor + 1) % SIZE;
        self.remaining -= 1;
        if self.remaining != 0 {
            return false;
        }
        self.remaining = SIZE / 2;
        s.transform(self.cursor);
        s.update_bands(self.rate);
        let dt = (SIZE / 2) as f32 / self.rate as f32;
        let peak = s.bands.iter().copied().fold(0., f32::max);
        let target = if peak > 0.12 {
            (0.85 / peak).clamp(0.9, 1.65)
        } else {
            1.
        };
        self.sensitivity += (target - self.sensitivity) * (1. - (-dt / 0.45).exp());
        let drive = s.artwork_drive();
        for (i, v) in self.envelope.iter_mut().enumerate() {
            let next = if i == 48 {
                drive
            } else {
                (s.bands[i] * self.sensitivity).min(1.)
            };
            let time = if next > *v { 0.012 } else { 0.105 };
            *v += (next - *v) * (1. - (-dt / time).exp());
        }
        true
    }
    fn configure(&mut self, rate: i32, p: [f32; 14]) {
        if self.settings != p || self.rate != rate {
            self.rate = rate;
            self.settings = p;
            for (i, f) in self.filters.iter_mut().enumerate() {
                let hz = 31.25 * (1 << i) as f32;
                f.tune(hz.min(rate as f32 * 0.47), p[i], rate as f32);
            }
        }
    }
    fn effects(&mut self, mut pair: [f32; 2], alpha: f32, pre: f32) -> [f32; 2] {
        let p = self.settings;
        let mid = (pair[0] + pair[1]) * 0.5;
        let side = (pair[0] - pair[1]) * 0.5 * p[11];
        pair = [mid + side, mid - side];
        for (c, x) in pair.iter_mut().enumerate() {
            for (i, f) in self.filters.iter_mut().enumerate() {
                if p[i] != 0. {
                    *x = f.filter(*x, c);
                }
            }
        }
        self.rms += alpha * ((pair[0] * pair[0] + pair[1] * pair[1]) * 0.5 - self.rms);
        let target = if p[12] > 0. && self.rms > 0.00001 {
            (0.12 / self.rms.sqrt()).clamp(0.35, 2.)
        } else {
            1.
        };
        self.gain += alpha * (target - self.gain);
        for x in &mut pair {
            *x *= pre * self.gain;
            if x.abs() > 0.9 {
                *x = x.signum() * (0.9 + 0.1 * ((x.abs() - 0.9) * 10.).tanh());
            }
        }
        pair
    }
    fn process(&mut self, bytes: &mut [u8], channels: usize, rate: i32, p: [f32; 14]) -> bool {
        self.configure(rate, p);
        let enabled = p[13] > 0. && channels <= 2;
        let mut changed = false;
        let alpha = 1. / (rate as f32 * 0.4);
        let pre = 10f32.powf(p[10] / 20.);
        for frame in bytes.chunks_exact_mut(2 * channels) {
            let mut pair = [0.; 2];
            for (i, b) in frame.chunks_exact(2).enumerate() {
                pair[i % 2] += i16::from_le_bytes([b[0], b[1]]) as f32 / 32768.;
            }
            pair[0] /= channels.div_ceil(2) as f32;
            pair[1] = if channels == 1 {
                pair[0]
            } else {
                pair[1] / (channels / 2) as f32
            };
            if enabled {
                pair = self.effects(pair, alpha, pre);
                for (x, b) in pair.iter().zip(frame.chunks_exact_mut(2)) {
                    b.copy_from_slice(&((*x * 32768.).round() as i16).to_le_bytes());
                }
                if channels == 1 {
                    pair[1] = pair[0];
                }
            }
            changed |= self.analyze(pair[0], pair[1]);
        }
        changed
    }
}
thread_local! {static ENGINE:RefCell<Engine>=RefCell::new(Engine::new());}

#[no_mangle]
pub extern "system" fn Java_com_nazcarbon_music_NativeSpectrum_pcm(
    env: JNIEnv,
    _: JObject,
    buffer: JByteBuffer,
    len: jint,
    channels: jint,
    rate: jint,
    settings: JFloatArray,
    out: JFloatArray,
    reset: jboolean,
) -> jint {
    if !(1..=32).contains(&channels) || rate < 8000 || len <= 0 || len % (channels * 2) != 0 {
        return -1;
    }
    let Ok(addr) = env.get_direct_buffer_address(&buffer) else {
        return -1;
    };
    if env.get_direct_buffer_capacity(&buffer).unwrap_or(0) < len as usize {
        return -1;
    }
    let mut p = [0.; 14];
    if env.get_float_array_region(settings, 0, &mut p).is_err() {
        return -1;
    }
    // The processor owns this direct output buffer exclusively until this call returns.
    let bytes = unsafe { std::slice::from_raw_parts_mut(addr, len as usize) };
    ENGINE.with(|cell| {
        let mut e = cell.borrow_mut();
        if reset != JNI_FALSE {
            *e = Engine::new();
        }
        if e.process(bytes, channels as usize, rate, p)
            && env.set_float_array_region(out, 0, &e.envelope).is_ok()
        {
            1
        } else {
            0
        }
    })
}

use crate::peaks::pipes_peaks;
#[no_mangle]
pub extern "system" fn Java_com_nazcarbon_music_NativeSpectrum_peaks(
    env: JNIEnv,
    _: JObject,
    b: JByteBuffer,
    len: jint,
    ch: jint,
    start: i64,
    total: i64,
    out: JFloatArray,
) {
    let Ok(ptr) = env.get_direct_buffer_address(&b) else {
        return;
    };
    if len <= 0
        || ch <= 0
        || start < 0
        || total <= 0
        || env.get_direct_buffer_capacity(&b).unwrap_or(0) < len as usize
        || ptr.align_offset(2) != 0
    {
        return;
    }
    let mut peaks = [0.; 256];
    if env.get_float_array_region(&out, 0, &mut peaks).is_err() {
        return;
    }
    unsafe {
        pipes_peaks(
            ptr.cast(),
            len as usize / 2,
            ch as usize,
            start as u64,
            total as u64,
            peaks.as_mut_ptr(),
            256,
        )
    }
    let _ = env.set_float_array_region(out, 0, &peaks);
}
#[no_mangle]
pub extern "system" fn Java_com_nazcarbon_music_NativeSpectrum_search<'a>(
    mut env: JNIEnv<'a>,
    _: JObject,
    index: JByteBuffer,
    query: JString,
) -> JIntArray<'a> {
    let Ok(ptr) = env.get_direct_buffer_address(&index) else {
        return JIntArray::default();
    };
    let bytes = unsafe {
        std::slice::from_raw_parts(ptr, env.get_direct_buffer_capacity(&index).unwrap_or(0))
    };
    let Ok(q) = env.get_string(&query) else {
        return JIntArray::default();
    };
    let q = String::from(q);
    let terms: Vec<_> = q.split_whitespace().collect();
    let Ok(text) = std::str::from_utf8(bytes) else {
        return JIntArray::default();
    };
    let hits: Vec<_> = text
        .split('\0')
        .enumerate()
        .filter(|(_, row)| terms.iter().all(|t| row.contains(t)))
        .map(|(i, _)| i as i32)
        .collect();
    let Ok(result) = env.new_int_array(hits.len() as i32) else {
        return JIntArray::default();
    };
    let _ = env.set_int_array_region(&result, 0, &hits);
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn bypass_is_bit_exact_across_chunks() {
        let mut e = Engine::new();
        let mut pcm: Vec<u8> = (0..SIZE * 4).map(|i| i as u8).collect();
        let original = pcm.clone();
        assert!(!e.process(&mut pcm[..400], 2, 44100, [0.; 14]));
        assert!(e.process(&mut pcm[400..], 2, 44100, [0.; 14]));
        assert_eq!(pcm, original);
        assert!(e.envelope.iter().all(|x| (0.0..=1.0).contains(x)));
        assert!(e.envelope.iter().any(|x| *x > 0.0));
    }

    #[test]
    fn width_and_limiter() {
        let mut e = Engine::new();
        let mut p = [0.; 14];
        p[13] = 1.;
        p[10] = 12.;
        let mut pcm = [0, 64, 0, 192];
        e.process(&mut pcm, 2, 48000, p);
        assert_eq!(pcm, [0; 4]);
        let mut mono = [0, 64];
        e.process(&mut mono, 1, 48000, p);
        assert!(i16::from_le_bytes(mono) > 30000);
    }

    #[test]
    fn peaks_span_buffers() {
        let mut peaks = [0.; 2];
        for (offset, sample) in [(0, 16384i16), (1, i16::MIN)] {
            unsafe { pipes_peaks(&sample, 1, 1, offset, 2, peaks.as_mut_ptr(), 2) }
        }
        assert_eq!(peaks, [0.5, 1.]);
    }

    #[test]
    fn eq_and_normalization_settle() {
        let mut e = Engine::new();
        let mut p = [3.; 14];
        p[11] = 1.;
        let mut pcm: Vec<u8> = (0..96000)
            .flat_map(|i| ((20000. * (i as f32 * TAU * 1000. / 48000.).sin()) as i16).to_le_bytes())
            .collect();
        e.process(&mut pcm, 1, 48000, p);
        assert!(e.gain < 0.6);
        assert!(e.envelope.iter().all(|x| x.is_finite()));
    }
}

// Each Apple audio tap owns an independent engine, including during overlaps.
#[no_mangle]
pub extern "C" fn pipes_create() -> *mut std::ffi::c_void {
    Box::into_raw(Box::new(Engine::new())).cast()
}

#[no_mangle]
pub unsafe extern "C" fn pipes_destroy(ptr: *mut std::ffi::c_void) {
    if !ptr.is_null() {
        drop(Box::from_raw(ptr.cast::<Engine>()));
    }
}

// Core Audio supplies either planar Float32 or a single interleaved buffer.
// All channel pointers and the settings snapshot are valid during this callback.
#[no_mangle]
pub unsafe extern "C" fn pipes_render(
    ptr: *mut std::ffi::c_void,
    left: *mut f32,
    right: *mut f32,
    stride: usize,
    frames: usize,
    rate: i32,
    controls: *const f32,
    levels: *mut f32,
) -> bool {
    if ptr.is_null()
        || left.is_null()
        || !(1..=2).contains(&stride)
        || rate < 8000
        || controls.is_null()
        || levels.is_null()
    {
        return false;
    }
    let e = &mut *ptr.cast::<Engine>();
    let p = *(controls.cast::<[f32; 14]>());
    e.configure(rate, p);
    let alpha = 1. / (rate as f32 * 0.4);
    let pre = 10f32.powf(p[10] / 20.);
    let mut changed = false;
    for i in 0..frames {
        let j = i * stride;
        let l = *left.add(j);
        let r = if right.is_null() { l } else { *right.add(j) };
        let mut pair = [l, r];
        if p[13] > 0. {
            pair = e.effects(pair, alpha, pre);
            *left.add(j) = pair[0];
            if !right.is_null() {
                *right.add(j) = pair[1];
            }
        }
        changed |= e.analyze(pair[0], pair[1]);
    }
    if changed {
        std::ptr::copy_nonoverlapping(e.envelope.as_ptr(), levels, 49);
    }
    changed
}

#[test]
fn apple_float_bypass_and_width() {
    let mut samples = [0.5f32; SIZE * 2];
    for x in samples.chunks_mut(2) {
        x[1] = -0.5;
    }
    let original = samples;
    let engine = pipes_create();
    let mut p = [0.; 14];
    let mut levels = [0.; 49];
    unsafe {
        let l = samples.as_mut_ptr();
        assert!(pipes_render(
            engine,
            l,
            l.add(1),
            2,
            SIZE,
            48000,
            p.as_ptr(),
            levels.as_mut_ptr()
        ));
        assert_eq!(samples, original);
        p[13] = 1.;
        pipes_render(
            engine,
            l,
            l.add(1),
            2,
            SIZE,
            48000,
            p.as_ptr(),
            levels.as_mut_ptr(),
        );
        assert!(samples.iter().all(|x| *x == 0.));
        pipes_destroy(engine);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_nazcarbon_music_NativeSpectrum_features(
    env: JNIEnv,
    _: JObject,
    pcm: JByteBuffer,
    len: jint,
    ch: jint,
    start: i64,
    rate: jint,
    features: JByteBuffer,
) {
    let Ok(ptr) = env.get_direct_buffer_address(&pcm) else {
        return;
    };
    let Ok(out) = env.get_direct_buffer_address(&features) else {
        return;
    };
    if len <= 0
        || ch <= 0
        || rate < 8000
        || start < 0
        || env.get_direct_buffer_capacity(&pcm).unwrap_or(0) < len as usize
        || env.get_direct_buffer_capacity(&features).unwrap_or(0) < crate::peaks::FEATURES * 4
        || ptr.align_offset(2) != 0
        || out.align_offset(4) != 0
    {
        return;
    }
    unsafe {
        crate::peaks::pipes_features(
            ptr.cast(),
            len as usize / 2,
            ch as usize,
            start as u64,
            rate as u32,
            out.cast(),
        )
    }
}
#[no_mangle]
pub extern "system" fn Java_com_nazcarbon_music_NativeSpectrum_similarity(
    env: JNIEnv,
    _: JObject,
    a: JByteBuffer,
    b: JByteBuffer,
) -> f32 {
    let mut ptrs = [std::ptr::null(); 2];
    for (i, buf) in [&a, &b].iter().enumerate() {
        let Ok(ptr) = env.get_direct_buffer_address(buf) else {
            return 0.;
        };
        if env.get_direct_buffer_capacity(buf).unwrap_or(0) < crate::peaks::FEATURES * 4
            || ptr.align_offset(4) != 0
        {
            return 0.;
        }
        ptrs[i] = ptr.cast::<f32>();
    }
    unsafe { crate::peaks::pipes_similarity(ptrs[0], ptrs[1]) }
}

// Equal-power gains for uncorrelated recordings. Use mirrored progress for fade-out.
#[no_mangle]
pub extern "C" fn pipes_fade(progress: f32) -> f32 {
    (progress.clamp(0., 1.) * std::f32::consts::FRAC_PI_2).sin()
}

#[no_mangle]
pub extern "system" fn Java_com_nazcarbon_music_NativeSpectrum_fade(
    _: JNIEnv,
    _: JObject,
    progress: f32,
) -> f32 {
    pipes_fade(progress)
}

#[test]
fn constant_power_through_overlap() {
    for i in 0..=100 {
        let t = i as f32 / 100.;
        assert!((pipes_fade(t).powi(2) + pipes_fade(1. - t).powi(2) - 1.).abs() < 0.00001);
    }
}

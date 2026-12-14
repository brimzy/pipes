mod engine;
mod peaks;
use jni::objects::{JFloatArray, JObject};
use jni::sys::{jboolean, jint, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use rustfft::{num_complex::Complex, Fft, FftPlanner};
use std::cell::RefCell;
use std::f32::consts::TAU;
use std::sync::Arc;

const SIZE: usize = 2048;
const BAND_COUNT: usize = 48;

#[derive(Default)]
struct Rhythm {
    previous: f32,
    novelty: f32,
    baseline: f32,
    cooldown: f32,
    pulse: f32,
}

impl Rhythm {
    // A kick is a sharp rise above recent bass levels, not sustained loudness.
    fn advance(&mut self, bass: f32, energy: f32, seconds: f32) -> f32 {
        self.cooldown -= seconds;
        self.pulse *= (-seconds / 0.12).exp();
        let rise = (bass - self.previous).max(0.);
        // Track recent onsets so quiet kicks remain visible and busy bass does not retrigger constantly.
        let threshold = (self.novelty * 2.4).clamp(0.028, 0.14);
        self.novelty += (rise - self.novelty) * (1. - (-seconds / 0.6).exp());
        if self.cooldown <= 0.0 && bass > self.baseline + threshold && rise > threshold {
            self.pulse = 1.0;
            self.cooldown = 0.18;
        }
        self.previous = bass;
        self.baseline += (bass - self.baseline) * (1.0 - (-seconds / 0.35).exp());
        0.45 * self.pulse + 0.4 * bass * bass + 0.15 * energy
    }
}

struct Spectrum {
    rhythm: Rhythm,
    fft: Arc<dyn Fft<f32>>,
    scratch: Vec<Complex<f32>>,
    input: Vec<Complex<f32>>,
    window: Vec<f32>,
    left: Vec<f32>,
    right: Vec<f32>,
    power: Vec<f32>,
    sample_rate: i32,
    band_bins: [(usize, usize); BAND_COUNT],
    bands: [f32; BAND_COUNT],
}

impl Spectrum {
    fn new() -> Self {
        let fft = FftPlanner::new().plan_fft_forward(SIZE);
        Self {
            rhythm: Rhythm::default(),
            scratch: vec![Complex::default(); fft.get_inplace_scratch_len()],
            fft,
            input: vec![Complex::default(); SIZE],
            window: (0..SIZE)
                .map(|i| 0.5 - 0.5 * (TAU * i as f32 / (SIZE - 1) as f32).cos())
                .collect(),
            left: vec![0.0; SIZE],
            right: vec![0.0; SIZE],
            power: vec![0.0; SIZE / 2],
            sample_rate: 0,
            band_bins: [(0, 0); BAND_COUNT],
            bands: [0.0; BAND_COUNT],
        }
    }

    fn transform(&mut self, cursor: usize) {
        // Pack two real channels into one complex FFT.
        for (i, bin) in self.input.iter_mut().enumerate() {
            let index = (cursor + i) % SIZE;
            *bin = Complex::new(f32::from(self.left[index]), f32::from(self.right[index]))
                * self.window[i];
        }
        self.fft
            .process_with_scratch(&mut self.input, &mut self.scratch);
        self.power[0] = self.input[0].norm_sqr();
        // The mirrored bins cancel the cross term, leaving combined stereo power.
        for i in 1..self.power.len() {
            self.power[i] = (self.input[i].norm_sqr() + self.input[SIZE - i].norm_sqr()) * 0.5;
        }
    }

    fn artwork_drive(&mut self) -> f32 {
        let rate = self.sample_rate as f32;
        let last = (160.0 * SIZE as f32 / rate) as usize;
        let mut bass = 0.0;
        let mut total = 0.0;
        for (i, &power) in self.power.iter().enumerate().skip(1) {
            total += power;
            if i <= last {
                bass += power;
            }
        }
        // Normalize stereo Hann-windowed power, then compress the dynamic range.
        let level = |power: f32| {
            (power * 8.0 / (3.0 * (SIZE * SIZE) as f32))
                .sqrt()
                .sqrt()
                .min(1.0) as f32
        };
        self.rhythm
            .advance(level(bass), level(total), (SIZE / 2) as f32 / rate)
    }

    fn update_bands(&mut self, sample_rate: i32) {
        if self.sample_rate != sample_rate {
            self.sample_rate = sample_rate;
            let rate = sample_rate as f32;
            let low = 40.0_f32.max(rate / SIZE as f32);
            let high = 16000.0_f32.min(rate / 2.0);
            let edge = |band| {
                low * (high / low).powf(band as f32 / BAND_COUNT as f32) * SIZE as f32 / rate
            };
            let last_bin = self.power.len() - 1;
            for (band, (first, last)) in self.band_bins.iter_mut().enumerate() {
                *first = (edge(band).floor() as usize).clamp(1, last_bin);
                *last = (edge(band + 1).ceil() as usize).clamp(*first, last_bin);
            }
        }

        for (value, &(first, last)) in self.bands.iter_mut().zip(&self.band_bins) {
            let peak = self.power[first..=last].iter().copied().fold(0.0, f32::max);
            let magnitude = (peak / 2.0).sqrt() * 4.0 / SIZE as f32;
            let db = 20.0 * magnitude.max(1e-7).log10();
            *value = (((db + 66.0) / 60.0) as f32).clamp(0.0, 1.0);
        }
    }
}

thread_local! {
    static SPECTRUM: RefCell<Spectrum> = RefCell::new(Spectrum::new());
}

#[no_mangle]
pub extern "system" fn Java_com_nazcarbon_music_NativeSpectrum_transform(
    env: JNIEnv,
    _receiver: JObject,
    left: JFloatArray,
    right: JFloatArray,
    cursor: jint,
    sample_rate: jint,
    output: JFloatArray,
    reset: jboolean,
) -> jboolean {
    if !(0..SIZE as jint).contains(&cursor) || sample_rate <= 0 {
        return JNI_FALSE;
    }
    let result = SPECTRUM.with(|analyzer| {
        let mut analyzer = analyzer.borrow_mut();
        env.get_float_array_region(left, 0, &mut analyzer.left)?;
        env.get_float_array_region(right, 0, &mut analyzer.right)?;
        analyzer.transform(cursor as usize);
        analyzer.update_bands(sample_rate);
        if reset != JNI_FALSE {
            analyzer.rhythm = Rhythm::default();
        }
        let drive = analyzer.artwork_drive();
        env.set_float_array_region(&output, 0, &analyzer.bands)?;
        env.set_float_array_region(output, BAND_COUNT as jint, &[drive])
    });
    if result.is_ok() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn kicks_decay_and_rearm_after_silence() {
        let mut rhythm = Rhythm::default();
        assert_eq!(rhythm.advance(0.0, 0.0, 0.02), 0.0);
        let kick = rhythm.advance(0.7, 0.7, 0.02);
        for _ in 0..25 {
            rhythm.advance(0.7, 0.7, 0.02);
        }
        assert!(rhythm.advance(0.7, 0.7, 0.02) < kick - 0.4);
        for _ in 0..30 {
            rhythm.advance(0.0, 0.0, 0.02);
        }
        assert_eq!(rhythm.advance(0.7, 0.7, 0.02), kick);
    }

    #[test]
    fn separates_stereo_frequencies_in_a_wrapped_window() {
        let mut spectrum = Spectrum::new();
        let cursor = 317;
        let bin = 43;
        let other_bin = 117;
        for i in 0..SIZE {
            let index = (cursor + i) % SIZE;
            spectrum.left[index] = (TAU * bin as f32 * i as f32 / SIZE as f32).sin() as f32;
            spectrum.right[index] =
                (0.5 * (TAU * other_bin as f32 * i as f32 / SIZE as f32).cos()) as f32;
        }
        spectrum.transform(cursor);
        let expected = (SIZE - 1) as f32 / 4.0;
        assert!((spectrum.power[bin].sqrt() - expected).abs() < 0.01);
        assert!((spectrum.power[other_bin].sqrt() - expected * 0.5).abs() < 0.01);
    }
}

use jni::objects::{JDoubleArray, JFloatArray, JObject};
use jni::sys::{jboolean, jint, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use rustfft::{num_complex::Complex, Fft, FftPlanner};
use std::cell::RefCell;
use std::f64::consts::TAU;
use std::sync::Arc;

const SIZE: usize = 2048;

struct Spectrum {
    fft: Arc<dyn Fft<f64>>,
    scratch: Vec<Complex<f64>>,
    input: Vec<Complex<f64>>,
    window: Vec<f64>,
    left: Vec<f32>,
    right: Vec<f32>,
    power: Vec<f64>,
}

impl Spectrum {
    fn new() -> Self {
        let fft = FftPlanner::new().plan_fft_forward(SIZE);
        Self {
            scratch: vec![Complex::default(); fft.get_inplace_scratch_len()],
            fft,
            input: vec![Complex::default(); SIZE],
            window: (0..SIZE)
                .map(|i| 0.5 - 0.5 * (TAU * i as f64 / (SIZE - 1) as f64).cos())
                .collect(),
            left: vec![0.0; SIZE],
            right: vec![0.0; SIZE],
            power: vec![0.0; SIZE / 2],
        }
    }

    fn transform(&mut self, cursor: usize) {
        // Pack two real channels into one complex FFT.
        for (i, bin) in self.input.iter_mut().enumerate() {
            let index = (cursor + i) % SIZE;
            *bin = Complex::new(f64::from(self.left[index]), f64::from(self.right[index]))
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
    output: JDoubleArray,
) -> jboolean {
    if !(0..SIZE as jint).contains(&cursor) {
        return JNI_FALSE;
    }
    let result = SPECTRUM.with(|analyzer| {
        let mut analyzer = analyzer.borrow_mut();
        env.get_float_array_region(left, 0, &mut analyzer.left)?;
        env.get_float_array_region(right, 0, &mut analyzer.right)?;
        analyzer.transform(cursor as usize);
        env.set_double_array_region(output, 0, &analyzer.power)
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
    fn separates_stereo_frequencies_in_a_wrapped_window() {
        let mut spectrum = Spectrum::new();
        let cursor = 317;
        let bin = 43;
        let other_bin = 117;
        for i in 0..SIZE {
            let index = (cursor + i) % SIZE;
            spectrum.left[index] = (TAU * bin as f64 * i as f64 / SIZE as f64).sin() as f32;
            spectrum.right[index] =
                (0.5 * (TAU * other_bin as f64 * i as f64 / SIZE as f64).cos()) as f32;
        }
        spectrum.transform(cursor);
        let expected = (SIZE - 1) as f64 / 4.0;
        assert!((spectrum.power[bin].sqrt() - expected).abs() < 0.01);
        assert!((spectrum.power[other_bin].sqrt() - expected * 0.5).abs() < 0.01);
    }
}

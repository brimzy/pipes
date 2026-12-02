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
    samples: Vec<f32>,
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
            samples: vec![0.0; SIZE],
            power: vec![0.0; SIZE / 2],
        }
    }

    fn accumulate(&mut self, cursor: usize) {
        for (i, bin) in self.input.iter_mut().enumerate() {
            *bin = Complex::new(
                f64::from(self.samples[(cursor + i) % SIZE]) * self.window[i],
                0.0,
            );
        }
        self.fft
            .process_with_scratch(&mut self.input, &mut self.scratch);
        for (power, bin) in self.power.iter_mut().zip(&self.input) {
            *power += bin.norm_sqr();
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
        analyzer.power.fill(0.0);
        for channel in [left, right] {
            env.get_float_array_region(channel, 0, &mut analyzer.samples)?;
            analyzer.accumulate(cursor as usize);
        }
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
    fn accumulates_stereo_power_at_the_expected_bin_for_a_wrapped_window() {
        let mut spectrum = Spectrum::new();
        let cursor = 317;
        let bin = 43;
        for i in 0..SIZE {
            spectrum.samples[(cursor + i) % SIZE] =
                (TAU * bin as f64 * i as f64 / SIZE as f64).sin() as f32;
        }
        spectrum.accumulate(cursor);
        spectrum
            .samples
            .iter_mut()
            .for_each(|sample| *sample *= 0.5);
        spectrum.accumulate(cursor);
        let peak = spectrum.power.iter().copied().fold(0.0, f64::max);
        assert_eq!(peak, spectrum.power[bin]);
        assert!((peak.sqrt() - (SIZE - 1) as f64 / 4.0 * 1.25_f64.sqrt()).abs() < 0.01);
    }
}

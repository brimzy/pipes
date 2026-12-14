// Same peak extraction for Android decoder output and AVAudioFile on iOS.
#[no_mangle]
pub unsafe extern "C" fn pipes_peaks(
    samples: *const i16,
    n: usize,
    channels: usize,
    start: u64,
    total: u64,
    out: *mut f32,
    count: usize,
) {
    if channels == 0 || total == 0 || count == 0 || samples.is_null() || out.is_null() {
        return;
    }
    let peaks = std::slice::from_raw_parts_mut(out, count);
    for (i, frame) in std::slice::from_raw_parts(samples, n)
        .chunks_exact(channels)
        .enumerate()
    {
        let index = ((start + i as u64) * count as u64 / total).min(count as u64 - 1) as usize;
        for x in frame {
            peaks[index] = peaks[index].max(x.unsigned_abs() as f32 / 32768.);
        }
    }
}

// One minute of 100 ms energy and high-frequency energy measurements.
// Accumulating by absolute frame makes this independent of decoder buffer sizes.
pub const FEATURES: usize = 1200;
#[no_mangle]
pub unsafe extern "C" fn pipes_features(
    samples: *const i16,
    n: usize,
    channels: usize,
    start: u64,
    rate: u32,
    out: *mut f32,
) {
    if channels == 0 || rate < 8000 || out.is_null() || samples.is_null() {
        return;
    }
    let features = &mut *out.cast::<[f32; FEATURES]>();
    let mut prev = 0.;
    for (i, frame) in std::slice::from_raw_parts(samples, n)
        .chunks_exact(channels)
        .enumerate()
    {
        let bin = ((start + i as u64) * 10 / rate as u64) as usize;
        if bin >= FEATURES / 2 {
            break;
        }
        let x = frame[0] as f32 / 32768.;
        features[bin * 2] += x * x;
        if i > 0 {
            features[bin * 2 + 1] += (x - prev) * (x - prev);
        }
        prev = x;
    }
}

// Compare changes in energy, allowing up to two seconds of leading padding.
// Require sufficient variation in both dimensions to reject silence and steady tones.
fn similarity(a: &[f32], b: &[f32]) -> f32 {
    fn slopes(x: &[f32]) -> [f32; FEATURES] {
        let mut result = [0.; FEATURES];
        for i in 2..FEATURES {
            if x[i].min(x[i - 2]) > 0.001 {
                result[i] = (x[i] / x[i - 2]).ln().clamp(-2., 2.);
            }
        }
        result
    }
    let a = slopes(a);
    let b = slopes(b);
    let mut best = 0f32;
    for offset in -20i32..=20 {
        let mut total = 0.;
        for band in 0..2 {
            let (mut dot, mut aa, mut bb) = (0f32, 0f32, 0f32);
            for i in 21..580 {
                let x = a[2 * i + band];
                let y = b[2 * (i as i32 + offset) as usize + band];
                dot += x * y;
                aa += x * x;
                bb += y * y;
            }
            if aa > 12. && bb > 12. {
                total += 0.5 * dot / (aa * bb).sqrt();
            }
        }
        best = best.max(total);
    }
    best
}

#[no_mangle]
pub unsafe extern "C" fn pipes_similarity(a: *const f32, b: *const f32) -> f32 {
    if a.is_null() || b.is_null() {
        return 0.;
    }
    similarity(
        std::slice::from_raw_parts(a, FEATURES),
        std::slice::from_raw_parts(b, FEATURES),
    )
}

#[test]
fn matches_gain_and_padding_but_rejects_silence_and_different_rhythms() {
    let mut a = [0.; FEATURES];
    let mut b = [0.; FEATURES];
    let mut c = [0.; FEATURES];
    for i in 0..FEATURES - 8 {
        a[i] = ((i * 379 % 173) as f32).sin() + 1.1;
        b[i + 8] = a[i] * 0.24;
        c[i] = ((i * 271 % 137) as f32).cos() + 1.1;
    }
    assert!(similarity(&a, &b) > 0.98);
    assert!(similarity(&a, &c) < 0.7);
    assert_eq!(similarity(&a, &[0.; FEATURES]), 0.);
}

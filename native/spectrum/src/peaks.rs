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

#include <stdint.h>
#include <stddef.h>
void pipes_peaks(const int16_t *samples, size_t n, size_t channels, uint64_t start,
                 uint64_t total, float *out, size_t count);

#import <AVFoundation/AVFoundation.h>
void pipes_attach(AVPlayerItem *item);
void pipes_controls(const float *values);
void pipes_levels(float *values);
void pipes_features(const int16_t *, size_t, size_t, uint64_t, uint32_t, float *);
float pipes_similarity(const float *, const float *);
float pipes_fade(float progress);

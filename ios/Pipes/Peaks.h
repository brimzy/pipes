#include <stdint.h>
#include <stddef.h>
void pipes_peaks(const int16_t *samples, size_t n, size_t channels, uint64_t start,
                 uint64_t total, float *out, size_t count);

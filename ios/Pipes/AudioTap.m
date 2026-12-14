#import "Peaks.h"
#import <MediaToolbox/MediaToolbox.h>
#include <stdatomic.h>

extern void *pipes_create(void);
extern void pipes_destroy(void *);
extern bool pipes_render(void *, float *, float *, size_t, size_t, int32_t, const float *, float *);

typedef struct {
    void *engine;
    int32_t rate;
    UInt32 channels;
} TapState;

// No UI locks or allocations on the render thread.
static _Atomic(float) settings[14], meter[49];
void pipes_controls(const float *values) {
    for (int i = 0; i < 14; i++) atomic_store_explicit(&settings[i], values[i], memory_order_relaxed);
}
void pipes_levels(float *values) {
    for (int i = 0; i < 49; i++) values[i] = atomic_load_explicit(&meter[i], memory_order_relaxed);
}

static void initialize(MTAudioProcessingTapRef tap, void *info, void **storage) {
    TapState *state = calloc(1, sizeof(TapState));
    if (state) state->engine = pipes_create();
    *storage = state;
}
static void finalizeTap(MTAudioProcessingTapRef tap) {
    TapState *state = MTAudioProcessingTapGetStorage(tap);
    if (state) { pipes_destroy(state->engine); free(state); }
}
static void prepareTap(MTAudioProcessingTapRef tap, CMItemCount maxFrames, const AudioStreamBasicDescription *format) {
    TapState *state = MTAudioProcessingTapGetStorage(tap);
    if (!state) return;
    state->rate = 0;
    if (format->mFormatID != kAudioFormatLinearPCM || !(format->mFormatFlags & kAudioFormatFlagIsFloat)
        || format->mBitsPerChannel != 32 || format->mChannelsPerFrame > 2) return;
    state->channels = format->mChannelsPerFrame;
    state->rate = (int32_t)format->mSampleRate;
}
static void processTap(MTAudioProcessingTapRef tap, CMItemCount requested, MTAudioProcessingTapFlags flags,
                       AudioBufferList *buffers, CMItemCount *frames, MTAudioProcessingTapFlags *outFlags) {
    *frames = 0;
    if (MTAudioProcessingTapGetSourceAudio(tap, requested, buffers, outFlags, NULL, frames) != noErr || *frames <= 0) return;
    TapState *state = MTAudioProcessingTapGetStorage(tap);
    if (!state || !state->rate || !buffers->mNumberBuffers) return;
    AudioBuffer *first = &buffers->mBuffers[0];
    size_t stride = first->mNumberChannels;
    float *left = first->mData, *right = NULL;
    if (!left || first->mDataByteSize < sizeof(float) * stride * *frames) return;
    if (state->channels == 2) {
        if (stride == 2) right = left + 1;
        else if (buffers->mNumberBuffers == 2 && buffers->mBuffers[1].mDataByteSize >= sizeof(float) * *frames)
            right = buffers->mBuffers[1].mData;
        if (!right) return;
    }
    float p[14], output[49];
    for (int i = 0; i < 14; i++) p[i] = atomic_load_explicit(&settings[i], memory_order_relaxed);
    if (pipes_render(state->engine, left, right, stride, *frames, state->rate, p, output))
        for (int i = 0; i < 49; i++) atomic_store_explicit(&meter[i], output[i], memory_order_relaxed);
}

void pipes_attach(AVPlayerItem *item) {
    AVAssetTrack *track = [item.asset tracksWithMediaType:AVMediaTypeAudio].firstObject;
    if (!track) return;
    // The SDK packs this structure on four-byte boundaries. Populate it at
    // runtime so the arm64 linker never has to relocate unaligned pointers.
    MTAudioProcessingTapCallbacks callbacks = {0};
    volatile MTAudioProcessingTapCallbacks *fields = &callbacks;
    fields->version = kMTAudioProcessingTapCallbacksVersion_0;
    fields->init = initialize;
    fields->finalize = finalizeTap;
    fields->prepare = prepareTap;
    fields->process = processTap;
    MTAudioProcessingTapRef tap = NULL;
    if (MTAudioProcessingTapCreate(NULL, &callbacks, kMTAudioProcessingTapCreationFlag_PreEffects, &tap) != noErr) return;
    AVMutableAudioMixInputParameters *input = [AVMutableAudioMixInputParameters audioMixInputParametersWithTrack:track];
    input.audioTapProcessor = tap;
    CFRelease(tap);
    AVMutableAudioMix *mix = [AVMutableAudioMix audioMix];
    mix.inputParameters = @[input];
    item.audioMix = mix;
}

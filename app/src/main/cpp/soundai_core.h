#pragma once
#include <cstddef>
#include <vector>

struct whisper_context;

namespace soundai {
// Loads a ggml whisper model from memory (the buffer is only needed during the call).
whisper_context *load(const void *data, size_t size);
// 16 kHz mono samples (up to 30 s are used). Fills probs (one per language) and returns the top id, or -1.
int detect(whisper_context *ctx, const float *pcm, int n, int threads, std::vector<float> &probs);
int lang_count();
const char *lang_code(int id);
void release(whisper_context *ctx);
}

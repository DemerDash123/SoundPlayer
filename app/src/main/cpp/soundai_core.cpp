#include "soundai_core.h"
#include "whisper.h"
#include "ggml.h"

#include <vector>

namespace soundai {

static void quiet_log(enum ggml_log_level, const char *, void *) {}

whisper_context *load(const void *data, size_t size) {
    whisper_log_set(quiet_log, nullptr);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    cp.flash_attn = false;
    return whisper_init_from_buffer_with_params(const_cast<void *>(data), size, cp);
}

int detect(whisper_context *ctx, const float *pcm, int n, int threads, std::vector<float> &probs) {
    if (!ctx || !pcm || n < 16000) return -1;
    if (n > 16000 * 30) n = 16000 * 30;
    if (threads < 1) threads = 1;
    if (whisper_pcm_to_mel(ctx, pcm, n, threads) != 0) return -1;
    probs.assign(whisper_lang_max_id() + 1, 0.0f);
    return whisper_lang_auto_detect(ctx, 0, threads, probs.data());
}

int lang_count() { return whisper_lang_max_id() + 1; }

const char *lang_code(int id) { return whisper_lang_str(id); }

void release(whisper_context *ctx) {
    if (ctx) whisper_free(ctx);
}

}  // namespace soundai

// Host self-test: soundai_selftest model.bin audio.f32 -> prints the top languages.
#include <cstdio>
#include <vector>
#include <algorithm>
#include "soundai_core.h"

static std::vector<char> slurp(const char *p) {
    std::vector<char> d;
    FILE *f = fopen(p, "rb");
    if (!f) return d;
    fseek(f, 0, SEEK_END);
    d.resize((size_t) ftell(f));
    fseek(f, 0, SEEK_SET);
    if (fread(d.data(), 1, d.size(), f) != d.size()) d.clear();
    fclose(f);
    return d;
}

int main(int argc, char **argv) {
    if (argc < 3) {
        fprintf(stderr, "usage: %s model.bin audio.f32\n", argv[0]);
        return 2;
    }
    std::vector<char> model = slurp(argv[1]);
    std::vector<char> audio = slurp(argv[2]);
    whisper_context *ctx = soundai::load(model.data(), model.size());
    if (!ctx) { fprintf(stderr, "model load failed\n"); return 1; }
    std::vector<float> probs;
    int top = soundai::detect(ctx, (const float *) audio.data(), (int) (audio.size() / 4), 4, probs);
    if (top < 0) { fprintf(stderr, "detect failed\n"); return 1; }
    std::vector<int> idx(probs.size());
    for (size_t i = 0; i < idx.size(); i++) idx[i] = (int) i;
    std::sort(idx.begin(), idx.end(), [&](int a, int b) { return probs[a] > probs[b]; });
    for (int i = 0; i < 3; i++) printf("%s %.3f\n", soundai::lang_code(idx[i]), probs[idx[i]]);
    soundai::release(ctx);
    return 0;
}

#!/usr/bin/env bash
# Downloads what the on-device AI needs (not stored in git because of size):
#   - whisper.cpp source (language detection, built by Gradle/CMake into libsoundai.so)
#   - YAMNet TFLite model (Google, Apache-2.0) -> app/src/main/assets/yamnet.tflite        (~4 MB)
#   - Whisper tiny multilingual, q5_1 (OpenAI, MIT) -> app/src/main/assets/whisper-tiny.bin (~31 MB)
set -euo pipefail
cd "$(dirname "$0")/.."
WHISPER_TAG=v1.9.6
CPP=app/src/main/cpp/whisper.cpp
ASSETS=app/src/main/assets
mkdir -p "$ASSETS"

if [ ! -f "$CPP/CMakeLists.txt" ]; then
  git clone -q --depth 1 --branch "$WHISPER_TAG" https://github.com/ggml-org/whisper.cpp "$CPP"
fi

fetch() { # url... -> $out (first that works)
  local out="$1"; shift
  [ -s "$out" ] && return 0
  for u in "$@"; do
    echo "downloading $u"
    if curl -fL --retry 3 -o "$out.part" "$u"; then mv "$out.part" "$out"; return 0; fi
  done
  rm -f "$out.part"; echo "could not download $out"; return 1
}

fetch "$ASSETS/yamnet.tflite" \
  "https://storage.googleapis.com/download.tensorflow.org/models/tflite/task_library/audio_classification/android/lite-model_yamnet_classification_tflite_1.tflite" \
  "https://tfhub.dev/google/lite-model/yamnet/classification/tflite/1?lite-format=tflite"
fetch "$ASSETS/whisper-tiny.bin" \
  "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q5_1.bin"

sha256sum "$ASSETS/yamnet.tflite" "$ASSETS/whisper-tiny.bin"
ls -la "$ASSETS"

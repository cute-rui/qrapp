#!/usr/bin/env bash
# This server exists only for the manual inference test, on the Actions runner.
set -euo pipefail
model=Qwen3-VL-2B-Instruct
base="https://huggingface.co/ggml-org/$model-GGUF/resolve/main"
mkdir -p "$RUNNER_TEMP/models"
for prefix in '' mmproj-; do
  filename="${prefix}${model}-Q8_0.gguf"
  curl -fsSL --retry 3 --max-time 240 "$base/$filename" -o "$RUNNER_TEMP/models/$filename"
done

docker run -d --name qrapp-vision -v "$RUNNER_TEMP/models:/models:ro" -p 127.0.0.1:8091:8080 \
    ghcr.io/ggml-org/llama.cpp:server \
    -m "/models/$model-Q8_0.gguf" --mmproj "/models/mmproj-$model-Q8_0.gguf" \
    --alias "$model" --host 0.0.0.0 --port 8080 -c 4096 -np 1 -t 4 --temp 0 --api-key fixture-only
for tick in {1..90}; do
    if curl -fs http://127.0.0.1:8091/health; then exit 0; fi
    sleep 2
done
docker logs qrapp-vision
exit 1

#!/bin/sh
# Downloads the recommended model for Healix (about 1 GB) into models/.
# Run it on a computer with normal internet (or in GitHub Actions), then build with:
#   SAHAYAK_MODEL=models/Qwen3.5-2B-UD-Q2_K_XL.gguf ./build_apk.sh
set -eu
HERE=$(cd "$(dirname "$0")/.." && pwd)
NAME="${HEALIX_MODEL_FILE:-Qwen3.5-2B-UD-Q2_K_XL.gguf}"
REPO="${HEALIX_MODEL_REPO:-unsloth/Qwen3.5-2B-GGUF}"
mkdir -p "$HERE/models"
OUT="$HERE/models/$NAME"
if [ ! -s "$OUT" ]; then
  echo "Downloading $NAME from huggingface.co/$REPO"
  curl -fL --retry 5 -C - -o "$OUT.part" "https://huggingface.co/$REPO/resolve/main/$NAME"
  mv "$OUT.part" "$OUT"
fi
head -c 4 "$OUT" | grep -q GGUF || { echo "Downloaded file is not a GGUF model"; exit 1; }
echo "Model ready: $OUT ($(du -h "$OUT" | cut -f1))"

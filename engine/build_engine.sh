#!/bin/sh
# Builds the engine for arm64 phones, in three CPU flavours.
# Needs: cmake, ninja, python3 and Zig (pip install ziglang==0.14.1).
# Output: ../app/src/main/jniLibs/arm64-v8a/libsahayak_engine_<flavour>.so
#   (named .so so Android unpacks them next to the app; they are programs.)
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
if [ -z "${ZIG:-}" ]; then
  if command -v zig >/dev/null 2>&1; then ZIG=zig
  else ZIG=$(python3 -c "import ziglang,os;print(os.path.join(os.path.dirname(ziglang.__file__),'zig'))"); fi
fi
export ZIG
OUT="$HERE/../app/src/main/jniLibs/arm64-v8a"
mkdir -p "$OUT"
# flavour : CPU features (Zig names). v80 runs on every arm64 phone, v82 needs the
# dot-product instructions (most phones from 2019 on), v86 also needs i8mm.
for spec in "v80:generic" "v82:generic+v8_2a+dotprod+fullfp16" "v86:generic+v8_2a+dotprod+fullfp16+i8mm"; do
  name=${spec%%:*}; SAHAYAK_MCPU=${spec#*:}; export SAHAYAK_MCPU
  B="$HERE/build-$name"
  cmake -S "$HERE" -B "$B" -G Ninja -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TOOLCHAIN_FILE="$HERE/zig-aarch64-musl.cmake" \
    -DGGML_CPU_ARM_ARCH="" >/dev/null
  cmake --build "$B" --target sahayak_engine -j"$(nproc 2>/dev/null || echo 4)"
  cp "$B/sahayak_engine" "$OUT/libsahayak_engine_$name.so"
  echo "built $name ($SAHAYAK_MCPU)"
done

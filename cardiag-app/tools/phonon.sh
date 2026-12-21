#!/bin/bash
# Makes the coach's voice: Gradium's Phonon 31M library and model, which stay out of git (about 115 MB).
#   app/src/main/jniLibs/arm64-v8a/libptts_ffi.so   built from xn-ptts at the pinned commit
#   app/phonon/model/                               config.json, model.safetensors, tokenizer.json, voices/<voice>
#   app/phonon/SOURCE.txt                           the commit and each file's sha256
# Needs Rust with the aarch64-linux-android target, and the Android NDK (ANDROID_NDK_HOME, or r28 in the usual place).
# The model comes from the Hugging Face cache, or is downloaded with `hf` when it is not there.
# PHONON_CLONE_FROM=<a local xn-ptts clone> clones from there instead of GitHub, to save the download.
set -euo pipefail
cd "$(dirname "$0")/.."

COMMIT=18b05be638aeee7b1bcedc3a0db263a91276cdd8
MODEL_REVISION=92741c5b07d085ff840e26fea8ce43110b87852f
VOICES_REVISION=48cc4f312168a83651a71485b58640f09ad4bc36
VOICE=gDT1nz7Ie36ZhL-C.safetensors
SRC=build/phonon/xn-ptts
LIBS=app/src/main/jniLibs/arm64-v8a
OUT=app/phonon

# 1. The source, at the pinned commit.
if [ ! -d "$SRC/.git" ]; then
    mkdir -p build/phonon
    git clone "${PHONON_CLONE_FROM:-https://github.com/gradium-ai/xn-ptts.git}" "$SRC"
fi
git -C "$SRC" fetch -q origin "$COMMIT" 2>/dev/null || true
git -C "$SRC" checkout -q "$COMMIT"

# 2. The library. The same flags as xn-ptts/android/build.sh, with plain cargo instead of cargo-ndk.
NDK="${ANDROID_NDK_HOME:-$HOME/Library/Android/sdk/ndk/28.2.13676358}"
TC="$NDK/toolchains/llvm/prebuilt/darwin-x86_64/bin"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TC/aarch64-linux-android30-clang"
export CC_aarch64_linux_android="$TC/aarch64-linux-android30-clang"
export CXX_aarch64_linux_android="$TC/aarch64-linux-android30-clang++"
export AR_aarch64_linux_android="$TC/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C strip=symbols -C link-arg=-Wl,-z,max-page-size=16384 -C target-cpu=generic -C target-feature=+dotprod,+fp16"
unset RUSTFLAGS CARGO_ENCODED_RUSTFLAGS
(cd "$SRC" && cargo build -p ptts-ffi --release --target aarch64-linux-android)
mkdir -p "$LIBS"
cp "$SRC/target/aarch64-linux-android/release/libptts_ffi.so" "$LIBS/"

# 3. The model and the voice at their pinned revisions, copied out of the cache (its files are links).
snapshot() { echo "$HOME/.cache/huggingface/hub/models--gradium--$1/snapshots/$2"; }
MODEL=$(snapshot phonon-31m-en "$MODEL_REVISION")
if [ ! -f "$MODEL/model.safetensors" ]; then
    hf download gradium/phonon-31m-en --revision "$MODEL_REVISION" config.json model.safetensors tokenizer.json >/dev/null
fi
VOICES=$(snapshot phonon-voices "$VOICES_REVISION")
if [ ! -f "$VOICES/voices/$VOICE" ]; then
    hf download gradium/phonon-voices --revision "$VOICES_REVISION" "voices/$VOICE" >/dev/null
fi
for f in "$MODEL/model.safetensors" "$VOICES/voices/$VOICE"; do
    [ -f "$f" ] || { echo "phonon.sh: $f is missing after the download" >&2; exit 1; }
done
rm -rf "$OUT"
mkdir -p "$OUT/model/voices"
for f in config.json model.safetensors tokenizer.json; do cp -L "$MODEL/$f" "$OUT/model/$f"; done
cp -L "$VOICES/voices/$VOICE" "$OUT/model/voices/$VOICE"

# 4. Where it all came from.
{
    echo "xn-ptts commit $COMMIT"
    echo "gradium/phonon-31m-en $(basename "$MODEL")"
    echo "gradium/phonon-voices $(basename "$VOICES")"
    (cd app && shasum -a 256 src/main/jniLibs/arm64-v8a/libptts_ffi.so phonon/model/*.* phonon/model/voices/*)
} > "$OUT/SOURCE.txt"
du -sh "$LIBS/libptts_ffi.so" "$OUT/model"

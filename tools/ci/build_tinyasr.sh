#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
UPSTREAM="$ROOT/app/src/main/cpp/third_party/tinyasr"
REVISION="$(tr -d '[:space:]' < "$UPSTREAM/UPSTREAM_REVISION")"
SOURCE_DIR="$ROOT/.ci/tinyasr"
NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_HOME:-}/ndk/29.0.13113456}"
HOST_TAG="${ANDROID_NDK_HOST_TAG:-linux-x86_64}"
TOOLCHAIN="$NDK_ROOT/toolchains/llvm/prebuilt/$HOST_TAG/bin"

if ! command -v cargo >/dev/null 2>&1 || ! command -v rustup >/dev/null 2>&1; then
  echo "Rust and Cargo are required. Install the pinned Rust toolchain before building TinyASR." >&2
  exit 2
fi
if [[ ! -d "$TOOLCHAIN" ]]; then
  echo "Android NDK toolchain not found: $TOOLCHAIN" >&2
  exit 2
fi

export PATH="$TOOLCHAIN:$PATH"
if [[ ! -d "$SOURCE_DIR/.git" ]]; then
  mkdir -p "$(dirname "$SOURCE_DIR")"
  git clone --filter=blob:none https://github.com/dkaraush/tinyasr.git "$SOURCE_DIR"
fi
git -C "$SOURCE_DIR" fetch --depth=1 origin "$REVISION"
git -C "$SOURCE_DIR" checkout --detach "$REVISION"

rustup target add aarch64-linux-android x86_64-linux-android

ABIS="${DEADSHOT_ANDROID_ABIS:-arm64-v8a}"
for ABI in ${ABIS//,/ }; do
  case "$ABI" in
    arm64-v8a)
      TARGET="aarch64-linux-android"
      LINKER="aarch64-linux-android24-clang"
      ;;
    x86_64)
      TARGET="x86_64-linux-android"
      LINKER="x86_64-linux-android24-clang"
      ;;
    *)
      echo "Unsupported TinyASR Android ABI: $ABI" >&2
      exit 2
      ;;
  esac

  TARGET_ENV="$(printf '%s' "$TARGET" | tr '[:lower:]-' '[:upper:]_')"
  export "CARGO_TARGET_${TARGET_ENV}_LINKER=$LINKER"
  export "CC_${TARGET//-/_}=$LINKER"
  export "AR_${TARGET//-/_}=llvm-ar"

  cargo build --manifest-path "$SOURCE_DIR/Cargo.toml" --release --features c-api --target "$TARGET"
  DEST="$ROOT/app/src/main/cpp/prebuilt/$ABI"
  mkdir -p "$DEST"
  install -m 0644 "$SOURCE_DIR/target/$TARGET/release/libtinyasr.a" "$DEST/libtinyasr.a"
  sha256sum "$DEST/libtinyasr.a" > "$DEST/libtinyasr.a.sha256"
  echo "Built TinyASR $REVISION for $ABI"
done

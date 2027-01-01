#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
LLAMA_DIR="$ROOT/.ci/llama.cpp"
LLAMA_CPP_SHA="2d69dd657e5ef863759e435e42feed3bcbf01dff"

if [[ -f "$LLAMA_DIR/CMakeLists.txt" ]] && git -C "$LLAMA_DIR" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  current="$(git -C "$LLAMA_DIR" rev-parse HEAD)"
  if [[ "$current" == "$LLAMA_CPP_SHA" ]]; then
    echo "llama.cpp already matches pinned revision $LLAMA_CPP_SHA"
    exit 0
  fi
  echo "Existing llama.cpp checkout is not the pinned revision; refusing to overwrite $LLAMA_DIR" >&2
  exit 1
fi

if [[ -e "$LLAMA_DIR" ]] && [[ -n "$(find "$LLAMA_DIR" -mindepth 1 -maxdepth 1 -print -quit)" ]]; then
  echo "Refusing to overwrite non-empty native source directory: $LLAMA_DIR" >&2
  exit 1
fi

mkdir -p "$LLAMA_DIR"
git -C "$LLAMA_DIR" init
git -C "$LLAMA_DIR" remote add origin https://github.com/ggml-org/llama.cpp.git
git -C "$LLAMA_DIR" fetch --depth 1 origin "$LLAMA_CPP_SHA"
git -C "$LLAMA_DIR" checkout --detach FETCH_HEAD

test -f "$LLAMA_DIR/CMakeLists.txt"
test "$(git -C "$LLAMA_DIR" rev-parse HEAD)" = "$LLAMA_CPP_SHA"
echo "Prepared pinned llama.cpp at $LLAMA_DIR"

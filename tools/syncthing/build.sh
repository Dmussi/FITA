#!/bin/bash
# Builds the Syncthing inside FITA from its own source, unchanged:
#   bash tools/syncthing/build.sh arm64-v8a [x86_64]
# Needs Go and Android's NDK. The version and its commit are fixed here.
set -euo pipefail
VERSION=v2.2.0
COMMIT=4c7658921531133bfcb7f73679bf4263555d5332
API=28
here="$(cd "$(dirname "$0")/../.." && pwd)"
ndk="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-$(ls -d "$ANDROID_HOME"/ndk/* | sort -V | tail -1)}}"
tools="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
src="$(mktemp -d)"; trap 'chmod -R u+w "$src"; rm -rf "$src"' EXIT
git clone -q --depth 1 -b "$VERSION" https://github.com/syncthing/syncthing "$src"
[[ "$(git -C "$src" rev-parse HEAD)" == "$COMMIT" ]] || { echo "Not the Syncthing FITA knows"; exit 1; }
for abi in "$@"; do
  case "$abi" in arm64-v8a) arch=arm64; cc=aarch64;; x86_64) arch=amd64; cc=x86_64;; *) echo "No $abi"; exit 1;; esac
  out="$here/app/src/main/jniLibs/$abi"; mkdir -p "$out"
  # With C, as Android's own way to look up addresses is only there for C. -checklinkname=0: anet (which
  # Syncthing uses to see the network on Android) asks for it. 16384: newer devices' pages.
  ( cd "$src"
    go run build.go assets
    CGO_ENABLED=1 GOOS=android GOARCH=$arch CC="$tools/$cc-linux-android$API-clang" go build -trimpath -tags noupgrade \
      -ldflags "-s -w -buildid= -checklinkname=0 -X github.com/syncthing/syncthing/lib/build.Version=$VERSION -X github.com/syncthing/syncthing/lib/build.User=fita -X github.com/syncthing/syncthing/lib/build.Host=github -X github.com/syncthing/syncthing/lib/build.Stamp=$(git log -1 --format=%ct) -X github.com/syncthing/syncthing/lib/build.Tags=noupgrade -extldflags=-Wl,-z,max-page-size=16384" \
      -o "$out/libsyncthing.so" ./cmd/syncthing )
  "$tools/llvm-readelf" -lW "$out/libsyncthing.so" | grep -E "LOAD|INTERP"; ls -l "$out"
done

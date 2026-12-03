#!/usr/bin/env bash
set -euo pipefail

# Cross-compiles genuine Android Bionic ARM64 PIE executables (16KB page-aligned)
# for sing-box, frpc, and cloudflared into app/src/main/jniLibs/arm64-v8a/.
#
# Packaging binaries as lib*.so inside jniLibs with extractNativeLibs="true" and
# useLegacyPackaging = true ensures Android 10-15 extracts them into nativeLibraryDir
# under an executable SELinux label, while CGO_ENABLED=1 GOOS=android links against
# Android Bionic libc to avoid Android 14/15 seccomp kills and support Bionic DNS.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
OUT_DIR="${REPO_ROOT}/app/src/main/jniLibs/arm64-v8a"

SINGBOX_VERSION="${SINGBOX_VERSION:-v1.11.4}"
FRP_VERSION="${FRP_VERSION:-v0.61.1}"
CLOUDFLARED_VERSION="${CLOUDFLARED_VERSION:-2025.2.0}"
ANDROID_API="${ANDROID_API:-26}"
FORCE_REBUILD="${FORCE_REBUILD:-0}"

SINGBOX_OUT="${OUT_DIR}/libsingbox.so"
FRPC_OUT="${OUT_DIR}/libfrpc.so"
CLOUDFLARED_OUT="${OUT_DIR}/libcloudflared.so"

resolve_readelf() {
  if command -v readelf >/dev/null 2>&1; then
    command -v readelf
    return 0
  fi
  if command -v llvm-readelf >/dev/null 2>&1; then
    command -v llvm-readelf
    return 0
  fi
  if [[ -n "${NDK_TOOLCHAIN_BIN:-}" && -x "${NDK_TOOLCHAIN_BIN}/llvm-readelf" ]]; then
    echo "${NDK_TOOLCHAIN_BIN}/llvm-readelf"
    return 0
  fi
  return 1
}

verify_android_arm64_elf() {
  local bin_path="$1"
  local label="$2"

  if [[ ! -s "${bin_path}" ]]; then
    echo "[ERROR] ${label} is missing or empty: ${bin_path}" >&2
    return 1
  fi

  local size_bytes
  size_bytes="$(wc -c < "${bin_path}" | tr -d '[:space:]')"
  if (( size_bytes < 1000000 )); then
    echo "[ERROR] ${label} size (${size_bytes} bytes) is unexpectedly small: ${bin_path}" >&2
    return 1
  fi

  if command -v file >/dev/null 2>&1; then
    local file_desc
    file_desc="$(file -b "${bin_path}")"
    echo "[INFO] ${label} (${size_bytes} bytes): ${file_desc}"
    if [[ "${file_desc}" != *"ELF 64-bit LSB"* ]] || [[ "${file_desc}" != *"aarch64"* ]]; then
      echo "[ERROR] ${label} is not an ARM64 64-bit ELF binary: ${file_desc}" >&2
      return 1
    fi
  fi

  local readelf_bin
  if readelf_bin="$(resolve_readelf)"; then
    local phdrs
    phdrs="$("${readelf_bin}" -l "${bin_path}")"
    if [[ "${phdrs}" != *"/system/bin/linker64"* ]]; then
      echo "[ERROR] ${label} does not use Android Bionic /system/bin/linker64 interpreter!" >&2
      echo "${phdrs}" >&2
      return 1
    fi
    if [[ "${phdrs}" != *"LOAD"* ]]; then
      echo "[ERROR] ${label} has no ELF LOAD program headers!" >&2
      return 1
    fi
    echo "[INFO] ${label} verified as Android Bionic PIE ELF (/system/bin/linker64)."
  else
    echo "[WARN] Neither readelf nor llvm-readelf found; relied on file(1) check." >&2
  fi

  return 0
}

mkdir -p "${OUT_DIR}"

if [[ "${FORCE_REBUILD}" != "1" && -s "${SINGBOX_OUT}" && -s "${FRPC_OUT}" && -s "${CLOUDFLARED_OUT}" ]]; then
  if verify_android_arm64_elf "${SINGBOX_OUT}" "libsingbox.so (cached)" && \
     verify_android_arm64_elf "${FRPC_OUT}" "libfrpc.so (cached)" && \
     verify_android_arm64_elf "${CLOUDFLARED_OUT}" "libcloudflared.so (cached)"; then
    echo "[INFO] Existing Android ARM64 binaries in ${OUT_DIR} are valid; skipping rebuild."
    exit 0
  fi
  echo "[WARN] Existing binaries failed verification; rebuilding from source..."
fi

if ! command -v go >/dev/null 2>&1; then
  echo "[ERROR] 'go' toolchain is required to cross-compile sing-box, frpc, and cloudflared." >&2
  exit 1
fi

resolve_ndk_home() {
  local candidates=()
  [[ -n "${ANDROID_NDK_LATEST_HOME:-}" ]] && candidates+=("${ANDROID_NDK_LATEST_HOME}")
  [[ -n "${ANDROID_NDK_HOME:-}" ]] && candidates+=("${ANDROID_NDK_HOME}")
  [[ -n "${ANDROID_NDK_ROOT:-}" ]] && candidates+=("${ANDROID_NDK_ROOT}")

  local sdk_root="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/usr/local/lib/android/sdk}}"
  if [[ -d "${sdk_root}/ndk" ]]; then
    local latest_sdk_ndk
    latest_sdk_ndk="$(find "${sdk_root}/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1 || true)"
    [[ -n "${latest_sdk_ndk}" ]] && candidates+=("${latest_sdk_ndk}")
  fi

  local dir
  for dir in "${candidates[@]}"; do
    if [[ -d "${dir}/toolchains/llvm/prebuilt" ]]; then
      echo "${dir}"
      return 0
    fi
  done
  return 1
}

NDK_HOME="$(resolve_ndk_home || true)"
if [[ -z "${NDK_HOME}" ]]; then
  echo "[ERROR] Could not locate Android NDK. Set ANDROID_NDK_LATEST_HOME or ANDROID_NDK_HOME." >&2
  exit 1
fi

NDK_PREBUILT_DIR="$(find "${NDK_HOME}/toolchains/llvm/prebuilt" -mindepth 1 -maxdepth 1 -type d | head -n 1 || true)"
if [[ -z "${NDK_PREBUILT_DIR}" || ! -d "${NDK_PREBUILT_DIR}/bin" ]]; then
  echo "[ERROR] Could not find LLVM prebuilt toolchain under ${NDK_HOME}/toolchains/llvm/prebuilt" >&2
  exit 1
fi

NDK_TOOLCHAIN_BIN="${NDK_PREBUILT_DIR}/bin"
CC_BIN="${NDK_TOOLCHAIN_BIN}/aarch64-linux-android${ANDROID_API}-clang"
CXX_BIN="${NDK_TOOLCHAIN_BIN}/aarch64-linux-android${ANDROID_API}-clang++"

if [[ ! -x "${CC_BIN}" ]]; then
  echo "[ERROR] Android NDK clang compiler not found or not executable: ${CC_BIN}" >&2
  exit 1
fi

echo "[INFO] Using Go: $(go version)"
echo "[INFO] Using Android NDK: ${NDK_HOME}"
echo "[INFO] Using CC: ${CC_BIN}"

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/droidexit-native-build.XXXXXX")"
cleanup() {
  rm -rf "${WORK_DIR}"
}
trap cleanup EXIT

COMMON_EXTLDFLAGS="-Wl,-z,max-page-size=16384"

if [[ "${FORCE_REBUILD}" == "1" || ! -s "${SINGBOX_OUT}" ]] || ! verify_android_arm64_elf "${SINGBOX_OUT}" "libsingbox.so" >/dev/null 2>&1; then
  echo "[INFO] Cloning SagerNet/sing-box (${SINGBOX_VERSION})..."
  git -c advice.detachedHead=false clone --depth 1 --branch "${SINGBOX_VERSION}" \
    https://github.com/SagerNet/sing-box.git "${WORK_DIR}/sing-box"

  echo "[INFO] Cross-compiling sing-box (${SINGBOX_VERSION}) -> ${SINGBOX_OUT}..."
  (
    cd "${WORK_DIR}/sing-box"
    CGO_ENABLED=1 \
    GOOS=android \
    GOARCH=arm64 \
    CC="${CC_BIN}" \
    CXX="${CXX_BIN}" \
    go build \
      -buildmode=pie \
      -trimpath \
      -tags "with_quic,with_utls,with_reality_server" \
      -ldflags="-X github.com/sagernet/sing-box/constant.Version=${SINGBOX_VERSION#v} -s -w -buildid= -extldflags '${COMMON_EXTLDFLAGS}'" \
      -o "${SINGBOX_OUT}" \
      ./cmd/sing-box
  )
  chmod 0755 "${SINGBOX_OUT}"
fi

if [[ "${FORCE_REBUILD}" == "1" || ! -s "${FRPC_OUT}" ]] || ! verify_android_arm64_elf "${FRPC_OUT}" "libfrpc.so" >/dev/null 2>&1; then
  echo "[INFO] Cloning fatedier/frp (${FRP_VERSION})..."
  git -c advice.detachedHead=false clone --depth 1 --branch "${FRP_VERSION}" \
    https://github.com/fatedier/frp.git "${WORK_DIR}/frp"

  echo "[INFO] Cross-compiling frpc (${FRP_VERSION}) -> ${FRPC_OUT}..."
  (
    cd "${WORK_DIR}/frp"
    CGO_ENABLED=1 \
    GOOS=android \
    GOARCH=arm64 \
    CC="${CC_BIN}" \
    CXX="${CXX_BIN}" \
    go build \
      -buildmode=pie \
      -trimpath \
      -tags "frpc" \
      -ldflags="-s -w -buildid= -extldflags '${COMMON_EXTLDFLAGS}'" \
      -o "${FRPC_OUT}" \
      ./cmd/frpc
  )
  chmod 0755 "${FRPC_OUT}"
fi

if [[ "${FORCE_REBUILD}" == "1" || ! -s "${CLOUDFLARED_OUT}" ]] || ! verify_android_arm64_elf "${CLOUDFLARED_OUT}" "libcloudflared.so" >/dev/null 2>&1; then
  echo "[INFO] Cloning cloudflare/cloudflared (${CLOUDFLARED_VERSION})..."
  git -c advice.detachedHead=false clone --depth 1 --branch "${CLOUDFLARED_VERSION}" \
    https://github.com/cloudflare/cloudflared.git "${WORK_DIR}/cloudflared"

  BUILD_DATE="$(date -u '+%Y-%m-%d-%H%MUTC')"
  echo "[INFO] Cross-compiling cloudflared (${CLOUDFLARED_VERSION}) -> ${CLOUDFLARED_OUT}..."
  (
    cd "${WORK_DIR}/cloudflared"
    CGO_ENABLED=1 \
    GOOS=android \
    GOARCH=arm64 \
    CC="${CC_BIN}" \
    CXX="${CXX_BIN}" \
    go build \
      -buildmode=pie \
      -trimpath \
      -ldflags="-X main.Version=${CLOUDFLARED_VERSION} -X main.BuildTime=${BUILD_DATE} -s -w -buildid= -extldflags '${COMMON_EXTLDFLAGS}'" \
      -o "${CLOUDFLARED_OUT}" \
      ./cmd/cloudflared
  )
  chmod 0755 "${CLOUDFLARED_OUT}"
fi

verify_android_arm64_elf "${SINGBOX_OUT}" "libsingbox.so"
verify_android_arm64_elf "${FRPC_OUT}" "libfrpc.so"
verify_android_arm64_elf "${CLOUDFLARED_OUT}" "libcloudflared.so"

echo "[INFO] Successfully built Android ARM64 native binaries in ${OUT_DIR}."

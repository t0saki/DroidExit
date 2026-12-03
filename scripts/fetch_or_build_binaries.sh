#!/usr/bin/env bash
set -euo pipefail

# Cross-compiles genuine Android Bionic PIE executables across Multi-Arch ABIs
# (arm64-v8a, armeabi-v7a, x86_64) for sing-box, frpc, and cloudflared into
# app/src/main/jniLibs/<abi>/.
#
# Packaging binaries as lib*.so inside jniLibs with extractNativeLibs="true" and
# useLegacyPackaging = true ensures Android 10-15 extracts them into nativeLibraryDir
# under an executable SELinux label, while CGO_ENABLED=1 GOOS=android links against
# Android Bionic libc to avoid Android 14/15 seccomp kills and support Bionic DNS.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
JNILIBS_ROOT="${REPO_ROOT}/app/src/main/jniLibs"

SINGBOX_VERSION="${SINGBOX_VERSION:-v1.11.4}"
FRP_VERSION="${FRP_VERSION:-v0.61.1}"
CLOUDFLARED_VERSION="${CLOUDFLARED_VERSION:-2025.2.0}"
ANDROID_API="${ANDROID_API:-26}"
FORCE_REBUILD="${FORCE_REBUILD:-0}"

# Space- or comma-separated list of target Android ABIs
RAW_TARGET_ABIS="${TARGET_ABIS:-arm64-v8a armeabi-v7a x86_64}"
read -r -a ABIS <<< "${RAW_TARGET_ABIS//,/ }"

if [[ "${#ABIS[@]}" -eq 0 ]]; then
  echo "[ERROR] TARGET_ABIS resolved to an empty list." >&2
  exit 1
fi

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

verify_android_elf() {
  local bin_path="$1"
  local abi="$2"
  local label="$3"

  if [[ ! -s "${bin_path}" ]]; then
    echo "[ERROR] [${abi}] ${label} is missing or empty: ${bin_path}" >&2
    return 1
  fi

  local size_bytes
  size_bytes="$(wc -c < "${bin_path}" | tr -d '[:space:]')"
  if (( size_bytes < 1000000 )); then
    echo "[ERROR] [${abi}] ${label} size (${size_bytes} bytes) is unexpectedly small: ${bin_path}" >&2
    return 1
  fi

  local expected_class expected_machine expected_interp
  case "${abi}" in
    arm64-v8a)
      expected_class="ELF64"
      expected_machine="AArch64"
      expected_interp="/system/bin/linker64]"
      ;;
    armeabi-v7a)
      expected_class="ELF32"
      expected_machine="ARM"
      expected_interp="/system/bin/linker]"
      ;;
    x86_64)
      expected_class="ELF64"
      expected_machine="X86-64"
      expected_interp="/system/bin/linker64]"
      ;;
    *)
      echo "[ERROR] Unsupported Android ABI: ${abi}" >&2
      return 1
      ;;
  esac

  if command -v file >/dev/null 2>&1; then
    local file_desc
    file_desc="$(file -b "${bin_path}")"
    echo "[INFO] [${abi}] ${label} (${size_bytes} bytes): ${file_desc}"
    if [[ "${file_desc}" != *"ELF"* ]]; then
      echo "[ERROR] [${abi}] ${label} is not an ELF binary: ${file_desc}" >&2
      return 1
    fi
  fi

  local readelf_bin
  if readelf_bin="$(resolve_readelf)"; then
    local elf_info
    elf_info="$("${readelf_bin}" -h -l "${bin_path}")"

    if [[ "${elf_info}" != *"${expected_class}"* ]]; then
      echo "[ERROR] [${abi}] ${label} ELF class mismatch (expected ${expected_class})!" >&2
      return 1
    fi
    if [[ "${elf_info}" != *"DYN"* ]]; then
      echo "[ERROR] [${abi}] ${label} is not a PIE/DYN ELF object!" >&2
      return 1
    fi
    if ! grep -Eq "Machine:[[:space:]]+.*${expected_machine}" <<< "${elf_info}"; then
      echo "[ERROR] [${abi}] ${label} ELF Machine mismatch (expected ${expected_machine})!" >&2
      echo "${elf_info}" | head -n 25 >&2
      return 1
    fi
    if [[ "${elf_info}" != *"${expected_interp}"* ]]; then
      echo "[ERROR] [${abi}] ${label} interpreter mismatch (expected ${expected_interp%]} )!" >&2
      echo "${elf_info}" >&2
      return 1
    fi
    if [[ "${elf_info}" != *"LOAD"* ]]; then
      echo "[ERROR] [${abi}] ${label} has no ELF LOAD program headers!" >&2
      return 1
    fi
    echo "[INFO] [${abi}] ${label} verified (${expected_class}, ${expected_machine}, PIE, ${expected_interp%]})."
  else
    echo "[WARN] Neither readelf nor llvm-readelf found; relied on file(1) check." >&2
  fi

  return 0
}

all_cached_valid=1
if [[ "${FORCE_REBUILD}" == "1" ]]; then
  all_cached_valid=0
else
  for abi in "${ABIS[@]}"; do
    abi_dir="${JNILIBS_ROOT}/${abi}"
    mkdir -p "${abi_dir}"
    if ! verify_android_elf "${abi_dir}/libsingbox.so" "${abi}" "libsingbox.so (cached)" || \
       ! verify_android_elf "${abi_dir}/libfrpc.so" "${abi}" "libfrpc.so (cached)" || \
       ! verify_android_elf "${abi_dir}/libcloudflared.so" "${abi}" "libcloudflared.so (cached)"; then
      all_cached_valid=0
      break
    fi
  done
fi

if [[ "${all_cached_valid}" == "1" ]]; then
  echo "[INFO] All existing Android binaries across (${ABIS[*]}) are valid; skipping rebuild."
  exit 0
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
echo "[INFO] Using Go: $(go version)"
echo "[INFO] Using Android NDK: ${NDK_HOME}"
echo "[INFO] Target ABIs: ${ABIS[*]}"

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/droidexit-native-build.XXXXXX")"
cleanup() {
  rm -rf "${WORK_DIR}"
}
trap cleanup EXIT

ensure_repo_cloned() {
  local name="$1"
  local url="$2"
  local tag="$3"
  if [[ ! -d "${WORK_DIR}/${name}" ]]; then
    echo "[INFO] Cloning ${url} (${tag})..."
    git -c advice.detachedHead=false clone --depth 1 --branch "${tag}" \
      "${url}" "${WORK_DIR}/${name}"
  fi
}

BUILD_DATE="$(date -u '+%Y-%m-%d-%H%MUTC')"

for abi in "${ABIS[@]}"; do
  abi_dir="${JNILIBS_ROOT}/${abi}"
  mkdir -p "${abi_dir}"

  goarch=""
  goarm=""
  cc_triple=""
  extldflags=""

  case "${abi}" in
    arm64-v8a)
      goarch="arm64"
      goarm=""
      cc_triple="aarch64-linux-android${ANDROID_API}"
      extldflags="-Wl,-z,max-page-size=16384"
      ;;
    armeabi-v7a)
      goarch="arm"
      goarm="7"
      cc_triple="armv7a-linux-androideabi${ANDROID_API}"
      extldflags=""
      ;;
    x86_64)
      goarch="amd64"
      goarm=""
      cc_triple="x86_64-linux-android${ANDROID_API}"
      extldflags="-Wl,-z,max-page-size=16384"
      ;;
    *)
      echo "[ERROR] Unsupported ABI in TARGET_ABIS: ${abi}" >&2
      exit 1
      ;;
  esac

  cc_bin="${NDK_TOOLCHAIN_BIN}/${cc_triple}-clang"
  cxx_bin="${NDK_TOOLCHAIN_BIN}/${cc_triple}-clang++"
  if [[ ! -x "${cc_bin}" ]]; then
    echo "[ERROR] Android NDK compiler not found or not executable: ${cc_bin}" >&2
    exit 1
  fi

  extldflags_arg=""
  if [[ -n "${extldflags}" ]]; then
    extldflags_arg=" -extldflags '${extldflags}'"
  fi

  singbox_out="${abi_dir}/libsingbox.so"
  if [[ "${FORCE_REBUILD}" == "1" ]] || ! verify_android_elf "${singbox_out}" "${abi}" "libsingbox.so" >/dev/null 2>&1; then
    ensure_repo_cloned "sing-box" "https://github.com/SagerNet/sing-box.git" "${SINGBOX_VERSION}"
    echo "[INFO] [${abi}] Cross-compiling sing-box (${SINGBOX_VERSION}) -> ${singbox_out}..."
    (
      cd "${WORK_DIR}/sing-box"
      env \
        CGO_ENABLED=1 \
        GOOS=android \
        GOARCH="${goarch}" \
        GOARM="${goarm}" \
        CC="${cc_bin}" \
        CXX="${cxx_bin}" \
        go build \
          -buildmode=pie \
          -trimpath \
          -tags "with_quic,with_utls,with_reality_server" \
          -ldflags="-X github.com/sagernet/sing-box/constant.Version=${SINGBOX_VERSION#v} -s -w -buildid=${extldflags_arg}" \
          -o "${singbox_out}" \
          ./cmd/sing-box
    )
    chmod 0755 "${singbox_out}"
  fi

  frpc_out="${abi_dir}/libfrpc.so"
  if [[ "${FORCE_REBUILD}" == "1" ]] || ! verify_android_elf "${frpc_out}" "${abi}" "libfrpc.so" >/dev/null 2>&1; then
    ensure_repo_cloned "frp" "https://github.com/fatedier/frp.git" "${FRP_VERSION}"
    echo "[INFO] [${abi}] Cross-compiling frpc (${FRP_VERSION}) -> ${frpc_out}..."
    (
      cd "${WORK_DIR}/frp"
      env \
        CGO_ENABLED=1 \
        GOOS=android \
        GOARCH="${goarch}" \
        GOARM="${goarm}" \
        CC="${cc_bin}" \
        CXX="${cxx_bin}" \
        go build \
          -buildmode=pie \
          -trimpath \
          -tags "frpc" \
          -ldflags="-s -w -buildid=${extldflags_arg}" \
          -o "${frpc_out}" \
          ./cmd/frpc
    )
    chmod 0755 "${frpc_out}"
  fi

  cloudflared_out="${abi_dir}/libcloudflared.so"
  if [[ "${FORCE_REBUILD}" == "1" ]] || ! verify_android_elf "${cloudflared_out}" "${abi}" "libcloudflared.so" >/dev/null 2>&1; then
    ensure_repo_cloned "cloudflared" "https://github.com/cloudflare/cloudflared.git" "${CLOUDFLARED_VERSION}"
    echo "[INFO] [${abi}] Cross-compiling cloudflared (${CLOUDFLARED_VERSION}) -> ${cloudflared_out}..."
    (
      cd "${WORK_DIR}/cloudflared"
      env \
        CGO_ENABLED=1 \
        GOOS=android \
        GOARCH="${goarch}" \
        GOARM="${goarm}" \
        CC="${cc_bin}" \
        CXX="${cxx_bin}" \
        go build \
          -buildmode=pie \
          -trimpath \
          -ldflags="-X main.Version=${CLOUDFLARED_VERSION} -X main.BuildTime=${BUILD_DATE} -s -w -buildid=${extldflags_arg}" \
          -o "${cloudflared_out}" \
          ./cmd/cloudflared
    )
    chmod 0755 "${cloudflared_out}"
  fi

  verify_android_elf "${singbox_out}" "${abi}" "libsingbox.so"
  verify_android_elf "${frpc_out}" "${abi}" "libfrpc.so"
  verify_android_elf "${cloudflared_out}" "${abi}" "libcloudflared.so"
done

echo "[INFO] Successfully built and verified Android binaries for ABIs (${ABIS[*]}) in ${JNILIBS_ROOT}."

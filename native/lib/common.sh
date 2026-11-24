# Shared by the native kit's scripts: reading the config, naming the arch, and checks that say what is missing, why it
# is needed and how to get it, before anything is changed. Sourced, not run.

KIT_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)

# The config keys, in the order the doctor lists them.
KIT_KEYS=(GRAALVM_VERSION GRAALVM_RELEASE GRAALVM_FILE_X86_64 GRAALVM_FILE_AARCH64 GRAALVM_SHA256_X86_64
          GRAALVM_SHA256_AARCH64 GRAALVM_URL_BASE GRAALVM_CACHE BUILD_IN BUILDER_IMAGE GLIBC_FLOOR TEST_IMAGES
          NAME MAIN_CLASS CLASSPATH CONFIG_DIR OUT_DIR ARCHES BUILD_MEMORY_GB EXTRA_ARGS SMOKE_ARGS SMOKE_SECONDS)

declare -A KIT_ORIGIN          # where each key's value came from: defaults, the project's file, or the environment
PROJECT_CONF=""
PROJECT_DIR=""

# ---- messages ------------------------------------------------------------------------------------------------------

MISSING=0

say()   { printf '%s\n' "$*"; }
ok()    { printf '  ok       %s\n' "$*"; }
warn()  { printf '  note     %s\n' "$*"; }

# missing WHAT WHY HOW: one thing this machine lacks, why the kit needs it and how to get it. Counted; stop_if_missing
# ends the script after all the checks have spoken, so every missing thing is listed at once.
missing() {
    MISSING=$((MISSING + 1))
    printf '  MISSING  %s\n           why: %s\n           how: %s\n' "$1" "$2" "$3"
}

stop_if_missing() {
    if [ "$MISSING" -gt 0 ]; then
        say ""
        say "Stopped: $MISSING thing(s) missing (above). Nothing was changed."
        exit 1
    fi
}

die() {
    printf 'native kit: %s\n' "$*" >&2
    exit 1
}

# ---- config --------------------------------------------------------------------------------------------------------

# load_config [FILE]: the kit's defaults, then the project's file (FILE, or ./native.conf if there is one), then the
# environment: a key already set in the environment keeps that value. Relative paths in the config are taken from the
# project file's folder.
load_config() {
    local file=${1:-}
    if [ -z "$file" ] && [ -f native.conf ]; then
        file=native.conf
    fi
    declare -A from_env
    local key
    for key in "${KIT_KEYS[@]}"; do
        if [ -n "${!key+x}" ]; then
            from_env[$key]=${!key}
        fi
    done
    # shellcheck source=../defaults.conf
    source "$KIT_DIR/defaults.conf"
    for key in "${KIT_KEYS[@]}"; do KIT_ORIGIN[$key]="kit defaults ($KIT_DIR/defaults.conf)"; done
    if [ -n "$file" ]; then
        [ -f "$file" ] || die "no config file $file"
        PROJECT_CONF=$(cd "$(dirname "$file")" && pwd)/$(basename "$file")
        PROJECT_DIR=$(cd "$(dirname "$file")" && pwd)
        declare -A before
        for key in "${KIT_KEYS[@]}"; do before[$key]=${!key}; done
        # shellcheck disable=SC1090
        source "$PROJECT_CONF"
        for key in "${KIT_KEYS[@]}"; do
            if [ "${!key}" != "${before[$key]}" ]; then KIT_ORIGIN[$key]="project ($PROJECT_CONF)"; fi
        done
    else
        PROJECT_DIR=$(pwd)
    fi
    for key in "${!from_env[@]}"; do
        printf -v "$key" '%s' "${from_env[$key]}"
        KIT_ORIGIN[$key]="environment"
    done
}

# a path from the config, made absolute against the project's folder
project_path() {
    case "$1" in
        /*) printf '%s' "$1" ;;
        *)  printf '%s/%s' "$PROJECT_DIR" "$1" ;;
    esac
}

# ---- arches --------------------------------------------------------------------------------------------------------

# this machine's arch as the kit names it (x86_64 or aarch64), or what uname says when the kit can't build for it
machine_arch() {
    uname -m
}

# the checks on an arch name: x86_64 and aarch64 only
check_arch_name() {
    case "$1" in
        x86_64|aarch64) return 0 ;;
        armv7l|armv6l|armhf)
            missing "a 64-bit OS (this one is $1)" \
                "GraalVM builds and runs native binaries only on 64-bit ARM (aarch64); a Raspberry Pi with a 32-bit OS can't run one" \
                "install the 64-bit Raspberry Pi OS (the Pi 3, 4 and 5 all take it); the JVM launcher still works on this OS meanwhile"
            return 1 ;;
        *)  missing "a supported arch ($1)" "the kit builds for x86_64 and aarch64 only" "build on an x86_64 or aarch64 machine"
            return 1 ;;
    esac
}

graalvm_file_for()   { [ "$1" = aarch64 ] && printf '%s' "$GRAALVM_FILE_AARCH64"   || printf '%s' "$GRAALVM_FILE_X86_64"; }
graalvm_sha_for()    { [ "$1" = aarch64 ] && printf '%s' "$GRAALVM_SHA256_AARCH64" || printf '%s' "$GRAALVM_SHA256_X86_64"; }
docker_platform_for(){ [ "$1" = aarch64 ] && printf 'linux/arm64' || printf 'linux/amd64'; }

# where GraalVM for an arch is unpacked
graalvm_home_for() {
    printf '%s/graalvm-%s-%s' "$GRAALVM_CACHE" "$GRAALVM_VERSION" "$1"
}

# ---- what this machine has -----------------------------------------------------------------------------------------

# the command that installs a package on this distribution, e.g. "sudo dnf install curl"
install_hint() {
    local package=$1 id="" like=""
    if [ -f /etc/os-release ]; then
        id=$(. /etc/os-release && printf '%s' "${ID:-}")
        like=$(. /etc/os-release && printf '%s' "${ID_LIKE:-}")
    fi
    case " $id $like " in
        *" rhel "*|*" fedora "*|*" centos "*|*" rocky "*|*" almalinux "*) printf 'dnf install %s' "$package" ;;
        *" debian "*|*" ubuntu "*|*" raspbian "*)                         printf 'apt install %s' "$package" ;;
        *" suse "*|*" opensuse "*)                                         printf 'zypper install %s' "$package" ;;
        *)                                                                 printf 'install the package that gives %s' "$package" ;;
    esac
}

check_bash() {
    if [ "${BASH_VERSINFO[0]}" -ge 4 ]; then
        ok "bash ${BASH_VERSION%%(*}"
    else
        missing "bash 4 or newer (this is $BASH_VERSION)" "the kit's scripts use bash 4's arrays" "$(install_hint bash)"
    fi
}

# check_tool NAME WHY: a command the kit runs
check_tool() {
    if command -v "$1" >/dev/null 2>&1; then
        ok "$1"
    else
        missing "$1" "$2" "$(install_hint "$1")"
    fi
}

check_downloader() {
    if command -v curl >/dev/null 2>&1 || command -v wget >/dev/null 2>&1; then
        ok "curl or wget"
    else
        missing "curl or wget" "native-setup downloads GraalVM" "$(install_hint curl)"
    fi
}

# docker installed, its daemon running, and this user allowed to use it
check_docker() {
    if ! command -v docker >/dev/null 2>&1; then
        missing "docker" "native-build builds in a container with an old glibc, so the binary runs on old and new Linux alike (or set BUILD_IN=host)" \
            "install Docker Engine for this distribution: https://docs.docker.com/engine/install/"
        return
    fi
    local out
    if out=$(docker info --format '{{.ServerVersion}}' 2>&1); then
        ok "docker $out"
        return
    fi
    case "$out" in
        *"permission denied"*)
            missing "the right to use docker" "native-build runs a container" \
                "add yourself to the docker group (usermod -aG docker $USER, then log in again) or use rootless docker" ;;
        *"Cannot connect"*|*"Is the docker daemon running"*)
            missing "a running docker daemon" "native-build runs a container" "systemctl start docker" ;;
        *)  missing "a working docker ($out)" "native-build runs a container" "run 'docker info' and fix what it says" ;;
    esac
}

# free memory against what a build likes
check_memory() {
    local available_kb gb want=$BUILD_MEMORY_GB
    available_kb=$(awk '/MemAvailable/ { print $2 }' /proc/meminfo 2>/dev/null)
    gb=$(( ${available_kb:-0} / 1024 / 1024 ))
    if [ "$gb" -ge "$want" ]; then
        ok "memory: ${gb} GB free, a build is given ${want} GB"
    else
        warn "memory: ${gb} GB free, a build is given ${want} GB (BUILD_MEMORY_GB): set BUILD_MEMORY_GB=$(( gb > 3 ? gb - 1 : 2 )) and add swap (a 4 GB Pi 4 needs both); the build is slower but works"
    fi
}

# check_disk FOLDER GB WHAT: free space where something will be written
check_disk() {
    local folder=$1 want=$2 what=$3 free_gb
    while [ ! -d "$folder" ]; do folder=$(dirname "$folder"); done
    free_gb=$(df -Pk "$folder" | awk 'NR == 2 { print int($4 / 1024 / 1024) }')
    if [ "$free_gb" -ge "$want" ]; then
        ok "disk: ${free_gb} GB free in $folder ($what needs about ${want} GB)"
    else
        missing "${want} GB of disk in $folder (${free_gb} GB free)" "$what" "free some space, or point the config at another folder"
    fi
}

# GraalVM unpacked for this arch
check_graalvm() {
    local home
    home=$(graalvm_home_for "$1")
    if [ -x "$home/bin/java" ]; then
        ok "GraalVM $GRAALVM_VERSION for $1 in $home"
    else
        missing "GraalVM $GRAALVM_VERSION for $1" "native-trace runs the app on GraalVM's JVM, and BUILD_IN=host builds with it" \
            "run native-setup (it goes to $home)"
    fi
}

# the builder image for an arch, pulled
check_builder_image() {
    local arch=$1
    if docker image inspect "$(builder_tag "$arch")" >/dev/null 2>&1; then
        ok "builder image for $arch"
    else
        missing "the builder image for $arch" "native-build builds in it" "run native-setup${2:+ --arch $arch}"
    fi
}

# building for another arch than this machine's: docker must be able to run that arch's containers (QEMU)
check_emulation() {
    local arch=$1
    if [ "$arch" = "$(machine_arch)" ]; then
        return
    fi
    if docker run --rm --platform "$(docker_platform_for "$arch")" "$(builder_tag "$arch")" true >/dev/null 2>&1; then
        ok "docker runs $arch containers here (emulated: a build takes much longer)"
    else
        missing "a way to run $arch containers on this $(machine_arch) machine" \
            "native-image doesn't cross-compile: an $arch binary is built in an $arch container, emulated here by QEMU" \
            "build on an $arch machine (a Raspberry Pi with a 64-bit OS), or register QEMU: docker run --privileged --rm tonistiigi/binfmt --install arm64 (the distribution's qemu-user-static package does the same)"
    fi
}

# the local tag a builder image is pulled under, one per arch, so both arches can be kept side by side
builder_tag() {
    printf 'mizzen-native-builder:%s-%s' "$GRAALVM_VERSION" "$1"
}

# what the project's config must name
check_project() {
    local key value
    for key in NAME MAIN_CLASS CLASSPATH; do
        value=${!key}
        if [ -n "$value" ]; then
            ok "$key=$value"
        else
            missing "$key in the project's config" "native-build needs to know what to build" \
                "set $key in ${PROJECT_CONF:-native.conf in the project folder} (see $KIT_DIR/README.md)"
        fi
    done
    local jar
    IFS=: read -r -a jars <<< "$CLASSPATH"
    for jar in "${jars[@]}"; do
        [ -n "$jar" ] || continue
        if [ -e "$(project_path "$jar")" ]; then
            ok "on the classpath: $jar"
        else
            missing "$jar (CLASSPATH, from ${KIT_ORIGIN[CLASSPATH]})" "native-build builds from it" \
                "build the project first (mvn package), or fix CLASSPATH"
        fi
    done
}

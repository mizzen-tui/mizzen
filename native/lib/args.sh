# The options every kit script takes, read into CONF_FILE and ARCH_LIST; what is left is in REST. Sourced.
CONF_FILE=""
ARCH_LIST=""
REST=()
while [ $# -gt 0 ]; do
    case "$1" in
        --conf)   CONF_FILE=${2:?--conf needs a file}; shift 2 ;;
        --conf=*) CONF_FILE=${1#--conf=}; shift ;;
        --arch)   ARCH_LIST="$ARCH_LIST ${2:?--arch needs x86_64 or aarch64}"; shift 2 ;;
        --arch=*) ARCH_LIST="$ARCH_LIST ${1#--arch=}"; shift ;;
        -h|--help) sed -n '2,/^$/p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
        --)       shift; REST+=("$@"); break ;;
        *)        REST+=("$1"); shift ;;
    esac
done

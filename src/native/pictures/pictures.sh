#!/usr/bin/env bash
# pictures.sh trace|native: keeps native binaries of Mizzen apps able to show every kind of picture.
#
# A native binary (GraalVM native-image) crashes on a picture whose kind wasn't traced when Mizzen's reachability
# metadata was made: a GIF of 16 colours, a 16-bit PNG. TracePictures.java (its class comment has the full story)
# makes one picture of each kind and draws them; this script traces that, or checks it natively.
#
#   trace    traces the pictures being drawn on GraalVM's JVM, then adds what was reached to Mizzen's metadata
#            (sort-trace.py). Then build the jar again (sterile-test) for the binary to have it.
#   native   builds the pictures' driver into a native binary (pictures.conf) and draws them all with it: every line
#            must say "drawn". Run it after a GraalVM upgrade, or after the metadata changed.
#
# The jar must be built first (python3 local/tools/sterile-test.py). Everything is written under target/.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../../.." && pwd)
source "$root/native/lib/common.sh"
load_config "$here/../trace.conf"
java_home=$(graalvm_home_for "$(machine_arch)")
work=$root/target/native-pictures
jar=$root/target/mizzen-0.1.0.jar

[ -f "$jar" ] || die "no $jar: build it first (python3 local/tools/sterile-test.py)"
[ -x "$java_home/bin/javac" ] || die "no GraalVM in $java_home: run native/native-setup"

# the driver, compiled for Java 8 as Mizzen is, and the pictures, written on a JVM with no agent so the trace holds
# only what drawing them needs
rm -rf "$work" && mkdir -p "$work/classes"
"$java_home/bin/javac" --release 8 -Xlint:-options -cp "$jar" -d "$work/classes" "$here/TracePictures.java"
"$java_home/bin/jar" cf "$work/pictures.jar" -C "$work/classes" .
"$java_home/bin/java" -Djava.awt.headless=true -cp "$jar:$work/pictures.jar" TracePictures make "$work/pictures"

case "${1:-}" in
    trace)
        trace=$root/target/native-trace/pictures
        rm -rf "$trace"
        CONFIG_DIR=$trace "$root/native/native-trace" --conf "$here/../trace.conf" -- \
            java -Djava.awt.headless=true -cp "$jar:$work/pictures.jar" TracePictures show "$work/pictures"
        python3 "$here/../sort-trace.py" "$trace/reachability-metadata.json"
        ;;
    native)
        "$root/native/native-build" --conf "$here/../pictures.conf" >"$work/build.log" 2>&1 \
            || { tail -20 "$work/build.log"; die "native-build failed: $work/build.log"; }
        "$root/target/native/$(machine_arch)/mizzen-pictures/mizzen-pictures" show "$work/pictures"
        ;;
    *)
        die "usage: pictures.sh trace|native"
        ;;
esac

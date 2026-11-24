# Native kit: a Mizzen app as a native binary

Builds any Mizzen app into a native binary with GraalVM: no JRE on the machine that runs it, and it starts in
milliseconds. The same scripts serve Mizzen's own examples, the sidecar, and any project built on them.

## What you get

A folder, `OUT_DIR/<arch>/<NAME>/`, holding:

- the binary: everything inside it except glibc;
- an app that shows pictures also gets the AWT libraries it loads beside it (`libawt.so` and a few more, about 4 MB);
- `GRAALVM-LICENSE.txt`: GraalVM Community Edition's licence, GPLv2 with the Classpath Exception. The binary and the
  libraries can ship with an app under any licence; keep this file with them;
- `NAME.stamp`: what it was built from (the jars' checksums, the commit, the GraalVM version, the oldest glibc it needs).

Copy the whole folder. It runs on any Linux with glibc 2.28 or newer, on its CPU type (x86_64 or aarch64):

- RHEL, CentOS Stream, Rocky and Alma 8 and newer;
- Fedora, Debian 10 and newer, Ubuntu 20.04 and newer, SUSE;
- Raspberry Pi OS (64-bit).

It doesn't run on Alpine or other musl-based systems, nor on 32-bit ARM. The machine also needs `sh` and `stty`, which
every Linux has.

## The scripts

Each script checks what it needs before it changes anything. For each thing missing, it says what it is, why it is
needed and how to get it on this machine, then stops.

| Script | Does |
|---|---|
| `native-doctor` | checks everything for this machine and the project's config, and changes nothing: run it first on a new machine |
| `native-setup` | downloads GraalVM for this machine's arch (checksum checked) into a cache folder, and pulls the builder and test images |
| `native-trace -- COMMAND` | runs COMMAND with GraalVM's JVM and its tracing agent: what the app reaches by name is written to the project's `CONFIG_DIR`, merged run by run |
| `native-build` | builds the binary folder, in a container with an old glibc (so it runs on old and new Linux alike) |
| `native-verify` | starts the binary in plain Ubuntu 20.04 and Debian 12 containers and checks that it finds every library it loads, that `stty` takes Mizzen's raw-mode flags, and that the binary starts in a terminal |

All of them take `--conf FILE` (the default is `./native.conf`), and setup, build and verify also take
`--arch x86_64|aarch64`, which may be given more than once.

## The config

`defaults.conf` holds the kit's defaults: the GraalVM version and checksums, and the images, pinned by digest. A
project's `native.conf` names what it builds and may change any default, and an environment variable wins over both.
`native-doctor` lists every value and where it came from. Relative paths are taken from the config file's folder.

```bash
# native.conf
NAME=my-app                          # the binary's name
MAIN_CLASS=com.example.MyApp
CLASSPATH=target/my-app.jar:target/lib/mizzen-0.1.0.jar
CONFIG_DIR=native-config:native-extra   # the app's own config: native-trace writes the first folder; others,
                                     # written by hand, add what tracing can't reach (resources found only when picked)
SMOKE_ARGS="--demo"                  # how native-verify starts it (it must still be running after SMOKE_SECONDS)
```

## A build, start to end

```bash
native/native-doctor                       # what is missing on this machine
native/native-setup                        # once per GraalVM version and arch
mvn package                                # the jars the config names
native/native-trace -- ./drive-my-app.sh   # once per way of using the app; the runs add up
native/native-build                        # a minute or two
native/native-verify
```

## What tracing is for

`native-image` keeps only the code it can reach from `main`. What an app finds by name at run time (reflection,
resources, JNI, services) must be listed in its config, or it is missing from the binary. Mizzen lists what its own
code needs in its jar (`META-INF/native-image/io.github.mizzen-tui/mizzen/`): pictures through AWT and ImageIO, and the
signal that says the terminal was resized. Each entry applies only when the app uses that part, so an app with no
pictures gets no AWT libraries. An app traces only what it does by name itself, such as loading its own resources or
binding a form to its own classes.

Drive the app through everything it can do while tracing. A path not taken under the agent may be missing from the
binary. Then compare the binary's screens with the JVM's: the config alone proves nothing.

## ARM64 (Raspberry Pi)

`native-image` builds only for the machine it runs on. An aarch64 binary is built either:

- **on an aarch64 machine** (a Pi with a 64-bit OS): the kit runs there unchanged. A Pi 4 with 4 GB needs swap and a
  lower `BUILD_MEMORY_GB`, which the doctor suggests;
- **on x86_64 with `--arch aarch64`**, in an emulated container. This needs QEMU registered with docker (the doctor
  gives the command), and it is much slower.

GraalVM doesn't build for 32-bit ARM. A Pi needs the 64-bit OS (`uname -m` says `aarch64`).

## Build-time initialisation

None. GraalVM's default is kept: every class initialises when the binary runs, so nothing the app reads at start (the
terminal, environment, arguments, theme) is frozen to the build machine's values.

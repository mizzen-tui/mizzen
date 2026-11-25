"""
Keeps Mizzen's native-image metadata up to date from traces.

A Mizzen app built into a native binary (GraalVM native-image, see native/README.md) has only what the build could see
being used. What the JDK reaches by name at run time (reflection, JNI from AWT's native code, resource files) must be
listed in metadata, or the binary fails where the JVM works. native-trace records what a run reaches by name; this
script sorts such a recording into the two places it belongs, adding it to what is there:

  src/main/resources/META-INF/native-image/io.github.mizzen-tui/mizzen/reachability-metadata.json
      Mizzen's own: what Mizzen's code needs by name in any app (AWT and ImageIO for images, sun.misc.Signal for
      resizes). Each entry has a condition, so it applies only in an app that reaches that part of Mizzen: a binary
      with no images doesn't carry AWT.
  src/native/examples-config/reachability-metadata.json
      the examples' own: their sample images and texts.

What is neither (the JDK's random numbers or date formats, reached only by an example) is left out and listed.

Each trace is added to the files as they are, not written over them: the traces live in target/, which a clean build
removes, so the metadata is the sum of every trace made since it was started. An entry that is no longer needed has to
be taken out by hand.

A trace holds only what its run reached, so the families AWT reaches by name are also added whole (FAMILIES below): a
trace of 8-bit pictures alone would leave out what a 1-bit GIF needs, and the binary would crash on one.

    python3 src/native/sort-trace.py target/native-trace/mizzen/reachability-metadata.json
"""
import fnmatch
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
JAR_METADATA = os.path.join(HERE, '..', 'main', 'resources', 'META-INF', 'native-image', 'io.github.mizzen-tui', 'mizzen',
                            'reachability-metadata.json')
EXAMPLES_METADATA = os.path.join(HERE, 'examples-config', 'reachability-metadata.json')

# the class whose use brings each kind of entry in: an entry applies once the app reaches it
AWT = 'java.awt.image.ColorModel'           # every picture Mizzen draws goes through a ColorModel, which loads libawt
IMAGEIO = 'javax.imageio.ImageIO'           # reading a PNG, JPEG or GIF
SIGNALS = 'mizzen.events.resize.TerminalResizeDetection'

# AWT's drawing loops written in Java, for pictures its native loops don't cover (16-bit, grey with alpha, TIFF's
# colour models). GraphicsPrimitiveProxy makes each by its name when first used (sun.java2d.loops.CustomComponent and
# GeneralRenderer): a trace finds only those its pictures used, and the XOR ones only in XOR paint mode.
PROXIED_LOOPS = ['OpaqueCopyAnyToArgb', 'OpaqueCopyArgbToAny', 'XorCopyArgbToAny',
                 'SetFillRectANY', 'SetFillPathANY', 'SetFillSpansANY', 'SetDrawLineANY', 'SetDrawPolygonsANY',
                 'SetDrawPathANY', 'SetDrawRectANY',
                 'XorFillRectANY', 'XorFillPathANY', 'XorFillSpansANY', 'XorDrawLineANY', 'XorDrawPolygonsANY',
                 'XorDrawPathANY', 'XorDrawRectANY', 'XorDrawGlyphListANY', 'XorDrawGlyphListAAANY']

# What is added whole, whatever the traces reached. The rasters whose native initIDs look up their fields (the others
# extend these, or have no native code) are traced with a picture of each kind (src/native/pictures), so the traces
# have them; the loops and colour profiles are listed here.
FAMILIES = {
    'reflection': [{'type': 'sun.java2d.loops.' + name, 'methods': [{'name': '<init>', 'parameterTypes': []}]}
                   for name in PROXIED_LOOPS],
    # the JDK's colour profiles, read when a picture has a profile of its own (as photos from cameras and phones do)
    'resources': [{'glob': 'sun/java2d/cmm/profiles/*.pf', 'module': 'java.desktop'}],
}


def condition_for_type(name):
    """Returns the class that brings a reflection entry in, or None if it isn't Mizzen's."""
    if name.startswith(('java.awt.', 'sun.awt.', 'sun.java2d.')):
        return AWT
    if name.startswith(('javax.imageio.', 'com.sun.imageio.')):
        return IMAGEIO
    if name in ('sun.misc.Signal', 'sun.misc.SignalHandler'):
        return SIGNALS
    if name in ('java.lang.Boolean', 'java.lang.System'):        # reached from AWT's native code (JNI)
        return AWT
    return None


def condition_for_resource(name):
    """Returns the class that brings a resource in, or None if it isn't Mizzen's."""
    if name.startswith('META-INF/services/javax.imageio.'):
        return IMAGEIO
    if name.startswith(('sun/awt/resources/', 'sun.awt.resources.', 'sun/java2d/cmm/profiles/')):
        return AWT
    return None


def type_name(entry):
    """Returns a reflection entry's class name; a proxy's is its interfaces joined."""
    t = entry.get('type')
    if isinstance(t, dict) and 'proxy' in t:
        return '+'.join(t['proxy'])
    return t


def reflection_key(entry):
    """Returns what makes two reflection entries the same: the type (a proxy's as its interfaces) and condition."""
    return json.dumps([entry.get('type'), entry.get('condition')], sort_keys=True)


def resource_key(entry):
    """Returns what makes two resource entries the same: all of it."""
    return json.dumps(entry, sort_keys=True)


def add_reflection(entries, entry):
    """Adds a reflection entry to a list: a type already there gets the fields and methods it lacks, and any flag."""
    for there in entries:
        if reflection_key(there) == reflection_key(entry):
            for part in ('fields', 'methods'):
                if part in entry:
                    have = {json.dumps(x, sort_keys=True) for x in there.get(part, [])}
                    there[part] = there.get(part, []) + [x for x in entry[part] if json.dumps(x, sort_keys=True) not in have]
                    there[part].sort(key=lambda x: json.dumps(x, sort_keys=True))
            for flag, value in entry.items():
                if flag not in ('type', 'condition', 'fields', 'methods'):
                    there[flag] = there.get(flag) or value
            return
    entries.append(entry)


def add_resource(entries, entry):
    """Adds a resource entry to a list, unless it is there or a family's glob covers it (sRGB.pf by profiles/*.pf)."""
    name = entry.get('glob')
    if name and any(fnmatch.fnmatchcase(name, family['glob']) and name != family['glob'] for family in FAMILIES['resources']):
        return
    if resource_key(entry) not in {resource_key(e) for e in entries}:
        entries.append(entry)


def load(path, parts):
    """Returns a metadata file's content, or empty parts if there is none yet."""
    content = json.load(open(path)) if os.path.exists(path) else {}
    for part in parts:
        content.setdefault(part, [])
    return content


def main(trace_file):
    trace = json.load(open(trace_file))
    ours = load(JAR_METADATA, ('reflection', 'resources'))
    examples = load(EXAMPLES_METADATA, ('resources',))
    left_out = []
    for entry in trace.get('reflection', []):
        name = type_name(entry)
        cond = SIGNALS if name == 'sun.misc.SignalHandler' and isinstance(entry.get('type'), dict) else condition_for_type(name)
        if cond:
            add_reflection(ours['reflection'], dict(entry, condition={'typeReached': cond}))
        else:
            left_out.append('reflection ' + name)
    for entry in trace.get('resources', []):
        name = entry.get('glob') or entry.get('bundle')
        cond = condition_for_resource(name)
        if name.startswith('mizzen/examples/'):
            add_resource(examples['resources'], entry)
        elif cond:
            add_resource(ours['resources'], dict(entry, condition={'typeReached': cond}))
        else:
            left_out.append('resource ' + name)
    for entry in FAMILIES['reflection']:
        add_reflection(ours['reflection'], dict(entry, condition={'typeReached': condition_for_type(entry['type'])}))
    for entry in FAMILIES['resources']:
        add_resource(ours['resources'], dict(entry, condition={'typeReached': condition_for_resource(entry['glob'])}))
    for path, content in ((JAR_METADATA, ours), (EXAMPLES_METADATA, examples)):
        for part, entries in content.items():
            entries.sort(key=reflection_key if part == 'reflection' else resource_key)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'w') as out:
            json.dump(content, out, indent=2, sort_keys=True)
            out.write('\n')
        print('wrote', os.path.normpath(path), {k: len(v) for k, v in content.items()})
    for what in left_out:
        print('left out:', what)


if __name__ == '__main__':
    main(sys.argv[1])

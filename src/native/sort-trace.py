"""
Sorts what native-trace recorded for Mizzen's examples into the two places it belongs:

  src/main/resources/META-INF/native-image/io.github.mizzen-tui/mizzen/reachability-metadata.json
      Mizzen's own: what Mizzen's code needs by name in any app (AWT and ImageIO for images, sun.misc.Signal for
      resizes). Each entry has a condition, so it applies only in an app that reaches that part of Mizzen: a binary
      with no images doesn't carry AWT.
  src/native/examples-config/reachability-metadata.json
      the examples' own: their sample images and texts.

What is neither (the JDK's random numbers or date formats, reached only by an example) is left out and listed.

    python3 src/native/sort-trace.py target/native-trace/mizzen/reachability-metadata.json
"""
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


def type_name(entry):
    """Returns a reflection entry's class name; a proxy's is its interfaces joined."""
    t = entry.get('type')
    if isinstance(t, dict) and 'proxy' in t:
        return '+'.join(t['proxy'])
    return t


def main(trace_file):
    trace = json.load(open(trace_file))
    ours = {'reflection': [], 'resources': []}
    examples = {'resources': []}
    left_out = []
    for entry in trace.get('reflection', []):
        name = type_name(entry)
        cond = SIGNALS if name == 'sun.misc.SignalHandler' and isinstance(entry.get('type'), dict) else condition_for_type(name)
        if cond:
            ours['reflection'].append(dict(entry, condition={'typeReached': cond}))
        else:
            left_out.append('reflection ' + name)
    for entry in trace.get('resources', []):
        name = entry.get('glob') or entry.get('bundle')
        if name.startswith('mizzen/examples/'):
            examples['resources'].append(entry)
        elif name.startswith('META-INF/services/javax.imageio.'):
            ours['resources'].append(dict(entry, condition={'typeReached': IMAGEIO}))
        elif name.startswith(('sun/awt/resources/', 'sun.awt.resources.')):
            ours['resources'].append(dict(entry, condition={'typeReached': AWT}))
        else:
            left_out.append('resource ' + name)
    for path, content in ((JAR_METADATA, ours), (EXAMPLES_METADATA, examples)):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'w') as out:
            json.dump(content, out, indent=2, sort_keys=True)
            out.write('\n')
        print('wrote', os.path.normpath(path), {k: len(v) for k, v in content.items()})
    for what in left_out:
        print('left out:', what)


if __name__ == '__main__':
    main(sys.argv[1])

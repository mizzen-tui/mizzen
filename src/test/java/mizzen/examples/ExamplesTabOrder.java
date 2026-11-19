package mizzen.examples;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import mizzen.app.BusOnlyHost;
import mizzen.app.Embedding;
import mizzen.app.TUIApp;
import mizzen.components.Component;
import mizzen.components.composite.Composite;
import mizzen.events.focus.FocusManager;
import mizzen.events.focus.FocusDirection;
import mizzen.events.focus.Focusable;
import mizzen.events.focus.Navigation;
import mizzen.events.keyboard.Keys;
import mizzen.geom.Dimension;
import mizzen.geom.position.Position;
import junit.framework.TestCase;

/**
 * The TAB order of every example in the desktop's list, at 30x110: where TAB starts, then where each of 40 TABs
 * takes it (worked out from the focus tree as KeyRouter does, with no events), each stop written as the focused component's class and its place on the screen (TextInput@5,12) - not its
 * name, which can hold a value that changes from run to run. Compared with the record in
 * src/test/resources/mizzen/examples/tab-order.txt: a change to how the focus tree is worked out must leave every
 * example's TAB order as it was.
 * <p/>
 * Not part of the usual build (its name doesn't end in Test), as ExamplesSmoke. To check, and to write the record
 * again after an intended change:
 * <pre>
 *     python3 local/tools/sterile-test.py -Dtest=ExamplesTabOrder
 *     python3 local/tools/sterile-test.py -Dtest=ExamplesTabOrder -Dtab.order.write=true
 * </pre>
 */
public class ExamplesTabOrder extends TestCase {

    private static final Path RECORD = Paths.get("src/test/resources/mizzen/examples/tab-order.txt");
    private static final int TABS = 40;

    public void testEveryExamplesTabOrderIsAsRecorded() throws IOException {
        List<EmbeddedAppTest.Demo> demos = new ArrayList<>();
        ExamplesSmokeAccess.collect(EmbeddedAppTest.examples(), demos);
        List<String> lines = new ArrayList<>();
        for (EmbeddedAppTest.Demo demo : demos) {
            lines.add(demo.type.getSimpleName() + ": " + tabOrder(demo));
        }
        if (Boolean.getBoolean("tab.order.write")) {
            Files.createDirectories(RECORD.getParent());
            Files.write(RECORD, lines, StandardCharsets.UTF_8);
            return;
        }
        assertTrue("no record: run with -Dtab.order.write=true first", Files.exists(RECORD));
        List<String> recorded = Files.readAllLines(RECORD, StandardCharsets.UTF_8);
        List<String> changed = new ArrayList<>();
        for (int i = 0; i < Math.max(lines.size(), recorded.size()); i++) {
            String now = i < lines.size() ? lines.get(i) : "(none)";
            String was = i < recorded.size() ? recorded.get(i) : "(none)";
            if (!now.equals(was)) {
                changed.add("was: " + was + "\n  now: " + now);
            }
        }
        assertTrue(changed.size() + " examples' TAB order changed:\n  " + String.join("\n  ", changed), changed.isEmpty());
    }

    // where focus starts, then after each TAB; an example that threw: what it threw
    private static String tabOrder(EmbeddedAppTest.Demo demo) {
        ExamplesSmoke.HostBus bus = new ExamplesSmoke.HostBus();
        TUIApp host = BusOnlyHost.of(bus);
        Composite slot = new Composite(new Dimension.Simple(30, 110));
        Embedding embedding = null;
        try {
            embedding = TUIApp.runEmbedded(host, slot, demo.launch());
            slot.getSegmentsBuffer();
            for (int i = 0; i < 3; i++) {                  // an example builds its screen when the app is idle (onReady)
                bus.idle();
                slot.getSegmentsBuffer();
            }
            FocusManager root = embedding.tuiApp().getApplicationFocusManager();
            Focusable leaf = FocusManager.UTIL.enter(root, FocusDirection.FORWARD);    // where TAB starts
            StringBuilder stops = new StringBuilder(stop(leaf, slot));
            for (int i = 0; i < TABS && leaf != null; i++) {
                leaf = next(leaf);
                stops.append(' ').append(stop(leaf, slot));
            }
            return stops.toString();
        } catch (Throwable t) {
            return "threw " + t.getClass().getSimpleName();
        } finally {
            if (embedding != null && !embedding.isClosed()) {
                try {
                    embedding.close();
                } catch (Throwable ignored) {
                    // the order above is what is compared
                }
            }
        }
    }

    /**
     * where a TAB from leaf goes, as KeyRouter decides it: each focus manager going up is asked to advance; MOVED: there,
     * STAY: leaf again, DONE: the next one up. Worked out from the focus tree alone, with no events.
     */
    private static Focusable next(Focusable leaf) {
        for (FocusManager fm = FocusManager.UTIL.parentOf(leaf); fm != null; fm = FocusManager.UTIL.parentOf(fm)) {
            if (fm.navDirectionFor(Keys.TAB_KEYSTROKE) == null) {
                continue;
            }
            Navigation nav = fm.advance(leaf, FocusDirection.FORWARD);
            if (nav.getKind() == Navigation.Kind.MOVED) {
                return nav.getTarget();
            }
            if (nav.getKind() == Navigation.Kind.STAY) {
                return leaf;
            }
        }
        return leaf;
    }

    // the focusable's component: its class and where it is in the slot; - for none
    private static String stop(Focusable focus, Composite slot) {
        if (focus == null || focus.getFocusComponent() == null) {
            return "-";
        }
        Component<?> c = focus.getFocusComponent();
        Position at = Component.UTIL.getOffsetFromComponentContainer(c, slot);
        return c.getClass().getSimpleName() + "@" + (at == null ? "?" : at.getRow() + "," + at.getCol());
    }

    /** ExamplesSmoke's walk of the desktop's list */
    static class ExamplesSmokeAccess {
        static void collect(mizzen.components.input.tree.DefaultTreeNode<EmbeddedAppTest.Demo> node, List<EmbeddedAppTest.Demo> demos) {
            EmbeddedAppTest.Demo demo = node.getValue();
            if (demo != null && demo.type != null) {
                demos.add(demo);
            }
            for (mizzen.components.input.tree.DefaultTreeNode<EmbeddedAppTest.Demo> child : node.getChildren()) {
                collect(child, demos);
            }
        }
    }
}

package mizzen.components.scroll;

import mizzen.components.CompositeWithFocusManager;
import mizzen.components.composite.VerticalPanel;
import mizzen.core.Canvas;
import mizzen.events.focus.RequestFocusEvent;
import mizzen.events.focus.ToFocusable;
import mizzen.events.keyboard.KeyEvent;
import mizzen.events.keyboard.KeyStroke;
import mizzen.events.keyboard.Keys;
import mizzen.geom.Dimension;
import mizzen.supportfortesting.CanvasForTesting;
import mizzen.supportfortesting.SyncEventLoop;
import junit.framework.TestCase;

/**
 * A scroll pane without its footer (removeFooter: too narrow for the buttons - a form's notes box, a dropdown's long
 * list) still scrolls with the keys: the scroll keys are the pane's own, not its buttons'.
 */
public class ScrollableRemoveFooterTest extends TestCase {

    private final SyncEventLoop bus = new SyncEventLoop();
    private final CompositeWithFocusManager root = new CompositeWithFocusManager();

    private static VerticalPanel lines(int count) {
        VerticalPanel content = new VerticalPanel();
        for (int i = 1; i <= count; i++) {
            content.addText(String.format("%-40s", "line " + i));
        }
        return content;
    }

    // the pane focused (its content can't take focus), then key: rows it scrolled down
    private int scrolledBy(ScrollableComponent pane, KeyStroke key) throws Exception {
        Canvas canvas = CanvasForTesting.buildCanvasForTestingNoControlCodesInOutput();
        root.add(0, 0, pane);
        canvas.addComponentSegments(root);
        bus.setRoot(root);
        bus.deliver(new RequestFocusEvent(ToFocusable.UTIL.toFocusable(pane)));
        int before = pane.getOffsetIntoSource().getRow();
        bus.deliver(new KeyEvent("test", key));
        bus.drain();
        return pane.getOffsetIntoSource().getRow() - before;
    }

    public void testWithItsFooterTheKeysScroll() throws Exception {
        assertEquals(1, scrolledBy(new ScrollableComponent(new Dimension.Simple(8, 30), lines(30)), Keys.DOWN_KEYSTROKE));
    }

    public void testWithoutItsFooterTheKeysStillScroll() throws Exception {
        ScrollableComponent pane = new ScrollableComponent(new Dimension.Simple(8, 30), lines(30)).removeFooter();
        assertEquals("DOWN", 1, scrolledBy(pane, Keys.DOWN_KEYSTROKE));
    }

    public void testWithoutItsFooterPageDownStillScrolls() throws Exception {
        ScrollableComponent pane = new ScrollableComponent(new Dimension.Simple(8, 30), lines(30)).removeFooter();
        assertTrue("PgDn", scrolledBy(pane, Keys.PGDN_KEYSTROKE) > 1);
    }
}

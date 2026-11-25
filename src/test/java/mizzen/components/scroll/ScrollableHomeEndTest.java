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
 * Home and End in a scroll pane, as in a pager: Home shows the top, End shows the bottom with the last line on the
 * pane's last row. They are keys only: the footer has no buttons for them.
 */
public class ScrollableHomeEndTest extends TestCase {

    private final SyncEventLoop bus = new SyncEventLoop();
    private final CompositeWithFocusManager root = new CompositeWithFocusManager();
    private ScrollableComponent pane;

    /** Shows 30 lines, "line 1" to "line 30", in a focused pane 8 rows high (6 inside its border). */
    @Override
    protected void setUp() throws Exception {
        VerticalPanel content = new VerticalPanel();
        for (int i = 1; i <= 30; i++) {
            content.addText(String.format("%-40s", "line " + i));
        }
        pane = new ScrollableComponent(new Dimension.Simple(8, 30), content);
        Canvas canvas = CanvasForTesting.buildCanvasForTestingNoControlCodesInOutput();
        root.add(0, 0, pane);
        canvas.addComponentSegments(root);
        bus.setRoot(root);
        bus.deliver(new RequestFocusEvent(ToFocusable.UTIL.toFocusable(pane)));
    }

    /** Sends key to the pane and returns the content row now on its top row. */
    private int press(KeyStroke key) {
        bus.deliver(new KeyEvent("test", key));
        bus.drain();
        return pane.getOffsetIntoSource().getRow();
    }

    public void testEndShowsTheLastLineOnTheLastRow() {
        int top = press(Keys.END_KEYSTROKE);
        assertEquals("30 lines, 6 rows: line 25 on top, line 30 on the last row", 24, top);
    }

    public void testEndAtTheBottomStaysThere() {
        press(Keys.END_KEYSTROKE);
        assertEquals(24, press(Keys.END_KEYSTROKE));
    }

    public void testHomeShowsTheTop() {
        press(Keys.PGDN_KEYSTROKE);
        press(Keys.PGDN_KEYSTROKE);
        assertEquals(0, press(Keys.HOME_KEYSTROKE));
    }

    public void testHomeKeepsTheColumn() {
        press(Keys.PGDN_KEYSTROKE);
        press(Keys.RIGHT_KEYSTROKE);
        press(Keys.HOME_KEYSTROKE);
        assertEquals("scrolled one column right, it stays so", 1, pane.getOffsetIntoSource().getCol());
    }
}

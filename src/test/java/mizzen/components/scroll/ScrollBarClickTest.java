package mizzen.components.scroll;

import static mizzen.events.mouse.MouseEventsForTesting.click;

import mizzen.components.Component;
import mizzen.components.CompositeWithFocusManager;
import mizzen.components.composite.VerticalPanel;
import mizzen.core.Canvas;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventHandlerContainer;
import mizzen.events.mouse.MouseEventOrchestrator;
import mizzen.geom.Dimension;
import mizzen.geom.position.Position;
import mizzen.supportfortesting.CanvasForTesting;
import mizzen.supportfortesting.SyncEventLoop;
import junit.framework.TestCase;

/**
 * A click low on a scroll bar's track scrolls the view down - through MouseEventOrchestrator, as an app gets its
 * clicks: the bar on a border's right line, the bar inside the view, and the heavy pane's bar.
 */
public class ScrollBarClickTest extends TestCase {

    /** the orchestrator's mouse handler goes in front of the root, as in an app */
    private final SyncEventLoop bus = new SyncEventLoop() {
        @Override
        public EventHandlerContainer appendEventHandler(ConditionalEventHandler eventHandler) {
            return prependEventHandler(eventHandler);
        }
    };
    private final CompositeWithFocusManager root = new CompositeWithFocusManager();

    private static VerticalPanel lines(int count) {
        VerticalPanel content = new VerticalPanel();
        for (int i = 1; i <= count; i++) {
            content.addText(String.format("%-30s", "line " + i));
        }
        return content;
    }

    private void start() throws Exception {
        Canvas canvas = CanvasForTesting.buildCanvasForTestingNoControlCodesInOutput();
        canvas.addComponentSegments(root);
        bus.setRoot(root);
        new MouseEventOrchestrator(null, canvas, bus).appendApplicationMouseEventToClickable(root, null);
    }

    // a click on bar, rowsDown rows from its top
    private void clickOn(Component<?> bar, int rowsDown) {
        Position at = Component.UTIL.getCanvasOffsetFor(bar);
        assertNotNull("the bar is on the canvas", at);
        bus.deliver(click(at.getRow() + rowsDown, at.getCol(), bus));
    }

    public void testTheBarOnABordersLine() throws Exception {
        ScrollView view = new ScrollView(lines(30));
        VerticalPanel box = new VerticalPanel();
        box.setBorder(true);
        box.add(view);
        root.add(0, 0, box);
        view.resize(new Dimension.Simple(6, 30));
        start();
        clickOn(view.vScrollBar, 5);
        assertTrue("scrolled down: top row " + view.getTopRow(), view.getTopRow() > 0);
    }

    public void testTheBarInsideTheView() throws Exception {
        ScrollView view = new ScrollView(lines(30));
        root.add(0, 0, view);
        view.resize(new Dimension.Simple(6, 30));
        start();
        clickOn(view.vScrollBar, 5);
        assertTrue("scrolled down: top row " + view.getTopRow(), view.getTopRow() > 0);
    }

    public void testTheHeavyPanesBar() throws Exception {
        ScrollableComponent pane = new ScrollableComponent(new Dimension.Simple(8, 32), lines(30));
        root.add(0, 0, pane);
        start();
        clickOn(pane.vScrollBar, 5);
        assertTrue("scrolled down: top row " + pane.getOffsetIntoSource().getRow(), pane.getOffsetIntoSource().getRow() > 0);
    }
}

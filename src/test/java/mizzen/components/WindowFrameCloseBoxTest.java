package mizzen.components;

import junit.framework.TestCase;
import mizzen.core.Canvas;
import mizzen.core.TextSnapshot;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventHandlerContainer;
import mizzen.events.mouse.MouseEventOrchestrator;
import mizzen.events.mouse.MouseEventsForTesting;
import mizzen.geom.Dimension;
import mizzen.geom.position.Position;
import mizzen.supportfortesting.CanvasForTesting;
import mizzen.supportfortesting.SyncEventLoop;

/**
 * WindowFrame's close box: a ✕ at the right end of the title bar, there unless setClosable(false). A click on it
 * removes the window from its panel, or runs the close action given instead.
 */
public class WindowFrameCloseBoxTest extends TestCase {

    // the orchestrator goes on the bus as in a running app
    private final SyncEventLoop bus = new SyncEventLoop() {
        @Override
        public EventHandlerContainer appendEventHandler(ConditionalEventHandler eventHandler) {
            return prependEventHandler(eventHandler);
        }
    };
    private final CompositeWithFocusManager screen = new CompositeWithFocusManager();
    private WindowFrame window;

    @Override
    protected void setUp() throws Exception {
        screen.resize(new Dimension.Simple(20, 60));
        window = new WindowFrame(" Notes ", new TextComponent("some text to show"));
        window.resize(new Dimension.Simple(6, 30));
        screen.add(2, 10, window);
        Canvas canvas = CanvasForTesting.buildCanvasForTestingNoControlCodesInOutput();
        canvas.addComponentSegments(screen);
        bus.setRoot(screen);
        new MouseEventOrchestrator(null, canvas, bus).appendApplicationMouseEventToClickable(screen, null);
    }

    /**
     * Returns the window's top row as drawn.
     */
    private String titleRow() {
        return new TextSnapshot(screen.getHeight(), screen.getWidth()).render(screen).split("\n", -1)[2];
    }

    /**
     * Clicks where the close box is: the window's top row, the column before its top right corner.
     */
    private void clickTheCloseBox() {
        Position at = Component.UTIL.getCanvasOffsetFor(window);
        bus.deliver(MouseEventsForTesting.click(at.getRow(), at.getCol() + window.getWidth() - 2, bus));
        bus.drain();
    }

    /** a window has a close box, just left of its top right corner */
    public void testAWindowHasACloseBox() {
        assertTrue(window.isClosable());
        assertEquals(titleRow(), "✕┐", titleRow().substring(10 + 28, 10 + 30));
    }

    /** the close box stays at the right end when the window is resized */
    public void testTheCloseBoxFollowsAResize() {
        window.resize(new Dimension.Simple(6, 40));
        assertEquals(titleRow(), "✕┐", titleRow().substring(10 + 38, 10 + 40));
    }

    /** clicked: the window is removed from its panel */
    public void testAClickRemovesTheWindow() {
        clickTheCloseBox();
        assertFalse(screen.getAddedChildren().contains(window));
    }

    /** with a close action, the click runs it and the window doesn't remove itself */
    public void testACloseActionRunsInstead() {
        StringBuilder ran = new StringBuilder();
        window.setCloseAction(() -> ran.append("closed"));
        clickTheCloseBox();
        assertEquals("closed", ran.toString());
        assertTrue(screen.getAddedChildren().contains(window));
    }

    /** setClosable(false): no close box, and a click there does nothing */
    public void testNotClosable() {
        window.setClosable(false);
        assertFalse(titleRow(), titleRow().contains("✕"));
        clickTheCloseBox();
        assertTrue(screen.getAddedChildren().contains(window));
    }
}

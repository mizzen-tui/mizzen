package mizzen.components.input;

import mizzen.components.Component;
import mizzen.components.CompositeWithFocusManager;
import mizzen.components.TextComponent;
import mizzen.components.composite.HorizontalPanel;
import mizzen.core.Canvas;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventHandlerContainer;
import mizzen.events.focus.RequestFocusEvent;
import mizzen.events.focus.ToFocusable;
import mizzen.events.keyboard.KeyEvent;
import mizzen.events.keyboard.KeyStroke;
import mizzen.events.keyboard.Keys;
import mizzen.events.mouse.MouseEventOrchestrator;
import mizzen.events.mouse.MouseEventsForTesting;
import mizzen.geom.Dimension;
import mizzen.geom.position.Position;
import mizzen.supportfortesting.CanvasForTesting;
import mizzen.supportfortesting.SyncEventLoop;
import junit.framework.TestCase;

/**
 * A click on a dropdown's [v] with the mouse: it closes the list when the list is open, and opens it with focus in it
 * when it is closed, so DOWN then picks the next item. The screen is the sidecar's: one row, "Environment: " and a
 * dropdown, which has focus when the screen opens, so its list is open before anyone touches it (focus opens it).
 * Before, a click on [v] then only moved focus to the button, the next DOWN went into the list without moving, and
 * Enter picked the value already there.
 */
public class DropdownArrowClickTest extends TestCase {

    // the orchestrator goes on the bus first; the app's handlers go in front of it, as in a running app
    private final SyncEventLoop bus = new SyncEventLoop() {
        @Override
        public EventHandlerContainer appendEventHandler(ConditionalEventHandler eventHandler) {
            return prependEventHandler(eventHandler);
        }
    };
    private final CompositeWithFocusManager screen = new CompositeWithFocusManager();
    private final DropdownListBox<String> dropdown = DropdownListBox.fromStrings(new String[] { "dev", "staging", "prod" });

    @Override
    protected void setUp() throws Exception {
        screen.resize(new Dimension.Simple(10, 60));
        HorizontalPanel row = new HorizontalPanel();
        row.add(new TextComponent("Environment: "));
        row.add(dropdown);
        screen.add(0, 0, row);
        Canvas canvas = CanvasForTesting.buildCanvasForTestingNoControlCodesInOutput();
        canvas.addComponentSegments(screen);
        bus.setRoot(screen);
        new MouseEventOrchestrator(null, canvas, bus).appendApplicationMouseEventToClickable(screen, null);
        bus.deliver(new RequestFocusEvent(ToFocusable.UTIL.toFocusable(dropdown)));   // as when the screen opens
        bus.drain();
    }

    /** Clicks the dropdown's [v] with the mouse, as a user would: on its row, two columns in from its right end. */
    private void clickTheArrow() {
        Position at = Component.UTIL.getCanvasOffsetFor(dropdown);
        bus.deliver(MouseEventsForTesting.click(at.getRow(), at.getCol() + dropdown.getWidth() - 2, bus));
        bus.drain();
    }

    /** Sends key to whatever has the keys, as the terminal would. */
    private void press(KeyStroke key) {
        bus.deliver(new KeyEvent("test", key));
        bus.drain();
    }

    public void testAClickOnTheArrowClosesAnOpenListAndTheNextOpensItReadyToPick() {
        assertTrue("focus opened it", dropdown.listBoxVisible());

        clickTheArrow();
        assertFalse("a click on [v] closes it", dropdown.listBoxVisible());

        clickTheArrow();
        assertTrue("the next click opens it", dropdown.listBoxVisible());
        press(Keys.DOWN_KEYSTROKE);
        press(Keys.ENTER_KEYSTROKE);
        assertEquals("DOWN moved to the next item, Enter picked it", "staging", dropdown.getValue());
        assertFalse(dropdown.listBoxVisible());
    }
}

package mizzen.events.mouse;

import mizzen.events.EventBus;
import mizzen.geom.position.Position;
import junit.framework.TestCase;

/**
 * The keys held with a click (Shift, Alt, Ctrl) reach the app: the mouse event an app gets is remade from the
 * terminal's (moved onto the canvas, made relative to a component, passed on to one inside), and each remaking keeps
 * the keys.
 */
public class MouseKeysCarriedTest extends TestCase {

    public void testTheKeysSurviveEachRemaking() {
        RawParsedFromConsoleMouseEvent fromTheTerminal = new RawParsedFromConsoleMouseEvent("parser", MOUSE_ACTION.DOWN_LEFT,
                                                                                             new Position.Simple(4, 9), false, false, true);
        ApplicationMouseEvent onTheCanvas = new ApplicationMouseEvent(fromTheTerminal, MOUSE_ACTION.DOWN_LEFT, new Position.Simple(3, 8));
        assertTrue("onto the canvas", onTheCanvas.isCtrl());
        onTheCanvas.setEventBus(new EventBus.STUBBED());        // as when it is raised: at(..) passes the bus on
        ApplicationMouseEvent inside = onTheCanvas.at(new Position.Simple(1, 2));
        assertTrue("passed on to a component inside", inside.isCtrl());
        assertFalse(inside.isShift());
        assertFalse(inside.isAlt());
        assertEquals("the same source", "parser", inside.getSource());
    }

    public void testAClickWithNoKeysHasNone() {
        ApplicationMouseEvent click = new ApplicationMouseEvent("test", MOUSE_ACTION.DOWN_LEFT, new Position.Simple(0, 0));
        assertFalse(click.isCtrl() || click.isAlt() || click.isShift());
    }
}

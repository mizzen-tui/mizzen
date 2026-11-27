package mizzen.events.keyboard;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import mizzen.events.EventBus;
import mizzen.events.TerminalEvent;
import mizzen.events.mouse.RawParsedFromConsoleMouseEvent;
import junit.framework.TestCase;

/**
 * The mouse events that come out of the reports terminals send, in both formats, as the one parser reads them: the
 * action, the position (from 0) and the keys held. The bytes are what VS Code, PuTTY and MobaXterm sent in
 * MouseCheck (2026-11). The old X10 format: ESC [ M and three bytes, each 32 more than its number. SGR: ESC [ &lt;
 * button ; column ; row, then M (pressed or moved) or m (released). Columns and rows count from 1 in both.
 */
public class MouseReportsFromTerminalsTest extends TestCase {

    private final List<TerminalEvent<?>> raised = new ArrayList<TerminalEvent<?>>();
    private final InputBytesEventParser parser = new InputBytesEventParser();
    private final EventBus bus = new EventBus.STUBBED() {
        @Override
        public EventBus raiseEvent(TerminalEvent<?> te) {
            raised.add(te);
            return this;
        }
    };

    /** Feeds bytes to the parser as one read from the terminal. */
    private void read(byte[] bytes) {
        parser.parseInput(bytes, bytes.length, bus);
    }

    /** Feeds an SGR report, written as its text: "<16;10;5M" is ESC [ &lt; 16 ; 10 ; 5 M. */
    private void sgr(String report) {
        read(("\u001b[" + report).getBytes(StandardCharsets.US_ASCII));
    }

    /** Feeds an X10 report: the button number, column and row as the terminal counts them (from 1). */
    private void x10(int button, int col, int row) {
        read(new byte[] {27, '[', 'M', (byte) (32 + button), (byte) (32 + col), (byte) (32 + row)});
    }

    /** Returns the events raised, each as action, then row,col from 0, then the keys: "DOWN_LEFT 4,9 ctrl". */
    private List<String> events() {
        List<String> shown = new ArrayList<String>();
        for (TerminalEvent<?> te : raised) {
            if (te instanceof RawParsedFromConsoleMouseEvent) {
                RawParsedFromConsoleMouseEvent m = (RawParsedFromConsoleMouseEvent) te;
                shown.add(m.getMouseAction() + " " + m.getMousePosition().getRow() + "," + m.getMousePosition().getCol()
                          + (m.isShift() ? " shift" : "") + (m.isAlt() ? " alt" : "") + (m.isCtrl() ? " ctrl" : ""));
            } else if (te instanceof KeyEvent) {
                shown.add("key " + ((KeyEvent) te).getKeyStroke().getName());
            }
        }
        raised.clear();
        return shown;
    }

    /** Checks that the events raised so far are expected, as events() writes them. */
    private void assertEvents(String what, String... expected) {
        assertEquals(what, java.util.Arrays.asList(expected), events());
    }

    public void testSgrButtonsPressedAndReleased() {
        sgr("<0;10;5M");
        sgr("<0;10;5m");
        assertEvents("left", "DOWN_LEFT 4,9", "UP 4,9");
        sgr("<2;10;5M");
        assertEvents("right: was read as UP", "DOWN_RIGHT 4,9");
        sgr("<1;10;5M");
        assertEvents("middle: was read as DOWN_RIGHT", "DOWN_MIDDLE 4,9");
    }

    public void testSgrKeysHeldWithAClick() {
        sgr("<16;10;5M");
        assertEvents("ctrl", "DOWN_LEFT 4,9 ctrl");
        sgr("<8;10;5M");
        assertEvents("alt (VS Code)", "DOWN_LEFT 4,9 alt");
        sgr("<4;10;5M");
        assertEvents("shift (no terminal tried sent it)", "DOWN_LEFT 4,9 shift");
        sgr("<18;10;5M");
        assertEvents("ctrl with the right button", "DOWN_RIGHT 4,9 ctrl");
    }

    public void testSgrWheelAndDrag() {
        sgr("<64;10;5M");
        sgr("<65;10;5M");
        assertEvents("the wheel: was read as drags", "WHEEL_UP 4,9", "WHEEL_DOWN 4,9");
        sgr("<32;11;5M");
        assertEvents("a left drag: was read as DOWN_LEFT", "DOWN_LEFT_DRAG 4,10");
        sgr("<34;11;5M");
        assertEvents("a right drag", "DOWN_RIGHT_DRAG 4,10");
    }

    public void testSgrPastColumn95() {
        sgr("<0;116;5M");
        assertEvents("column 116", "DOWN_LEFT 4,115");
    }

    public void testX10ButtonsAndRelease() {
        x10(0, 10, 5);
        x10(3, 10, 5);
        assertEvents("left, then the release (which button isn't said)", "DOWN_LEFT 4,9", "UP 4,9");
        x10(2, 10, 5);
        assertEvents("right", "DOWN_RIGHT 4,9");
        x10(1, 10, 5);
        assertEvents("middle", "DOWN_MIDDLE 4,9");
    }

    public void testX10KeysHeldWithAClickAreNoLongerDropped() {
        x10(16, 10, 5);
        assertEvents("ctrl: was dropped, its bytes typed as keys", "DOWN_LEFT 4,9 ctrl");
        x10(8, 10, 5);
        assertEvents("alt", "DOWN_LEFT 4,9 alt");
        x10(16 + 3, 10, 5);
        assertEvents("the release of a ctrl-click", "UP 4,9 ctrl");
    }

    public void testX10WheelDragAndPastColumn95() {
        x10(64, 10, 5);
        x10(65, 10, 5);
        assertEvents("the wheel", "WHEEL_UP 4,9", "WHEEL_DOWN 4,9");
        x10(32, 11, 5);
        assertEvents("a left drag", "DOWN_LEFT_DRAG 4,10");
        x10(0, 116, 5);
        assertEvents("PuTTY sends a byte past 127 for it", "DOWN_LEFT 4,115");
    }

    public void testAReportSplitAcrossTwoReadsAndAKeyAfterIt() {
        read("\u001b[<0;1".getBytes(StandardCharsets.US_ASCII));
        read("0;5MA".getBytes(StandardCharsets.US_ASCII));
        assertEvents("split, then a key", "DOWN_LEFT 4,9", "key A");
    }

    public void testMobaXtermsWheelIsArrowKeys() {
        read(new byte[] {27, 'O', 'A', 27, 'O', 'A', 27, 'O', 'A'});
        assertEvents("three Up keys a notch", "key Up", "key Up", "key Up");
    }
}

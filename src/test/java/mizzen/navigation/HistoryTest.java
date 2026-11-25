package mizzen.navigation;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

/** A History follows a browser's rules: Back and Forward move the mark; a new place drops what was ahead. */
public class HistoryTest extends TestCase {

    private String showing = "A";                                 // the component's place, as it would show it
    private final List<String> shown = new ArrayList<String>();
    private final History<String> history = new History<String>(() -> showing, (place) -> {
        showing = place;
        shown.add(place);
    });

    public void testBackAndForwardMoveTheMarkAndANewPlaceDropsWhatWasAhead() {
        history.go("B");
        history.go("C");
        assertTrue(history.back());
        assertEquals("B", showing);
        assertTrue(history.canGoForward());
        history.go("D");
        assertFalse("C was dropped", history.canGoForward());
        assertTrue(history.back());
        assertTrue(history.back());
        assertEquals("A", showing);
        assertFalse(history.back());
        assertEquals("[B, C, B, D, B, A]", shown.toString());
    }

    /** leaving a place asks for it again: Back returns to where the reader was in it, not where they arrived */
    public void testBackReturnsToWhereTheReaderWas() {
        history.go("B");
        showing = "B, scrolled";
        history.go("C");
        history.back();
        assertEquals("B, scrolled", showing);
    }

    public void testListenersHearEachChangeAndButtonsFollow() {
        List<String> heard = new ArrayList<String>();
        history.onChange(() -> heard.add(history.canGoBack() + "/" + history.canGoForward()));
        HistoryButtons buttons = new HistoryButtons(history);
        assertFalse(buttons.isNeeded());
        history.go("B");
        history.back();
        history.clear();
        assertEquals("[true/false, false/true, false/false]", heard.toString());
        assertFalse(buttons.isNeeded());
    }
}

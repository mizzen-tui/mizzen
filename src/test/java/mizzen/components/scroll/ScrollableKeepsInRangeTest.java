package mizzen.components.scroll;

import mizzen.components.composite.VerticalPanel;
import mizzen.geom.Dimension;
import junit.framework.TestCase;

/**
 * A scroll pane made taller while scrolled to the bottom shows more of the lines above, not blank rows past the end;
 * one not scrolled that far stays where it was.
 */
public class ScrollableKeepsInRangeTest extends TestCase {

    private static VerticalPanel lines(int count) {
        VerticalPanel content = new VerticalPanel();
        for (int i = 1; i <= count; i++) {
            content.addText(String.format("%-20s", "log line " + i));
        }
        return content;
    }

    public void testScrolledToTheEndThenTallerShowsNoEmptyRows() {
        ScrollableComponent log = new ScrollableComponent(new Dimension.Simple(14, 30), lines(30));   // 12 rows inside
        log.resize(new Dimension.Simple(11, 30));                                                      // squeezed: 9 inside
        log.setViewOffset(30 - 9, 0);                                                                  // its last 9 lines
        log.resize(new Dimension.Simple(14, 30));                                                      // the room back
        assertEquals("its last 12 lines, none empty", 30 - 12, log.getOffsetIntoSource().getRow());
    }

    public void testNotAtTheEndTheTopLineStays() {
        ScrollableComponent log = new ScrollableComponent(new Dimension.Simple(11, 30), lines(30));
        log.setViewOffset(5, 0);
        log.resize(new Dimension.Simple(14, 30));
        assertEquals("room to spare below: it stays where it was", 5, log.getOffsetIntoSource().getRow());
    }
}

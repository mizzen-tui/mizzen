package mizzen.components;

import mizzen.components.composite.VerticalPanel;
import mizzen.components.scroll.ScrollableComponent;
import mizzen.geom.Dimension;
import junit.framework.TestCase;

/**
 * A fold whose content is a scroll pane, as the IELTS console shows more than four notices: six lines in a pane 6
 * rows by 40 (4 inside its frame), in a fold resized to the screen's width while closed. A scroll pane can't go back
 * to "its own size" (resize(null)): it is a window onto its content, sized from outside. So the fold leaves it at
 * the height it was given, and opening shows it at that height, as wide as the fold.
 */
public class CollapsiblePanelHoldingAPaneTest extends TestCase {

    /** Returns a scroll pane 6 rows by 40 holding six lines, as the console's notices are. */
    private static ScrollableComponent notices() {
        VerticalPanel lines = new VerticalPanel();
        for (int i = 1; i <= 6; i++) {
            lines.addText("- warning " + i);
        }
        return new ScrollableComponent(new Dimension.Simple(6, 40), lines);
    }

    public void testResizedWhileClosedItDoesNotEndTheApp() {
        CollapsiblePanel fold = new CollapsiblePanel("6 warnings", notices());
        fold.resize(new Dimension.Simple(3, 150));        // threw a NullPointerException: the console quit at start-up
        assertEquals("closed: its frame and title", 3, fold.getHeight());
        assertEquals(150, fold.getWidth());
    }

    public void testOpenedItShowsThePaneAtItsHeightAsWideAsTheFold() {
        ScrollableComponent pane = notices();
        CollapsiblePanel fold = new CollapsiblePanel("6 warnings", pane);
        fold.resize(new Dimension.Simple(3, 150));
        fold.setOpen(true);
        assertEquals("the pane keeps its 6 rows", 6, pane.getHeight());
        assertEquals("inside the fold's frame", 148, pane.getWidth());
        fold.setOpen(false);
        assertEquals("closed again", 3, fold.getHeight());
    }
}

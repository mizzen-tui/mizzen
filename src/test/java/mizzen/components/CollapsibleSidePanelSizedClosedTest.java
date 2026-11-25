package mizzen.components;

import mizzen.components.composite.HorizontalPanel;
import mizzen.components.scroll.ScrollableComponent;
import mizzen.geom.Dimension;
import junit.framework.TestCase;

/**
 * A side panel that has been closed and opened again still takes the size its parent gives it. An app that starts
 * with the panel closed (a reader on a narrow screen) sizes it, the reader opens it, and the app sizes it open:
 * <pre>
 *     side.collapse();                                  // the app's first layout: closed
 *     side.resize(new Dimension.Simple(20, 5));         // the strip
 *     side.expand();                                    // the reader opens it
 *     side.resize(new Dimension.Simple(20, 30));        // the app gives it 30 columns: it is 30 wide, its content too
 * </pre>
 * Before, that last resize was undone: the panel passed the 30 to its content without taking it itself, and its
 * frame, still the size it had when opened, sized the content back to that.
 */
public class CollapsibleSidePanelSizedClosedTest extends TestCase {

    /** Returns a component's size as "rows x columns", for a readable failure. */
    private static String sizes(Component<?> c) {
        return c.getHeight() + "x" + c.getWidth();
    }

    /** Returns a side panel in a row, around a scroll pane that has no size of its own until it is given one. */
    private static CollapsibleSidePanel sidePanel(ScrollableComponent content) {
        CollapsibleSidePanel side = new CollapsibleSidePanel(content);
        new HorizontalPanel().add(side);
        return side;
    }

    public void testClosedSizedThenOpenedItTakesTheSizeGivenOpen() {
        ScrollableComponent content = new ScrollableComponent(new TextComponent("one\ntwo\nthree"));
        CollapsibleSidePanel side = sidePanel(content);
        side.collapse();
        side.resize(new Dimension.Simple(20, side.getWidth()));
        side.expand();
        side.resize(new Dimension.Simple(20, 30));
        assertEquals("the panel", "20x30", sizes(side));
        assertEquals("its content", "20x30", sizes(content));
    }

    public void testClosedAndOpenedBeforeBeingSizedItTakesTheSizeGiven() {
        ScrollableComponent content = new ScrollableComponent(new TextComponent("one\ntwo\nthree"));
        CollapsibleSidePanel side = sidePanel(content);
        side.collapse();
        side.expand();
        side.resize(new Dimension.Simple(20, 30));
        assertEquals("the panel", "20x30", sizes(side));
        assertEquals("its content", "20x30", sizes(content));
    }

    public void testSizedOpenThenClosedItIsTheStripOnly() {
        ScrollableComponent content = new ScrollableComponent(new TextComponent("one\ntwo\nthree"));
        CollapsibleSidePanel side = sidePanel(content);
        side.resize(new Dimension.Simple(20, 30));
        side.collapse();
        assertEquals("the strip, not the strip and a gap 25 wide", 5, side.getWidth());
    }

    public void testNeverClosedItTakesTheSizeGiven() {
        ScrollableComponent content = new ScrollableComponent(new TextComponent("one\ntwo\nthree"));
        CollapsibleSidePanel side = sidePanel(content);
        side.resize(new Dimension.Simple(20, 30));
        assertEquals("the panel", "20x30", sizes(side));
        assertEquals("its content", "20x30", sizes(content));
    }
}

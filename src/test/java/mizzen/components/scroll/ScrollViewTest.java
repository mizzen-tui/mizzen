package mizzen.components.scroll;

import mizzen.components.BoundedComponent;
import mizzen.components.CollapsiblePanel;
import mizzen.components.Component;
import mizzen.components.SimpleBorder;
import mizzen.components.composite.VerticalPanel;
import mizzen.geom.Dimension;
import junit.framework.TestCase;

/**
 * ScrollView: as big as its content until it is given a size; given one smaller than the content, a scroll bar in
 * its right column and scrolling kept in range; given its own size back (resize(null)), as big as its content again.
 * And the case it was made for: inside a fold that a fixed-size screen squeezes (squeezeToFit).
 */
public class ScrollViewTest extends TestCase {

    private static VerticalPanel lines(int count) {
        VerticalPanel content = new VerticalPanel();
        for (int i = 1; i <= count; i++) {
            content.addText(String.format("%-30s", "line " + i));
        }
        return content;
    }

    private static String size(Component<?> c) {
        return c.getHeight() + "x" + c.getWidth();
    }

    public void testNeverSizedItIsAsBigAsItsContent() {
        ScrollView view = new ScrollView(lines(15));
        assertEquals("15x30", size(view));
        assertFalse(view.canScroll());
    }

    public void testNeverSizedItFollowsItsContent() {
        VerticalPanel content = lines(3);
        ScrollView view = new ScrollView(content);
        new VerticalPanel().add(view);
        content.addText("line 4");
        assertEquals("4x30", size(view));
    }

    public void testSizedSmallerItScrollsWithABar() {
        ScrollView view = new ScrollView(lines(15));
        view.resize(new Dimension.Simple(6, 30));
        assertEquals("6x30", size(view));
        assertTrue(view.canScroll());
        view.pageDown();
        assertEquals("a page less one row of overlap", 5, view.getTopRow());
        view.scrollTo(100);
        assertEquals("the last 6 rows", 9, view.getTopRow());
        view.up(20);
        assertEquals(0, view.getTopRow());
    }

    public void testSizedBigEnoughThereIsNoBar() {
        ScrollView view = new ScrollView(lines(4));
        view.resize(new Dimension.Simple(6, 30));
        assertEquals("6x30", size(view));
        assertFalse(view.canScroll());
        view.down(3);
        assertEquals(0, view.getTopRow());
    }

    public void testItsOwnSizeAgainAfterResizeNull() {
        ScrollView view = new ScrollView(lines(15));
        view.resize(new Dimension.Simple(6, 30));
        view.down(4);
        view.resize(null);
        assertEquals("15x30", size(view));
        assertFalse(view.canScroll());
        assertEquals(0, view.getTopRow());
    }

    /** the fixed-size screen of 20 rows: the fold opens with more lines than the room left, the view scrolls them */
    public void testInAFoldSqueezedByAFixedScreen() {
        VerticalPanel screen = new VerticalPanel();
        BoundedComponent.DONOTHING log = new BoundedComponent.DONOTHING(3, 40);
        ScrollView view = new ScrollView(lines(15));
        CollapsiblePanel fold = new CollapsiblePanel("Output", view);
        screen.add(new BoundedComponent.DONOTHING(1, 40));
        screen.add(new BoundedComponent.DONOTHING(5, 40));
        screen.add(fold);
        screen.add(log);
        screen.add(new BoundedComponent.DONOTHING(1, 40));
        screen.onResizeExpandDown(log).squeezeToFit();
        screen.resize(new Dimension.Simple(20, 40));

        fold.setOpen(true);
        assertEquals("the fold: 20 - 1 - 5 - 1", 13, fold.getHeight());
        assertEquals("the rows under the title and inside the frame", 10, view.getHeight());
        assertTrue(view.canScroll());
        assertTrue("the bar on the fold's right line: the border draws it", view.vScrollBar.getParentContainer() instanceof SimpleBorder);
        assertEquals("so the view keeps the whole inside width", 30, view.getWidth());

        fold.setOpen(false);
        assertEquals(10, log.getHeight());
        assertFalse("off the line", view.vScrollBar.getParentContainer() instanceof SimpleBorder);
        fold.setOpen(true);
        assertTrue("squeezed again", view.canScroll());
        assertTrue(view.vScrollBar.getParentContainer() instanceof SimpleBorder);
    }

    /** a click on the fold's right line, beside the view, reaches the bar: it can be dragged there */
    public void testAClickOnTheLineReachesTheBar() {
        VerticalPanel screen = new VerticalPanel();
        BoundedComponent.DONOTHING log = new BoundedComponent.DONOTHING(3, 40);
        ScrollView view = new ScrollView(lines(15));
        CollapsiblePanel fold = new CollapsiblePanel("Output", view);
        screen.add(fold);
        screen.add(log);
        screen.onResizeExpandDown(log).squeezeToFit();
        screen.resize(new Dimension.Simple(10, 40));
        fold.setOpen(true);
        // the fold: its top line (row 0), the title (row 1), the view from row 2; the right line at column 31
        Component<?> at = mizzen.components.GetComponentAtOffset.UTIL.getComponentAtOffset(screen, new mizzen.geom.position.Position.Simple(3, 31));
        assertSame(mizzen.components.HasName.UTIL.getName(at), view.vScrollBar, at);
    }

    /** with no border beside it, the bar takes the view's last column */
    public void testWithNoBorderBesideItTheBarIsInside() {
        ScrollView view = new ScrollView(lines(15));
        new VerticalPanel().add(view);
        view.resize(new Dimension.Simple(6, 30));
        assertTrue(view.canScroll());
        assertFalse(view.vScrollBar.getParentContainer() instanceof SimpleBorder);
    }
}

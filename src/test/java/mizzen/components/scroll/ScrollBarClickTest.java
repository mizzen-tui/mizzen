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

    /**
     * After a click on a pane's bar, focus stays on what had it (the pane, the view) and DOWN still scrolls: the bar is
     * the mouse's, its keys are the pane's. For the heavy pane, ScrollView's bar inside it, and on a border's line.
     */
    public void testAfterAClickOnTheBarTheKeysStillScroll() throws Exception {
        ScrollableComponent pane = new ScrollableComponent(new Dimension.Simple(8, 32), lines(30));
        ScrollView inside = new ScrollView(lines(30));
        ScrollView onTheLine = new ScrollView(lines(30));
        VerticalPanel box = new VerticalPanel();
        box.setBorder(true);
        box.add(onTheLine);
        root.add(0, 0, pane);
        root.add(10, 0, inside);
        root.add(18, 0, box);
        inside.resize(new Dimension.Simple(6, 30));
        onTheLine.resize(new Dimension.Simple(6, 30));
        start();
        assertEquals("heavy", "focus=ScrollableComponent downScrolled=1",
                focusThenClickThenDown(pane, pane.vScrollBar, () -> pane.getOffsetIntoSource().getRow()));
        assertEquals("inside", "focus=ScrollView downScrolled=1", focusThenClickThenDown(inside, inside.vScrollBar, inside::getTopRow));
        assertEquals("on the line", "focus=ScrollView downScrolled=1", focusThenClickThenDown(onTheLine, onTheLine.vScrollBar, onTheLine::getTopRow));
    }

    /** a drag along the bar scrolls too, and leaves focus where it was */
    public void testADragOnTheBarScrollsWithoutTakingFocus() throws Exception {
        ScrollView view = new ScrollView(lines(30));
        VerticalPanel box = new VerticalPanel();
        box.setBorder(true);
        box.add(view);
        root.add(0, 0, box);
        view.resize(new Dimension.Simple(6, 30));
        start();
        bus.deliver(new mizzen.events.focus.RequestFocusEvent(mizzen.events.focus.ToFocusable.UTIL.toFocusable(view)));
        Position at = Component.UTIL.getCanvasOffsetFor(view.vScrollBar);
        bus.deliver(mizzen.events.mouse.MouseEventsForTesting.drag(at.getRow() + 4, at.getCol(), bus));
        bus.drain();
        assertTrue("scrolled: top row " + view.getTopRow(), view.getTopRow() > 0);
        assertTrue("the view kept focus", mizzen.events.focus.ToFocusable.UTIL.toFocusable(view).hasFocus());
    }

    // the scrolled component focused, a click on its bar, then DOWN: who has focus, and did DOWN scroll?
    private String focusThenClickThenDown(Component<?> scrolled, Component<?> bar, java.util.function.IntSupplier topRow) {
        bus.deliver(new mizzen.events.focus.RequestFocusEvent(mizzen.events.focus.ToFocusable.UTIL.toFocusable(scrolled)));
        int before = topRow.getAsInt();
        clickOn(bar, 2);                                     // a third of the way down: room left for DOWN
        bus.drain();
        int top = topRow.getAsInt();
        assertTrue("the click scrolled", top > before);
        bus.deliver(new mizzen.events.keyboard.KeyEvent("test", mizzen.events.keyboard.Keys.DOWN_KEYSTROKE));
        bus.drain();
        mizzen.events.focus.Focusable f = mizzen.events.focus.FocusManager.UTIL.findCurrentFocus(root.getFocusManager());
        String focus = f == null || f.getFocusComponent() == null ? "-" : f.getFocusComponent().getClass().getSimpleName();
        return "focus=" + focus + " downScrolled=" + (topRow.getAsInt() - top);
    }

    /** an unfocused bar's change still reaches its onChange: the focus tree offers it to the children not focused */
    public void testAnUnfocusedBarsChangeReachesItsListener() throws Exception {
        ScrollView view = new ScrollView(lines(30));
        VerticalPanel box = new VerticalPanel();
        box.setBorder(true);
        box.add(view);
        root.add(0, 0, box);
        view.resize(new Dimension.Simple(6, 30));
        start();
        bus.deliver(new mizzen.events.focus.RequestFocusEvent(mizzen.events.focus.ToFocusable.UTIL.toFocusable(view)));
        view.vScrollBar.onClick(click(5, 0, bus));       // as the orchestrator will: no focus asked for
        bus.drain();
        assertTrue("scrolled: top row " + view.getTopRow(), view.getTopRow() > 0);
        assertTrue("the view kept focus", mizzen.events.focus.ToFocusable.UTIL.toFocusable(view).hasFocus());
    }

    /** PgDn in a fold's ScrollView: focused, with more lines than rows (the sidecar saw DOWN work but not PgDn) */
    public void testPageDownInAFoldsScrollView() throws Exception {
        ScrollView view = new ScrollView(lines(30));
        mizzen.components.CollapsiblePanel fold = new mizzen.components.CollapsiblePanel("Output", view);
        root.add(0, 0, fold);
        fold.setOpen(true);
        fold.resize(new Dimension.Simple(10, 34));
        start();
        bus.deliver(new mizzen.events.focus.RequestFocusEvent(mizzen.events.focus.ToFocusable.UTIL.toFocusable(view)));
        int top = view.getTopRow();
        bus.deliver(new mizzen.events.keyboard.KeyEvent("test", mizzen.events.keyboard.Keys.PGDN_KEYSTROKE));
        bus.drain();
        mizzen.events.focus.Focusable f = mizzen.events.focus.FocusManager.UTIL.findCurrentFocus(root.getFocusManager());
        assertTrue("PgDn scrolled: " + (view.getTopRow() - top) + " rows; view " + view.getHeight() + " rows; focus "
                + (f == null ? "-" : mizzen.components.HasName.UTIL.getName(f.getFocusComponent())), view.getTopRow() - top > 1);
    }
}

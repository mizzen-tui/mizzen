package mizzen.components.scroll;

import mizzen.components.Component;
import mizzen.components.ComponentWithFocus;
import mizzen.components.HasTitleAndBorder;
import mizzen.components.composite.Composite;
import mizzen.controlcodes.color.Color;
import mizzen.events.ChainedEventHandler;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.keyboard.AsKeyboardHandler;
import mizzen.events.keyboard.KeyEvent;
import mizzen.events.keyboard.KeyInputEventHandler;
import mizzen.events.keyboard.KeyStroke;
import mizzen.events.keyboard.Keys;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;
import mizzen.util.RecursionGuard;

/**
 * A light scroll pane: a window onto its content, with a scroll bar only when the content doesn't fit - no border,
 * no footer. Until something gives it a size it is exactly as big as its content and shows all of it, so wrapping a
 * component in one changes nothing until room runs out.
 * <pre>
 *     screen.onResizeExpandDown(log).squeezeToFit();
 *     screen.add(new CollapsiblePanel("Output", new ScrollView(output)));
 *     // the fold opens with 15 lines but the screen has 10 rows left: the fold is squeezed, the ScrollView gets
 *     // the rows under the title, and a scroll bar appears on the fold's right line; closed again, the bar goes
 * </pre>
 * The bar goes on the right line of the box the view is in, when that box has a border and the view reaches it (a
 * fold's frame, a bordered panel): the view keeps its whole width. Elsewhere it takes the view's last column.
 * <p/>
 * Its size:
 * <pre>
 *     never sized, or resize(null)   as big as its content, following it as it grows or shrinks; no bar
 *     resize(d)                      d; a bar while the content is taller than d
 * </pre>
 * Scrolling: UP, DOWN, PgUp, PgDn while focus is in it (on it, or on something inside that doesn't use the key),
 * and the scroll bar with the mouse. Focus goes to the content if it can take it, else to the view; it shows on the
 * scroll bar. Vertical only, so far.
 */
public class ScrollView extends ComponentWithFocus<Composite, ScrollView> implements CanScrollToView {

    private static final KeyStroke[] SCROLL_KEYS = {
        Keys.UP_KEYSTROKE, Keys.DOWN_KEYSTROKE, Keys.PGUP_KEYSTROKE, Keys.PGDN_KEYSTROKE
    };

    private final Component<?> content;
    private final WindowViewComponent viewer;
    final ScrollBarVertical vScrollBar;            // package: for its test
    private Dimension sizeGiven;            // the size given with resize(..); null: as big as its content
    private boolean scrolls;                // the content is taller than the view: the bar shows
    private boolean barOnTheLine;           // the bar is on the right line of the box around this view (its border's)
    private boolean hilited;

    private final ChainedEventHandler ownHandlers = ChainedEventHandler.useChainOfResponsibilityStrategy(this);
    private final RecursionGuard layoutGuard = new RecursionGuard();

    /** in its theme's colours */
    public ScrollView(Component<?> content) {
        this(null, content);
    }

    public ScrollView(Color color, Component<?> content) {
        super(color, new Composite());
        this.content = content;

        viewer = new WindowViewComponent(color, new Dimension.Simple(content.getHeight(), content.getWidth()), content);
        viewer.setOnViewSourcResize((size) -> layOut());          // the content grew or shrank
        getPanel().add(Position.ZERO, viewer);

        vScrollBar = new ScrollBarVertical(color, Position.ZERO, 0).enableKeyEvents(false)
                                                              .setTabStop(false);   // the mouse's: not a TAB stop
        vScrollBar.setViewedSize(new Rectangle.Delegate(content), new Rectangle.Delegate(viewer));
        vScrollBar.onChange((te) -> scrollTo(vScrollBar.getValue().getRow()));
        getPanel().add(vScrollBar);
        vScrollBar.hide();

        ownHandlers.appendEventHandler(new WindowViewComponent.ScrollToViewHandler(() -> viewer, this));
        ownHandlers.appendEventHandler(new KeyInputEventHandler(SCROLL_KEYS, (te) -> true, (te) -> {
            KeyEvent key = (KeyEvent) te;
            if (key.isKeyStroke(Keys.UP_KEYSTROKE)) {
                up(1);
            } else if (key.isKeyStroke(Keys.DOWN_KEYSTROKE)) {
                down(1);
            } else if (key.isKeyStroke(Keys.PGUP_KEYSTROKE)) {
                pageUp();
            } else {
                pageDown();
            }
        }));
        ConditionalEventHandler own = ownHandlers.asConditionalEventHandler();
        focus().takeFocusItselfWhenNoChildCan()
               .handleKeys(AsKeyboardHandler.UTIL.toKeyboardHandler(own))
               .handleEvents(new ConditionalEventHandler.Impl(
                       (te) -> !(te instanceof KeyEvent) && own.canHandle(te) != null,
                       (te) -> own.handle(te)));
    }

    public Component<?> getContent() {
        return content;
    }

    /**
     * d: the size it shows the content in - a bar appears while the content is taller; null: as big as its content
     * again, scrolled back to the top (a panel that squeezed it to fit releases it this way: squeezeToFit).
     */
    @Override
    public void resize(Dimension d) {
        sizeGiven = d == null ? null : new Dimension.Simple(d.getHeight(), d.getWidth());
        layOut();
    }

    /** is the scroll bar showing - is the content taller than the view? */
    public boolean canScroll() {
        return scrolls;
    }

    /** the content's row at the top of the view */
    public int getTopRow() {
        return viewer.getOffsetIntoSource().getRow();
    }

    /** shows the content from that row, kept between the first row and the last view-full; true if it moved */
    public boolean scrollTo(int row) {
        int top = Math.max(0, Math.min(row, content.getHeight() - viewer.getHeight()));
        boolean moved = viewer.setViewOffset(top, 0);
        if (moved) {
            vScrollBar.setOffset(new Position.Simple(top, 0));
            markAsDirty();
        }
        return moved;
    }

    public void up(int rows) {
        scrollTo(getTopRow() - rows);
    }

    public void down(int rows) {
        scrollTo(getTopRow() + rows);
    }

    public void pageUp() {
        up(Math.max(1, viewer.getHeight() - 1));
    }

    public void pageDown() {
        down(Math.max(1, viewer.getHeight() - 1));
    }

    /** a component inside (a focused input, say) brought into view */
    @Override
    public boolean scrollToView(Rectangle targetToView) {
        Position offset = viewer.calculateScrollToViewOffset(targetToView);
        return offset != null && scrollTo(offset.getRow());
    }

    // focus shows on the bar: there is no border to hilite
    @Override
    public void hilite() {
        hilited = true;
        vScrollBar.hilite();
    }

    @Override
    public void unHilite() {
        hilited = false;
        vScrollBar.unHilite();
    }

    /**
     * The view, the bar and the panel for the size given, or for the content's size. Runs again when the content
     * changes size: given a size, the bar comes or goes; not, this follows the content.
     * <p/>
     * The bar goes on the right line of the box this view is in, when that box has a border and this view reaches
     * it (a fold's frame, a bordered panel): the view keeps its whole width. Else it takes the view's last column.
     */
    private void layOut() {
        layoutGuard.execute(() -> {
            if (sizeGiven == null) {
                scrolls = false;
                barInside(false, 0, 0);
                viewer.resize(new Dimension.Simple(content.getHeight(), content.getWidth()));
                scrollTo(0);
                getPanel().setBounds(null);              // as big as the view: its parent hears if that changed
            } else {
                int height = sizeGiven.getHeight(), width = sizeGiven.getWidth();
                scrolls = content.getHeight() > height && width > 1;
                getPanel().setBounds(sizeGiven);
                boolean onTheLine = scrolls && barOnTheLine(height);
                int viewWidth = scrolls && ! onTheLine ? width - 1 : width;
                viewer.resize(new Dimension.Simple(height, viewWidth));
                if ( ! onTheLine) {
                    barInside(scrolls, viewWidth, height);
                }
                if (scrolls && hilited) {
                    vScrollBar.hilite();
                }
                scrollTo(getTopRow());                   // kept in range: the content or the view may be smaller now
                vScrollBar.setOffset(new Position.Simple(getTopRow(), 0));
                vScrollBar.markAsDirty();
            }
            markAsDirty();
        });
    }

    // the bar on the right line of the box around this view, height rows; false: no such line beside it
    private boolean barOnTheLine(int height) {
        if (getPanel().containsChild(vScrollBar)) {
            getPanel().remove(vScrollBar);
        }
        vScrollBar.setRectangle(new Rectangle.Simple(Position.ZERO, new Dimension.Simple(height, 1)));
        barOnTheLine = HasTitleAndBorder.UTIL.putOnRightLineBeside(this, vScrollBar);   // the border draws it: its parent
        return barOnTheLine;
    }

    // the bar in this view's own panel, at column col, height rows; shown or not
    private void barInside(boolean shown, int col, int height) {
        if (barOnTheLine) {
            HasTitleAndBorder.UTIL.takeOffRightLine(this);
            barOnTheLine = false;
        }
        vScrollBar.setRectangle(new Rectangle.Simple(new Position.Simple(0, col), new Dimension.Simple(height, 1)));
        if ( ! getPanel().containsChild(vScrollBar)) {
            getPanel().add(vScrollBar);
        }
        if (shown) {
            vScrollBar.show();
        } else {
            vScrollBar.hide();
        }
    }
}

package mizzen.components;

import mizzen.components.composite.Composite;
import mizzen.components.composite.VerticalPanel;
import mizzen.components.input.Button;
import mizzen.components.scroll.ScrollView;
import mizzen.controlcodes.color.Color;
import mizzen.geom.CanResize;
import mizzen.geom.Dimension;
import mizzen.util.RecursionGuard;
import mizzen.util.StringUtils;

/**
 * A framed title with a (+)/(-) button that opens and closes the content under it. It starts closed.
 * <p/>
 * Its height follows: closed, the frame and the title (3 rows for a one-line title); open, that and the content. Given a
 * size with {@link #resize}, the width is kept and the content takes the frame's inner width; open, the content takes
 * the rows left under the title, so a parent can make it fill; closed, the height given is ignored. The (+) stays at
 * the right edge.
 * <pre>
 *     CollapsiblePanel notices = new CollapsiblePanel("2 warnings", lines);
 *     notices.resize(new Dimension.Simple(3, screenWidth));   // closed: 3 rows; open: 3 + the lines
 *     notices.setOpen(wasOpen);                               // after rebuilding it: keep the operator's choice
 * </pre>
 * Without colours given, the button is in the theme's button colour and the frame in the panel's colour.
 */
public class CollapsiblePanel extends AbstractComponentWrappper<VerticalPanel>  {

    static final String show_BUTTON_TEXT = "(+)";
    static final String hide_BUTTON_TEXT = "(-)";

    final ButtonBar titleBanner;                // package: for its test
    final Button openCloseButton;
    private final Component<?> panelToHide;
    private TextComponent spacer;               // pushes the button to the right edge; null when not needed
    private Dimension sizeGiven;                // the last size given to resize(..); null: its own (natural) size

    /** as the constructor with a colour first, in its theme's colours */
    public CollapsiblePanel(Component<?> titleComponent, Component<?> panelToHide) {
        this((Color) null, titleComponent, panelToHide);
    }

    /** as the constructor with a colour first, in its theme's colours */
    public CollapsiblePanel(String titleLabel, Component<?> panelToHide) {
        this((Color) null, titleLabel, panelToHide);
    }

    /** color, borderColor: null for the theme's (the frame then follows the panel's colour) */
    public CollapsiblePanel(Color color, Color borderColor, Component<?> titleComponent, Component<?> panelToHide) {
        super(color, new Frame());
        this.getWrappedComponent().setBorderColor(borderColor);

        this.panelToHide = panelToHide;

        titleBanner = new ButtonBar().setNoBorderChars();
        openCloseButton = new Button(show_BUTTON_TEXT);
        titleBanner.addComponent(titleComponent);
        titleBanner.addComponent(openCloseButton);
        fitTitle(panelToHide.getWidth());

        this.getWrappedComponent().add(titleBanner);
        this.getWrappedComponent().add(panelToHide);
        ((Frame) this.getWrappedComponent()).onContentResized(panelToHide, this::contentResized);

        // a push button: its "change" is a press
        openCloseButton.onChange((te) -> setOpen( ! isOpen()));

        panelToHide.hide();
    }

    public CollapsiblePanel(Color color, Component<?> titleComponent, Component<?> panelToHide) {
        this(color, null, titleComponent, panelToHide);
    }

    public CollapsiblePanel(Color color, String titleLabel, Component<?> panelToHide) {
        this(color, null, new TextComponent(titleLabel), panelToHide);
    }

    public CollapsiblePanel(Color color, Color borderColor, String titleLabel, Component<?> panelToHide) {
        this(color, borderColor, new TextComponent(titleLabel), panelToHide);
    }

    /** is the content shown? */
    public boolean isOpen() {
        return getWrappedComponent().isChildVisible(panelToHide);
    }

    /** opens (shows the content) or closes it, as the (+)/(-) button does; the height follows */
    public CollapsiblePanel setOpen(boolean open) {
        if (open == isOpen()) {
            return this;
        }
        if (open) {
            panelToHide.show();
        } else {
            panelToHide.hide();
        }
        openCloseButton.setButtonText(open ? hide_BUTTON_TEXT : show_BUTTON_TEXT);
        if (sizeGiven != null) {
            // sized from outside, its size is fixed: give it the height for open or closed
            resize(new Dimension.Simple(heightFor(open, -1), sizeGiven.getWidth()));
        }
        return this;
    }

    // the frame (2), the title and, open, the content: the rows asked for, or else the content's own height
    private int heightFor(boolean open, int rowsAskedFor) {
        int closed = titleBanner.getHeight() + 2;
        if ( ! open) {
            return closed;
        }
        return rowsAskedFor >= 0 ? Math.max(closed, rowsAskedFor) : closed + panelToHide.getHeight();
    }

    /**
     * Makes the title bar as wide as innerWidth: a spacer between the title and the button keeps the button at the
     * right edge. A spacer already that wide is left as it is: replacing it narrows the title bar for a moment (the old
     * one out, the new one not yet in), and the fold's parents would hear of a size it doesn't mean.
     * <pre>
     *     fitTitle(207);   // closing at 209 columns: the spacer is already right, nothing changes
     * </pre>
     */
    private void fitTitle(int innerWidth) {
        int spacerWidth = spacer == null ? 0 : spacer.getWidth();
        int titleAndButton = titleBanner.getWidth() - spacerWidth;
        if (Math.max(0, innerWidth - titleAndButton) == spacerWidth) {
            return;
        }
        if (spacer != null) {
            titleBanner.remove(spacer);
            spacer = null;
        }
        int room = innerWidth - titleBanner.getWidth();
        if (room > 0) {
            spacer = new TextComponent(StringUtils.repeat(" ", room));
            titleBanner.insertComponent(1, spacer);
        }
    }

    private final RecursionGuard contentResizedGuard = new RecursionGuard();

    /**
     * Content filled or changed after the fold was made (a program building a screen piece by piece): never sized
     * from outside, the fold is as wide as its content, open or closed, so the title bar is fitted again. Sized from
     * outside, its width is fixed and resize(..) fits the title.
     * <pre>
     *     CollapsiblePanel fold = new CollapsiblePanel("Output", log);   // log empty: the title bar fits a width of 0
     *     log.addText("copying 1 of 24");                                // the title bar now spans the log's width
     * </pre>
     */
    private void contentResized() {
        contentResizedGuard.execute(() -> {
            if (sizeGiven == null) {
                fitTitle(panelToHide.getWidth());
            }
        });
    }

    /**
     * The frame's panel, which also reports a change in the content's size while the content is hidden: a hidden
     * child doesn't count toward a panel's size, so its change would stop here and the fold would not hear it.
     */
    private static class Frame extends VerticalPanel {
        private Component<?> content;
        private Runnable onContentResized;

        void onContentResized(Component<?> content, Runnable onContentResized) {
            this.content = content;
            this.onContentResized = onContentResized;
        }

        @Override
        public void childResized(Component<?> child) {
            super.childResized(child);
            if (child == content && onContentResized != null) {
                onContentResized.run();
            }
        }
    }

    private boolean resizing = false;

    /**
     * d: the size it is given (see the class comment); null: its own size again - as wide as its content, as high as
     * open or closed needs - as when it was never sized. A panel that squeezes it to fit (squeezeToFit) releases it
     * that way. The content goes back to its own size too, if it is a panel or wraps one; other content keeps the
     * size it was last given.
     */
    @Override
    public void resize(Dimension d) {
        if (resizing) { // super(ancestor) can indirectly call child again - not now, but not lost either:
            // the parent hears of this resize and may answer with a size of its own - a panel that squeezes it to fit
            // (squeezeToFit) squeezes it as it opens. Dropped, the fold would stay at a size the parent no longer means
            // (open, too tall for a fixed screen: the last rows cut off).
            // So the last size asked for is given as soon as this resize ends
            resizeOwed = true;
            owedSize = d;
            return;
        }
        for (int round = 0; ; round++) {
            resizing = true;
            try {
                resizeNow(d);
            } finally {
                resizing = false;
            }
            if ( ! resizeOwed) {
                return;
            }
            if (round == 8) {                // a parent answering every size with another: fail, don't hang
                throw new IllegalStateException(HasName.UTIL.getName(this) + ": resized 8 times in a row by what holds it"
                        + " (last asked for " + Dimension.UTIL.shortStr(owedSize) + ") - its parent's rules don't settle");
            }
            resizeOwed = false;
            d = owedSize;
            owedSize = null;
        }
    }

    private boolean resizeOwed = false;      // a resize asked for while resizing: done when that resize ends
    private Dimension owedSize;              // the last one asked for; null: its own size

    private void resizeNow(Dimension d) {
        if (d == null) {
            sizeGiven = null;
            if (contentTakesItsOwnSize()) {
                ((CanResize) panelToHide).resize(null);
            }
            fitTitle(panelToHide.getWidth());
            super.resize(null);
            return;
        }
        sizeGiven = d;
        boolean open = isOpen();
        int height = heightFor(open, d.getHeight());
        int innerWidth = Math.max(0, d.getWidth() - 2);
        fitTitle(innerWidth);
        if (open && this.panelToHide instanceof CanResize) {
            ((CanResize) this.panelToHide).resize(new Dimension.Simple(height - (titleBanner.getHeight() + 2), innerWidth));
        } else if ( ! open && contentTakesItsOwnSize()) {
            // closed: the content at its own size, following what it holds - so opening measures its real height. Given
            // a size here (its height then) it would keep it: filled later, a fold opened at the height it had empty
            ((CanResize) this.panelToHide).resize(null);
        } else if (this.panelToHide instanceof CanResize) {
            ((CanResize) this.panelToHide).resize(new Dimension.Simple(panelToHide.getHeight(), innerWidth));   // as before
        }
        super.resize(new Dimension.Simple(height, d.getWidth()));
    }

    /**
     * Says whether the content can go back to its own size (resize(null)) and follow what it holds: a panel
     * (Composite: a VerticalPanel of lines), or a ScrollView, which shows its content whole when not given a size.
     * Closed, such content is left at its own size, so the fold opens at its real height even if it was filled later.
     * <p/>
     * Other content keeps the height it has. A ScrollableComponent is a window onto its content, sized from outside,
     * and can't take resize(null): it holds a panel, but its border needs a size. Nor can a splitter or a tab panel,
     * which read the size they are given. So holding a panel is not enough to be given null.
     * <pre>
     *     new CollapsiblePanel("Output", new ScrollView(lines))                  // its own size: opens at its height
     *     new CollapsiblePanel("Notices", new ScrollableComponent(size, lines))  // keeps the height it was given
     * </pre>
     */
    private boolean contentTakesItsOwnSize() {
        return panelToHide instanceof Composite || panelToHide instanceof ScrollView;
    }

}

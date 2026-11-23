package mizzen.components.inspect;

import mizzen.app.TUIApp;
import mizzen.components.Component;
import mizzen.components.HasName;
import mizzen.components.WindowFrame;
import mizzen.components.composite.Composite;
import mizzen.components.scroll.ScrollView;
import mizzen.core.ScreenCanvasBackend;
import mizzen.events.RequestUpdateCanvasEvent;
import mizzen.events.keyboard.KeyInputEventHandler;
import mizzen.events.keyboard.KeyStroke;
import mizzen.geom.Dimension;
import mizzen.util.TerminalDimensions;

/**
 * Opens a ComponentInspector in a window over a running app, and closes it again: with a key, or from code (a button).
 * The window can be moved and resized with the mouse, and closed with the ✕ on its title bar. It does not stop the
 * app being used; TAB goes between them.
 * <pre>
 *     new InspectorWindow(tApp).onKey(Keys.F12_KEYSTROKE);                   // the app's components
 *     new InspectorWindow(tApp, partsInspector, treeAndDetails).onKey(..);   // a program's own items, and more
 * </pre>
 * When the window opens, the inspector frames what is picked on the app's main panel, marks focus, follows it, and
 * keeps itself up to date (ComponentInspector.watch).
 * <p/>
 * An inline app (drawn below the shell prompt) is usually smaller than the terminal, too small for a window beside it.
 * Opening the window then grows the app's canvas to the terminal's size: the terminal scrolls to make room, and the
 * app keeps its size at the top left. A main panel smaller than the canvas grows to it too, since the window lives in
 * the panel. Closing the window gives the canvas and the main panel their old sizes back.
 * <p/>
 * The window can show more than the tree: pass the component that holds the inspector (the tree with a details pane
 * beside it, for example).
 */
public class InspectorWindow {

    private final TUIApp tApp;
    private final ComponentInspector<?> inspector;
    private final Component<?> content;
    private WindowFrame window;
    private String title = " Components ";
    private Dimension canvasBefore;              // an inline app grown for the window: the sizes to go back to
    private Dimension panelBefore;

    /**
     * A window showing the app's components (ComponentInspector.ofComponents of its main panel).
     * <pre>
     *     new InspectorWindow(tApp).onKey(Keys.F12_KEYSTROKE);
     * </pre>
     */
    public InspectorWindow(TUIApp tApp) {
        this(tApp, ComponentInspector.ofComponents(mainPanelOf(tApp)));
    }

    /**
     * A window showing the inspector.
     */
    public InspectorWindow(TUIApp tApp, ComponentInspector<?> inspector) {
        this(tApp, inspector, inspector);
    }

    /**
     * A window showing content, which holds the inspector (it is still the inspector that is made live on opening).
     */
    public InspectorWindow(TUIApp tApp, ComponentInspector<?> inspector, Component<?> content) {
        mainPanelOf(tApp);
        this.tApp = tApp;
        this.inspector = inspector;
        this.content = content;
    }

    /**
     * Sets the window's title (default " Components "). Takes effect the first time it opens.
     */
    public InspectorWindow setTitle(String title) {
        this.title = title;
        return this;
    }

    /**
     * Opens and closes the window with key, whatever has focus: the key is looked at before the app's components get
     * it.
     */
    public InspectorWindow onKey(KeyStroke key) {
        tApp.getEventBus().prependEventHandler(new KeyInputEventHandler(key, (te) -> toggle()));
        return this;
    }

    /**
     * Says whether the window is open.
     */
    public boolean isOpen() {
        return window != null && mainPanel().getAddedChildren().contains(window);
    }

    /**
     * Opens the window if it is closed, closes it if it is open.
     */
    public void toggle() {
        if (isOpen()) {
            close();
        } else {
            open();
        }
    }

    /**
     * Opens the window at the top right of the main panel, growing an inline app's canvas to the terminal's size
     * first. Does nothing if it is open.
     * <p/>
     * The first time, the window is made as tall as the tree, up to the panel's height, and as wide, up to half the
     * panel's width. The tree is brought up to date first: an inspector made before the app's components were added
     * would otherwise give a window sized for an empty tree. Later openings keep the size it had.
     */
    public void open() {
        if (isOpen()) {
            return;
        }
        Composite main = mainPanel();
        if (!tApp.isFullScreen()) {
            growCanvasToTheTerminal();
        }
        growPanelToTheCanvas(main);
        inspector.highlightOn(main);                       // before the window: the frame's lines go under it
        if (window == null) {
            inspector.refresh();                           // the tree as it is now: the window is sized from it
            window = scrollingWindow(title, content);
            window.setCloseAction(this::close);
            window.resize(new Dimension.Simple(Math.max(6, Math.min(window.getHeight(), insideHeight(main) - 1)),
                                               Math.max(20, Math.min(window.getWidth(), insideWidth(main) / 2))));
        }
        main.add(Math.max(0, Math.min(1, insideHeight(main) - window.getHeight())), Math.max(0, insideWidth(main) - window.getWidth()), window);
        main.keepOnTop(window);
        inspector.leaveOut(window);
        inspector.trackFocus(tApp.getApplicationFocusManager());
        inspector.watch(tApp.getEventBus(), 300);
        inspector.refresh();
        RequestUpdateCanvasEvent.invoke(tApp.getEventBus(), (Component<?>) main);
    }

    /**
     * Closes the window, removes the frame, and gives a grown inline app its old size back. Does nothing if it is
     * closed.
     */
    public void close() {
        if (!isOpen()) {
            return;
        }
        Composite main = mainPanel();
        inspector.stopWatching();
        inspector.pick(null);
        main.remove(window);
        if (panelBefore != null) {
            main.resize(panelBefore);
            panelBefore = null;
        }
        if (canvasBefore != null) {
            tApp.setCanvasSize(canvasBefore);
            redrawWhole();
            canvasBefore = null;
        }
        RequestUpdateCanvasEvent.invoke(tApp.getEventBus(), (Component<?>) main);
    }

    /**
     * Returns a window that shows content in a ScrollView as big as the window's inside: when the tree is longer or
     * wider than the window, the view scrolls it, with a scroll bar. The view, not the window, scrolls so that the
     * line picked because focus moved to it is scrolled into view even while focus is in the app (a window only
     * scrolls for requests while it has focus). Resizing the window with the mouse resizes the view with it.
     */
    static WindowFrame scrollingWindow(String title, Component<?> content) {     // package: for its test
        ScrollView view = new ScrollView(content);
        return new WindowFrame(title, view) {
            @Override
            public void resize(Dimension d) {
                if (d != null) {
                    view.resize(new Dimension.Simple(Math.max(1, d.getHeight() - 2), Math.max(1, d.getWidth() - 2)));   // inside the border
                }
                super.resize(d);
            }
        };
    }

    /**
     * An inline app smaller than the terminal: the canvas takes the terminal's size, and the next redraw is a whole one,
     * which writes the new rows (the terminal scrolls to make room). Its size before is kept for close().
     */
    private void growCanvasToTheTerminal() {
        Dimension terminal = TerminalDimensions.create();
        if (tApp.getCanvas().getHeight() >= terminal.getHeight() && tApp.getCanvas().getWidth() >= terminal.getWidth()) {
            return;
        }
        canvasBefore = new Dimension.Simple(tApp.getCanvas().getHeight(), tApp.getCanvas().getWidth());
        tApp.setCanvasSize(new Dimension.Simple(terminal.getHeight(), terminal.getWidth()));
        redrawWhole();
    }

    /**
     * A main panel smaller than the canvas (an app that sized its panel to its content): the panel takes the canvas's
     * size, so the window, which lives in the panel, has the whole screen. Its size before is kept for close().
     */
    private void growPanelToTheCanvas(Composite main) {
        int height = tApp.getCanvas().getHeight();
        int width = tApp.getCanvas().getWidth();
        if (main.getHeight() >= height && main.getWidth() >= width) {
            return;
        }
        panelBefore = new Dimension.Simple(main.getHeight(), main.getWidth());
        main.resize(new Dimension.Simple(Math.max(height, main.getHeight()), Math.max(width, main.getWidth())));
    }

    // the next refresh draws every row, not only what changed: after the canvas changed size
    private void redrawWhole() {
        if (tApp.getCanvas().getCanvasBackend() instanceof ScreenCanvasBackend) {
            ((ScreenCanvasBackend) tApp.getCanvas().getCanvasBackend()).fullUpdateOnNextRefresh();
        }
    }

    // the rows and columns inside the panel's border, where its children go
    private static int insideHeight(Composite panel) {
        return panel.hasBorder() ? panel.getHeight() - 2 : panel.getHeight();
    }

    private static int insideWidth(Composite panel) {
        return panel.hasBorder() ? panel.getWidth() - 2 : panel.getWidth();
    }

    private Composite mainPanel() {
        return mainPanelOf(tApp);
    }

    /**
     * Returns the app's main panel, which holds the window: it must be a Composite.
     */
    private static Composite mainPanelOf(TUIApp tApp) {
        if (!(tApp.getMainApplicationPanel() instanceof Composite)) {
            throw new IllegalArgumentException("InspectorWindow: the app's main panel must be a Composite (it holds the window), not "
                    + HasName.UTIL.getName(tApp.getMainApplicationPanel()));
        }
        return (Composite) tApp.getMainApplicationPanel();
    }
}

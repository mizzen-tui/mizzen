package mizzen.components.markdown;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import mizzen.components.AbstractComponent;
import mizzen.components.BoundedComponent;
import mizzen.components.Component;
import mizzen.components.ParentContainer;
import mizzen.components.input.LeafFocusBehaviour;
import mizzen.components.markdown.MarkdownDocument.Block;
import mizzen.components.markdown.MarkdownDocument.BlockKind;
import mizzen.components.markdown.MarkdownDocument.Heading;
import mizzen.components.markdown.MarkdownDocument.Run;
import mizzen.components.plot.RenderType;
import mizzen.components.plot.image.ImageViewerFactory;
import mizzen.components.plot.image.ImageViewerFactory.ImageRenderRequest;
import mizzen.components.scroll.ScrollView;
import mizzen.components.scroll.ScrollableComponent;
import mizzen.components.table.TableColumnImpl;
import mizzen.components.table.TableComponent.CellSelected;
import mizzen.components.table.TableComponent;
import mizzen.components.table.TableModel;
import mizzen.components.theme.Theme;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.Colors;
import mizzen.events.ChainedEventHandler;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventBus;
import mizzen.events.Registration;
import mizzen.events.RequestUpdateCanvasEvent;
import mizzen.events.TerminalEvent;
import mizzen.events.focus.Focusable;
import mizzen.events.keyboard.AsKeyboardHandler;
import mizzen.events.keyboard.KeyEvent;
import mizzen.events.keyboard.KeyInputEventHandler;
import mizzen.events.keyboard.KeyboardHandler;
import mizzen.events.keyboard.KeyStroke;
import mizzen.events.keyboard.Keys;
import mizzen.events.focus.ToFocusable;
import mizzen.events.mouse.ApplicationMouseEvent;
import mizzen.events.mouse.Clickable;
import mizzen.events.mouse.MOUSE_ACTION;
import mizzen.geom.Align;
import mizzen.geom.CanResize;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;
import mizzen.navigation.History;
import mizzen.navigation.HistoryButtons;
import mizzen.textsegments.IScreenLineSegmentsBuffer;
import mizzen.textsegments.ScreenLineSegment;
import mizzen.util.formatters.JavaSyntaxHilighterTextFormatter;

/**
 * Markdown on the screen: headings, lists, quotes, tables and code in colours, words wrapped to the
 * width. It is as tall as its text, so it goes in a scroll pane - inScrollPane does that, and wraps
 * again when the pane is resized.
 * <pre>
 *     ScrollableComponent readme = MarkdownView.inScrollPane(Colors.IGre, markdownText);
 *     panel.add(readme);
 * </pre>
 * Pictures show as their words, in brackets, unless the app turns pictures on: then an image on a line of its own
 * is drawn, as wide as the text, read from the view's DocumentSource (see pictures(..)).
 * <pre>
 *     view.pictures(MarkdownView.inBlocks());
 * </pre>
 * <p/>
 * Links are underlined. A click on one raises a LinkClickedEvent, and the newest onLink handler that wants the
 * target gets it. When no handler wants it, a link to markdown is followed here, as a web browser follows one:
 * <pre>
 *     [x](#quick-start)               this document, scrolled so the heading "Quick start" is at the top
 *     [x](docs/BUILDING.md#native)    that document (relative to the one showing), scrolled to its heading "Native"
 *     [x](docs/BUILDING.md)           that document, from its top
 * </pre>
 * The part after # is an id. Markdown itself gives nothing an id; this view gives them as GitHub does, so links
 * written for GitHub work here too: each heading has one made from its words, and an {@code <a id="...">} in the
 * text is one (see MarkdownDocument.idOf and MarkdownAnchor). A link to an id that isn't there does nothing; to one
 * in another document that isn't there, that document opens at its top. Any other link (a web page, X.java) does
 * nothing unless a handler takes it.
 * <pre>
 *     ScrollableComponent docs = MarkdownView.inScrollPane(MarkdownView.reading("README.md"));
 *     view.onLink((target) -&gt; target.endsWith(".java"), (te) -&gt; showSource(te.getTarget(), te.getEventBus()));
 * </pre>
 * Documents are read from a DocumentSource: files from the working folder, unless readFrom gives another (the
 * app's jar, a Map, text the app has).
 * <p/>
 * Each place a link goes to is kept in a History, as a browser keeps the pages visited: Back returns to the place
 * before, to the words the reader had at the top, and Forward undoes a Back. In a scroll pane (inScrollPane) the
 * pane's top border shows the document's name at the left, and ◀ ▶ (HistoryButtons) at the right once there is
 * somewhere to go back or forward to:
 * <pre>
 *     ┌ docs/BUILDING.md ──────────────────── ◀  ▶ ┐
 * </pre>
 * Either can be left out: showName(false) when the name is not for the reader, keepHistory(false) when going back
 * makes no sense (a heading made of markdown). Links work the same without a history; there is just no way back.
 * <p/>
 * Tables are real TableComponents, drawn off to one side - pictures of tables: they take no clicks of
 * their own, so the view asks one what is at a spot (TableComponent.cellAt).
 */
public class MarkdownView extends BoundedComponent<MarkdownView> implements ToFocusable, AsKeyboardHandler, Clickable {

    /** a link to it goes Back, as ◀ does: [back](mizzen:back) in a document. A handler that wants it can take it */
    public static final String BACK = "mizzen:back";

    /** text on one line, from col, in one colour - and where it points, if it is a link or picture */
    static final class Piece {
        final int col;
        final String text;
        final Color color;
        final String target;

        Piece(int col, String text, Color color, String target) {
            this.col = col;
            this.text = text;
            this.color = color;
            this.target = target;
        }
    }

    private MarkdownDocument document;
    final List<List<Piece>> lines = new ArrayList<List<Piece>>();
    private int laidOutTo = -1;
    private Theme laidOutIn;                                                   // the theme the lines were laid out in
    private final ChainedEventHandler linkHandlers = ChainedEventHandler.useChainOfResponsibilityStrategy("MarkdownView-links");
    private final List<TableShown> tables = new ArrayList<TableShown>();
    private final Map<String, BiFunction<Block, Integer, Component<?>>> embeds = new HashMap<String, BiFunction<Block, Integer, Component<?>>>();
    private MarkdownPictures pictures = null;                                  // pictures(..); null: images are their words
    private DocumentSource source = null;                                      // where documents are read from; null: plain text, nothing to open
    private String path = "";                                                  // the document showing, as source names it
    private boolean coming = false;                                            // the document showing is on its way: a page saying so shows
    private int asking = 0;                                                    // documents asked for: an answer to an older one is dropped
    private final History<MarkdownPlace> history = new History<MarkdownPlace>(this::here, this::showPlace);   // the places gone to
    private boolean keepsHistory = true;                                       // keepHistory(..)
    private boolean showsName = true;                                          // showName(..)
    private final List<Runnable> documentShown = new ArrayList<Runnable>();    // the listeners given to onDocumentShown

    // set by inScrollPane, so the view can work its pane; they do nothing for a view outside one
    private Runnable onNewDocument = () -> { };                                // another document shows: scroll the pane to the top
    private Runnable paneChanged = () -> { };                                  // put the title and ◀ ▶ on the pane's border again
    private IntConsumer scrollTo = null;                                       // scroll the pane so this line is at its top; null: no pane

    private MarkdownPlace owed;                                                // a place asked for before the text was laid out: shown once it is

    // Where each line on the screen came from in the document, rebuilt each time the text is wrapped to a width. A
    // place is kept as a block and a count of characters into it (MarkdownPlace), which stay the same at any width;
    // these find the line it is on now
    private final List<Integer> blockOfLine = new ArrayList<Integer>();       // each line's block; -1: a blank line between two blocks
    private final List<Integer> charactersBefore = new ArrayList<Integer>();  // each line's count of its block's characters on the lines above it
    private final List<Integer> firstLineOf = new ArrayList<Integer>();       // each block's first line

    private Supplier<Rectangle> showing = () -> this;                          // the part in view, in a scroll pane

    // it takes focus, showing nothing: only a component that does is told where a click landed. Keys go on to its
    // parents (the pane scrolls). Focus arriving shows the part already in view - the whole of it would jump to the top.
    // Alt-Left or Ctrl-Left goes back, and Alt-Right or Ctrl-Right forward, as in a browser, while the view keeps a
    // history and has somewhere to go; otherwise the key goes on to the parents, so an app can use it. Both, because
    // terminals differ: VS Code sends Ctrl's bytes for Alt-arrows, and PuTTY sends plain arrows for Ctrl-arrows. The
    // view has no text cursor, so Ctrl-arrows have no other use here. A pane with no border has no ◀ ▶, so these keys
    // are its way back (with an app's own keys, or a [back](mizzen:back) link).
    private final KeyInputEventHandler historyKeys = new KeyInputEventHandler(
            new KeyStroke[] { Keys.ALT_LEFT_KEYSTROKE, Keys.CTRL_LEFT_KEYSTROKE, Keys.ALT_RIGHT_KEYSTROKE, Keys.CTRL_RIGHT_KEYSTROKE },
            (te) -> keepsHistory && (goesBack((KeyEvent) te) ? history.canGoBack() : history.canGoForward()),
            (te) -> {
                if (goesBack((KeyEvent) te)) {
                    history.back();
                } else {
                    history.forward();
                }
            });

    /** Says whether key is one of the keys for Back (Alt-Left, Ctrl-Left), not one for Forward. */
    private static boolean goesBack(KeyEvent key) {
        return key.isKeyStroke(Keys.ALT_LEFT_KEYSTROKE) || key.isKeyStroke(Keys.CTRL_LEFT_KEYSTROKE);
    }

    private final LeafFocusBehaviour focus = LeafFocusBehaviour.of(this).look(LeafFocusBehaviour.Look.NONE)
            .showOnFocus(() -> showing.get())
            .handleKeys(AsKeyboardHandler.UTIL.toKeyboardHandler(historyKeys))
            .handleEvents(linkHandlers.asConditionalEventHandler());

    private final StyledTextCellRenderer cells = new StyledTextCellRenderer(() -> null, this::getTheme);

    /** a table in the document, and the line it starts on */
    private static final class TableShown {
        final TableComponent<Object> table;
        final TableModel<Object> model;
        final int top;
        final List<Align> aligns;                        // each column's, as the document set them

        TableShown(TableComponent<Object> table, TableModel<Object> model, int top, List<Align> aligns) {
            this.aligns = aligns;
            this.table = table;
            this.model = model;
            this.top = top;
        }
    }

    /**
     * Shows markdown text the app has: a report, a heading, generated links. It has no documents to open, so only
     * links within it ("#id") are followed; setMarkdown gives it new text.
     * <pre>
     *     MarkdownView report = new MarkdownView("# Status\n\nAll **good**");
     * </pre>
     */
    public MarkdownView(String markdown) {
        super((Color) null, Dimension.ZERO);              // its theme's colours: text, headings, links...
        this.document = MarkdownParser.parse(markdown);
        opensDocuments();
    }

    /**
     * Shows the document at path, read with source, which returns a document's text from its path, or null if
     * there is none. Links to other documents are read with it too. reading(path) with readFrom(..) does the same.
     * <pre>
     *     new MarkdownView("README.md", (path) -&gt; read(folder.resolve(path)));
     * </pre>
     */
    public MarkdownView(String path, Function<String, String> source) {
        this(path, DocumentSource.texts(source));
    }

    /**
     * Shows the document at path, read from source. The document is read when it is first needed (laid out, or asked
     * for), so readFrom(..) called straight after reading(path) reads it once, from the source it gives.
     */
    private MarkdownView(String path, DocumentSource source) {
        super((Color) null, Dimension.ZERO);
        this.source = source;
        this.path = path;
        opensDocuments();
    }

    /**
     * The document at path, read from files in the working folder; readFrom gives another source. Links to other
     * documents open from the same source.
     * <pre>
     *     MarkdownView.reading("README.md")
     *     MarkdownView.reading("index.md").readFrom(DocumentSource.resources(MyApp.class, "help"))
     * </pre>
     */
    public static MarkdownView reading(String path) {
        return new MarkdownView(path, DocumentSource.files());
    }

    /**
     * Reads documents from newSource from now on: the one showing is read again from it, and links open from it.
     * A source that answers later (DocumentSource.fetch) shows a page saying the document is on its way, then the
     * document when it comes; its pictures are their words until they come.
     * <pre>
     *     MarkdownView.reading("index.md").readFrom(DocumentSource.resources(MyApp.class, "help"));
     * </pre>
     */
    public MarkdownView readFrom(DocumentSource newSource) {
        source = Objects.requireNonNull(newSource);
        asking++;                                                              // a document still coming from the old source is dropped
        if (pictures != null) {                                                // those read were the old source's
            pictures = pictures.again();
        }
        document = null;
        relayOut();
        return this;
    }

    /**
     * Returns the document showing, as it was read: its blocks of text, its headings and its ids. Changes as links
     * open other documents (onDocumentShown says when).
     */
    public MarkdownDocument document() {
        if (document == null) {
            document = fetched(path, this::relayOut);
        }
        return document;
    }

    /**
     * Returns the name of the document showing, as its source names it: "README.md", then "docs/BUILDING.md" after a
     * link to it, then "README.md" again after Back. A view made from Markdown text (new MarkdownView(markdown)) has
     * no name: "". With onDocumentShown, it tells an app which document a link or Back has shown:
     * <pre>
     *     view.onDocumentShown(() -&gt; files.select(view.path()));
     * </pre>
     */
    public String path() {
        return path;
    }

    /**
     * Returns the headings of the document showing, top to bottom, each with its level, words and id: what a table
     * of contents is made from. The same as document().headings().
     * <pre>
     *     for (Heading h : view.headings()) { toc.append("- [" + h.text + "](#" + h.id + ")\n"); }
     * </pre>
     */
    public List<Heading> headings() {
        return document().headings();
    }

    /** the document at path, from source, in a scroll pane in its theme's colours - see inScrollPane(color, path, source) */
    public static ScrollableComponent inScrollPane(String path, Function<String, String> source) {
        return inScrollPane(null, path, source);
    }

    /** markdown, wrapped to the width inside a scroll pane, and again each time the pane is resized */
    public static ScrollableComponent inScrollPane(Color color, String markdown) {
        MarkdownView view = new MarkdownView(markdown);
        return inScrollPane(color, view);
    }

    /** the document at path, from source, in a scroll pane titled with its path - back to the top when a link opens another */
    public static ScrollableComponent inScrollPane(Color color, String path, Function<String, String> source) {
        return inScrollPane(color, new MarkdownView(path, source));
    }

    /** Puts view in a scroll pane in its theme's colours; see inScrollPane(color, view) for what the pane does. */
    public static ScrollableComponent inScrollPane(MarkdownView view) {
        return inScrollPane(null, view);
    }

    /**
     * Puts view in a scroll pane, and makes the pane work for it (scrolledBy): the text is wrapped to the pane's
     * width, again on each resize; links scroll the pane to the place they go to; a new document starts at the top;
     * the pane's top border shows the document's name at the left (showName) and ◀ ▶ at the right once there is
     * somewhere to go back or forward to (keepHistory). color: null for the theme's.
     * <pre>
     *     ScrollableComponent docs = MarkdownView.inScrollPane(null, MarkdownView.reading("README.md"));
     *     screen.add(docs);
     * </pre>
     */
    public static ScrollableComponent inScrollPane(Color color, MarkdownView view) {
        ScrollableComponent pane = new ScrollableComponent(color, view);
        view.scrolledBy(pane);
        return pane;
    }

    /**
     * Makes pane work for this view, as inScrollPane does for the pane it makes: for an app that has a pane of its
     * own (one it keeps while what it shows changes, one with a search). The text is wrapped to the pane's width,
     * again on each resize; links scroll the pane to the place they go to (#install, other.md#part); a new document
     * starts at the top; Back and Forward come back to the reader's place; the pane's top border shows the
     * document's name (showName) and ◀ ▶ once there is somewhere to go (keepHistory).
     * <p/>
     * The pane may show something else meanwhile (setComponentBeingViewed): while it does, this view leaves it
     * alone, and works again once the pane shows it. Call it once for each view.
     * <pre>
     *     pane.setComponentBeingViewed(view);
     *     view.scrolledBy(pane);
     * </pre>
     */
    public MarkdownView scrolledBy(ScrollableComponent pane) {
        BooleanSupplier mine = () -> pane.getComponentBeingViewed() == this;
        pane.appendOnResizeRule((size) -> {
            if (mine.getAsBoolean()) {
                fitTo(pane.getViewPortAsRectangle().getWidth());
            }
        });
        // the part in view, read each time it is used: focus arriving with a click on a link asks the pane to show it,
        // and that request is handled after the link has scrolled the pane - a copy made on the click would scroll
        // it back to where it was
        Rectangle inView = new Rectangle.AbstractDelegate() {
            @Override
            public Rectangle getRectangle() {
                return new Rectangle.Simple(pane.getOffsetIntoSource(), new Dimension.Simple(pane.getViewPortAsRectangle()));
            }
        };
        showing = () -> mine.getAsBoolean() ? inView : this;
        scrollTo = (row) -> {                                       // as near the top as the document's end allows
            if (mine.getAsBoolean()) {
                int last = Math.max(0, getHeight() - pane.getViewPortAsRectangle().getHeight());
                pane.setViewOffset(Math.max(0, Math.min(row, last)), 0);
            }
        };
        onNewDocument = () -> {
            if (mine.getAsBoolean()) {
                pane.setViewOffset(0, 0);
            }
        };
        HistoryButtons arrows = new HistoryButtons(history);
        paneChanged = () -> {
            if (!mine.getAsBoolean()) {
                return;
            }
            if (source != null && showsName) {
                pane.setTitle(" " + path + " ");
            }
            pane.setTitleRight(keepsHistory && arrows.isNeeded() ? arrows : null);
        };
        history.onChange(() -> paneChanged.run());
        paneChanged.run();
        return this;
    }

    /**
     * Makes a light scroll pane work for this view: links scroll it to the place they go to (#install,
     * other.md#part), a new document starts at the top, and Back and Forward come back to the reader's place. The
     * view may be anywhere in the pane's content (in a panel with other parts): it scrolls to its own rows.
     * <p/>
     * A ScrollView has no border, so there is no name and no ◀ ▶: Back and Forward are the app's (history()) or a
     * [back](mizzen:back) link. Nor does it say when it is resized: the app wraps the text to the width it gives
     * (fitTo), a column less while the bar takes the last one.
     * <pre>
     *     ScrollView light = new ScrollView(holder);        // holder: a panel with the view in it
     *     view.scrolledBy(light);
     * </pre>
     */
    public MarkdownView scrolledBy(ScrollView pane) {
        IntSupplier above = () -> rowsAbove(pane.getContent());         // -1: not in the pane's content (now)
        showing = () -> {
            int rows = above.getAsInt();
            return rows < 0 ? this
                 : new Rectangle.Simple(new Position.Simple(Math.max(0, pane.getTopRow() - rows), 0),
                                        new Dimension.Simple(pane.getHeight(), getWidth()));
        };
        scrollTo = (row) -> {                                           // the pane keeps it in range
            int rows = above.getAsInt();
            if (rows >= 0) {
                pane.scrollTo(rows + row);
            }
        };
        onNewDocument = () -> scrollTo.accept(0);
        paneChanged = () -> { };
        return this;
    }

    /**
     * Returns how many rows of content lie above this view's first row, this view being in content (directly, or in
     * a panel there); -1 when it isn't in content.
     */
    private int rowsAbove(Component<?> content) {
        int rows = 0;
        Component<?> child = this;
        while (true) {
            ParentContainer parent = child.getParentContainer();
            if (!(parent instanceof Component<?>)) {
                return -1;                                      // the top, and content not met on the way
            }
            Position at = parent.getPositionRelativeToParent(child);   // a child's place is its parent's to say
            rows += at == null ? 0 : at.getRow();
            if (parent == content) {
                return rows;
            }
            child = (Component<?>) parent;
        }
    }

    /**
     * Says whether the pane's title shows the document's name. true (the default): the name, changed as links open
     * other documents. false: the view leaves the title alone, so the app can give its own or none, because a
     * document's name isn't always for the reader to see.
     * <pre>
     *     MarkdownView help = MarkdownView.reading("help/index.md").showName(false);
     *     MarkdownView.inScrollPane(help).setTitle(" Help ");
     * </pre>
     */
    public MarkdownView showName(boolean show) {
        showsName = show;
        paneChanged.run();
        return this;
    }

    /**
     * Says whether the view keeps the places links go to, for Back and Forward. true (the default): kept, with ◀ ▶
     * on the pane's border once there is somewhere to go, and Alt-Left and Alt-Right (or Ctrl-Left and Ctrl-Right)
     * going back and forward while the view has focus. false: the places kept so far are forgotten, and no arrows
     * show. Links still open documents and go to headings either way; without a history there is no way back.
     * <pre>
     *     MarkdownView heading = new MarkdownView(headingMarkdown).keepHistory(false);
     * </pre>
     */
    public MarkdownView keepHistory(boolean keep) {
        keepsHistory = keep;
        if (!keep) {
            history.clear();
        }
        paneChanged.run();
        return this;
    }

    /**
     * Returns the places this view has gone to, as ◀ ▶ use them. An app can bind keys of its own to back() and
     * forward(). Empty while keepHistory is false.
     * <pre>
     *     keys.on('B', () -&gt; view.history().back());
     * </pre>
     */
    public History<MarkdownPlace> history() {
        return history;
    }

    /**
     * Runs listener each time the view shows another document: after a link to one, Back or Forward to one,
     * open(..), or setMarkdown(..). Then what is made from the document (a table of contents from its headings) can be
     * made again. A jump within the same document is not another document. The Registration returned takes the
     * listener out.
     * <pre>
     *     view.onDocumentShown(() -&gt; contents.setMarkdown(toc(view.headings())));
     * </pre>
     */
    public Registration onDocumentShown(Runnable listener) {
        documentShown.add(listener);
        return () -> documentShown.remove(listener);
    }

    /**
     * Opens the document at newPath, and goes to the id in it when newPath ends in #id, as a link would: the place
     * left is kept for Back. Unlike a link, newPath is as the source names it, not relative to the document showing.
     * Opening the document already showing, with no id, changes nothing.
     * <pre>
     *     view.open("docs/BUILDING.md#native");
     * </pre>
     */
    public MarkdownView open(String newPath) {
        MarkdownAnchor anchor = MarkdownAnchor.of(newPath);
        go(anchor.document.isEmpty() ? path : anchor.document, anchor.id);
        return this;
    }

    /**
     * Goes where a link to target goes: "#id" is a place in the document showing, and "other.md#id" one in another
     * document, relative to the one showing. The pane scrolls so the place is on its top row, or as near as the
     * document's end allows, at whatever width the text is wrapped to. The place left is kept for Back (keepHistory).
     * <p/>
     * Returns false when the document has no such id: in the document showing nothing moves; another document opens
     * at its top. A table of contents beside the document uses it:
     * <pre>
     *     contents.onLink((target) -&gt; target.startsWith("#"), (click) -&gt; document.goTo(click.getTarget()));
     * </pre>
     */
    public boolean goTo(String target) {
        MarkdownAnchor anchor = MarkdownAnchor.of(target);
        return go(anchor.document.isEmpty() ? path : relativeToShowing(anchor.document), anchor.id);
    }

    /**
     * Goes to id in the document at documentPath (as the source names it), keeping the place left for Back unless
     * keepHistory is false; id "": the document's top. Returns false when there is no such id (see goTo).
     */
    private boolean go(String documentPath, String id) {
        boolean here = documentPath.equals(path);
        if (!here && source == null) {
            return false;                                       // no documents to open: only this one
        }
        if (here && !id.isEmpty() && document().blockOf(id) < 0) {
            return false;                                       // nowhere to go: nothing moves, as in a browser
        }
        if (here && id.isEmpty()) {
            return true;                                        // already showing it: nothing moves
        }
        MarkdownPlace place = MarkdownPlace.at(new MarkdownAnchor(documentPath, id));
        if (keepsHistory) {
            history.go(place);
        } else {
            showPlace(place);
        }
        return id.isEmpty() || coming || document().blockOf(id) >= 0;      // on its way: shown at id when it comes
    }

    /**
     * Returns a way to draw pictures for pictures(..): in blocks, two dots across and two down in each cell, in their
     * own colours. A new one each time, so an app can change it (a colour map) without changing anyone else's.
     * <pre>
     *     view.pictures(MarkdownView.inBlocks());
     * </pre>
     */
    public static ImageRenderRequest inBlocks() {
        ImageRenderRequest request = new ImageRenderRequest();
        request.setImageRenderType(RenderType.BLOCK);
        request.setColorMap(ImageViewerFactory.rgbColorMapDIRECT);
        request.setToPlotOrNot(ImageViewerFactory.PLOT_ALWAYS);
        return request;
    }

    /**
     * Turns pictures on, drawn as how says and at most PICTURE_ROWS high, or off with null; see
     * pictures(how, maxRows).
     */
    public MarkdownView pictures(ImageRenderRequest how) {
        return pictures(how, PICTURE_ROWS);
    }

    /** how high a picture is at most, in rows, unless pictures(how, maxRows) says otherwise */
    public static final int PICTURE_ROWS = 20;

    /**
     * Turns pictures on, or off with null. On, an image on a line of its own is drawn where its words were, as wide
     * as the text and as high as its proportions make it, but no higher than maxRows (narrower then):
     * <pre>
     *     ![Architecture](docs/images/architecture.png)
     *     [![Quick start](docs/img/quickstart.png)](QuickStart.java)
     * </pre>
     * An image in the middle of a sentence stays its words. The picture is read from the view's DocumentSource,
     * relative to the document showing (as a link to another document is), once: a resize draws it again from what
     * was read. A picture from a source that answers later is its words until it comes, then the document is laid
     * out again with it, the reader's place kept. A click on it does what a click on its words does: a link around
     * it opens the link's target; with no link, its own name goes to the onLink handlers (an app can show it full
     * size).
     * <p/>
     * Anything that isn't a picture ImageIO can read stays its words: no such file, an SVG, an image at an http
     * address. An animated GIF shows its first frame. Off, images are their words, as with no pictures at all, and
     * no picture is read. Either way the document is laid out again, the reader's place kept.
     * <p/>
     * how is the way pictures are drawn (blocks, braille, ASCII, the colour map; see ImageRenderRequest), copied:
     * changing it afterwards changes nothing here.
     * <pre>
     *     view.pictures(MarkdownView.inBlocks(), 30);
     *     view.pictures(null);                          // off again
     * </pre>
     */
    public MarkdownView pictures(ImageRenderRequest how, int maxRows) {
        pictures = how == null ? null : new MarkdownPictures(how, Math.max(1, maxRows));
        if (laidOutTo > 0) {
            relayOut();
        }
        return this;
    }

    /**
     * A fenced block in language is drawn by a component the app makes from it - a chart from the numbers in the block.
     * component gets the block (its codeLines) and the width the document has, and returns a component no wider (a
     * height of its own, or none: one row). Like a table, it is a picture of the component: it takes no clicks. Made
     * again when the document is laid out again (a new width, a theme - it is given the view's). A language not
     * registered stays text, so the same Markdown elsewhere (an email) reads as its data.
     * <pre>
     *     view.embed("chart", (block, width) -&gt; chartFrom(block.codeLines, width));
     * </pre>
     */
    public MarkdownView embed(String language, BiFunction<Block, Integer, Component<?>> component) {
        embeds.put(language.toLowerCase(), component);
        if (laidOutTo > 0) {
            int width = laidOutTo;
            laidOutTo = -1;
            fitTo(width);
        }
        return this;
    }

    /**
     * New text in the same view - a report refreshed. The scroll pane holding it stays where it was when it can (a
     * shorter document: as far down as there is); open(..) and a new view start at the top.
     * <pre>
     *     report.setMarkdown(statusMarkdown());
     * </pre>
     */
    public MarkdownView setMarkdown(String markdown) {
        asking++;                                                              // a document still coming is dropped: this text replaces it
        coming = false;
        document = MarkdownParser.parse(markdown);
        relayOut();
        for (Runnable listener : new ArrayList<Runnable>(documentShown)) {
            listener.run();
        }
        return this;
    }

    /**
     * handler hears each link clicked whose target (as the document wrote it) wanted accepts - the
     * newest wanting it, and it alone. The Registration takes it out again.
     */
    public Registration onLink(Predicate<String> wanted, Consumer<LinkClickedEvent> handler) {
        ConditionalEventHandler claiming = new ConditionalEventHandler.Impl(
                (te) -> isMyLink(te) && wanted.test(((LinkClickedEvent) te).getTarget()),
                (te) -> handler.accept((LinkClickedEvent) te));
        linkHandlers.prependEventHandler(claiming);
        return () -> linkHandlers.removeEventHandler(claiming);
    }

    /** Is te a click on a link in this view? Each view's handlers hear only its own links. */
    private boolean isMyLink(TerminalEvent<?> te) {
        return te instanceof LinkClickedEvent && te.getSource() == this;
    }

    /**
     * Adds the view's own link handlers, last on the chain, so an app's onLink handlers go first: a link to BACK goes
     * back, and a link to markdown (MarkdownAnchor.isAnchor: "#id", "other.md", "other.md#id") goes where it points.
     */
    private void opensDocuments() {
        linkHandlers.appendEventHandler(new ConditionalEventHandler.Impl(
                (te) -> isMyLink(te) && BACK.equals(((LinkClickedEvent) te).getTarget()) && history.canGoBack(),
                (te) -> {
                    history.back();
                    RequestUpdateCanvasEvent.invoke(te.getEventBus(), this);
                }));
        linkHandlers.appendEventHandler(new ConditionalEventHandler.Impl(
                (te) -> isMyLink(te) && MarkdownAnchor.isAnchor(((LinkClickedEvent) te).getTarget()),
                (te) -> {
                    goTo(((LinkClickedEvent) te).getTarget());
                    RequestUpdateCanvasEvent.invoke(te.getEventBus(), this);
                }));
    }

    /** the link at row, col of this view: its target; null: no link there */
    public String linkAt(int row, int col) {
        if (row < 0 || row >= lines.size()) {
            return null;
        }
        for (TableShown shown : tables) {
            if (row >= shown.top && row < shown.top + shown.table.getHeight()) {
                CellSelected cell = shown.table.cellAt(new Position.Simple(row - shown.top, col));
                if (cell == null || cell.isHeader()) {
                    return null;
                }
                int c = cell.getTableCol();
                return cells.linkAt(shown.model.getValueAt(cell.getTableRow(), c), cell.getCellSize(), cell.getOffsetInCell(),
                                    c < shown.aligns.size() ? shown.aligns.get(c) : Align.LEFT);
            }
        }
        return targetIn(lines.get(row), col);
    }

    /** the target of the piece of line at col; null: none */
    static String targetIn(List<Piece> line, int col) {
        for (Piece piece : line) {
            if (piece.target != null && col >= piece.col && col < piece.col + piece.text.length()) {
                return piece.target;
            }
        }
        return null;
    }

    @Override
    public Focusable asFocusable() {
        return focus.asFocusable();
    }

    /**
     * Returns the view's keys while it has focus: Alt-Left or Ctrl-Left for Back, Alt-Right or Ctrl-Right for Forward,
     * taken only when there is somewhere to go. Every other key goes on to the view's parents (the scroll pane scrolls with it).
     */
    @Override
    public KeyboardHandler asKeyboardHandler() {
        return focus.asKeyboardHandler();
    }

    @Override
    public void onClick(ApplicationMouseEvent click) {
        if (!MOUSE_ACTION.DOWN_LEFT.equals(click.getMouseAction()) || click.getMousePosition() == null) {
            return;
        }
        String target = linkAt(click.getMousePosition().getRow(), click.getMousePosition().getCol());
        EventBus bus = click.getEventBus();
        if (target != null) {
            focus.requestFocus(bus);                                           // the handlers hear it through focus
            bus.raiseEvent(new LinkClickedEvent(this, target));
        }
    }

    @Override
    public void onClick(EventBus eventBus) {
        // only clicks with a position mean anything here: onClick(ApplicationMouseEvent)
    }

    /**
     * Shows place: its document (read, laid out, and announced to onDocumentShown listeners when it isn't the one
     * showing), then the spot in it on the pane's top row. The History calls it for Back and Forward; go(..) calls
     * it directly when there is no history.
     */
    private void showPlace(MarkdownPlace place) {
        if (!place.anchor.document.equals(path)) {
            path = place.anchor.document;
            document = fetched(path, () -> {                   // a document that comes later: shown then
                relayOut();
                shown(place);
            });
            relayOut();
            onNewDocument.run();
            paneChanged.run();
            if (coming) {
                return;                                         // the listeners and the scroll wait for the document
            }
            shown(place);
            return;
        }
        scrollTo(place);
    }

    /** Tells the onDocumentShown listeners that the document showing has come, then scrolls to place in it. */
    private void shown(MarkdownPlace place) {
        for (Runnable listener : new ArrayList<Runnable>(documentShown)) {
            listener.run();
        }
        scrollTo(place);
    }

    /**
     * Returns the place on the pane's top row, as the History keeps it to come back to: the nearest heading above it,
     * the blocks after that heading, and the characters into its block (MarkdownPlace says why not rows). A top row
     * that is a blank line between blocks is counted from the block below it, with the blank line remembered.
     * <pre>
     *     top row "the second line of the paragraph under ## Install"   →   README.md#install +1 blocks, 72 characters
     * </pre>
     */
    private MarkdownPlace here() {
        int top = Math.max(0, showing.get().getRow());
        int line = top;
        while (line < blockOfLine.size() && blockOfLine.get(line) < 0) {
            line++;                                             // a blank line between blocks: counted from the block after it
        }
        if (line >= blockOfLine.size() || document == null) {
            return MarkdownPlace.at(new MarkdownAnchor(path, ""));
        }
        int block = blockOfLine.get(line);
        MarkdownDocument.Heading above = document.headingAtOrAbove(block);
        int from = above == null ? 0 : above.block;
        return new MarkdownPlace(new MarkdownAnchor(path, above == null ? "" : above.id), block - from, charactersBefore.get(line),
                                 line - top);
    }

    /**
     * Scrolls the pane so place is on its top row. Before the text is laid out (no width yet, or not in a pane yet)
     * there are no rows to scroll to, so the place is kept (owed) and shown once fitTo lays the text out.
     */
    private void scrollTo(MarkdownPlace place) {
        if (laidOutTo < 1 || scrollTo == null) {
            owed = place;
            return;
        }
        owed = null;
        int line = lineOf(place);
        if (line >= 0) {
            scrollTo.accept(line);
        }
    }

    /**
     * Returns the line place is on at the width the text is laid out to now: the block's first line, then down while
     * the next line of the same block starts at or before the place's characters. -1: the document has no such id.
     */
    private int lineOf(MarkdownPlace place) {
        MarkdownDocument shown = document();
        int from = place.anchor.id.isEmpty() ? 0 : shown.blockOf(place.anchor.id);
        if (from < 0) {
            return -1;
        }
        int block = Math.min(from + place.blocksPast, firstLineOf.size() - 1);
        if (block < 0) {
            return 0;
        }
        int line = firstLineOf.get(block);
        while (line + 1 < blockOfLine.size() && blockOfLine.get(line + 1) == block && charactersBefore.get(line + 1) <= place.characters) {
            line++;
        }
        return place.characters == 0 ? Math.max(0, line - place.blankLinesAbove) : line;
    }

    /** Lays the document out again at the width it had: after a new document or a new source. */
    private void relayOut() {
        int width = laidOutTo;
        laidOutTo = -1;
        fitTo(width);
    }

    /**
     * Returns the document at documentPath, fetched from the source; one that isn't there is a page saying so.
     * <p/>
     * A source that answers at once (files, resources, text: DocumentSource.fetch's default) gives the document now,
     * as it always has. One that answers later gives a page saying the document is on its way (coming is then true);
     * when the document comes, it becomes the one showing and late runs (lay out, scroll). An answer for a document
     * asked for before another one (the reader went on, a new source, new text) is dropped.
     * <pre>
     *     document = fetched("docs/BUILDING.md", this::relayOut);
     * </pre>
     */
    private MarkdownDocument fetched(String documentPath, Runnable late) {
        int ask = ++asking;
        MarkdownDocument[] atOnce = {null};
        boolean[] returned = {false};
        source.fetch(documentPath, (bytes) -> {
            String text = bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
            MarkdownDocument came = MarkdownParser.parse(text != null ? text : "# Not found\n\nThere is no " + documentPath);
            if (!returned[0]) {
                atOnce[0] = came;
            } else if (ask == asking) {
                document = came;
                coming = false;
                late.run();
            }
        });
        returned[0] = true;
        coming = atOnce[0] == null;
        return coming ? MarkdownParser.parse("*Loading " + documentPath + " ...*") : atOnce[0];
    }

    // "B.md" from docs/A.md is docs/B.md, "../README.md" is README.md
    private String relativeToShowing(String file) {
        int slash = path.lastIndexOf('/');
        Deque<String> parts = new ArrayDeque<String>();
        for (String part : ((slash < 0 ? "" : path.substring(0, slash + 1)) + file).split("/")) {
            if (part.equals("..")) {
                parts.pollLast();
            } else if (!part.equals(".") && !part.isEmpty()) {
                parts.addLast(part);
            }
        }
        return String.join("/", parts);
    }

    /**
     * Lays the text out to width: this component becomes that wide, and as tall as the text then is. In a pane, the
     * words on its top row stay on its top row, though wrapping again moves them to another line; a place asked for
     * before there was a width (owed) is shown now.
     * <pre>
     *     view.fitTo(pane.getViewPortAsRectangle().getWidth());   // what inScrollPane does on each resize
     * </pre>
     */
    public void fitTo(int width) {
        if (width == laidOutTo || width < 1) {
            return;
        }
        MarkdownPlace reading = laidOutTo > 0 && scrollTo != null && owed == null ? here() : null;
        laidOutTo = width;
        layOutLines(width);
        resize(new Dimension.Simple(Math.max(1, lines.size()), width));
        markAsDirty();
        if (owed != null) {
            scrollTo(owed);
        } else if (reading != null) {
            scrollTo(reading);
        }
    }

    /**
     * Makes the lines of the document wrapped to width, in the colours of the theme that applies now, and notes
     * where each line came from (its block, and the block's characters above it) so places can be found at any
     * width. Colours change nothing of the wrapping, so a new theme lays the lines out again at the same size (draw).
     */
    private void layOutLines(int width) {
        laidOutIn = getTheme();
        lines.clear();
        tables.clear();
        blockOfLine.clear();
        charactersBefore.clear();
        firstLineOf.clear();
        Block previous = null;
        List<Block> blocks = document().blocks;
        for (int b = 0; b < blocks.size(); b++) {
            Block block = blocks.get(b);
            boolean listGoesOn = previous != null && previous.kind == BlockKind.LIST_ITEM && block.kind == BlockKind.LIST_ITEM;
            if (previous != null && !listGoesOn) {
                lines.add(new ArrayList<Piece>());                             // a blank line between blocks
                blockOfLine.add(-1);
                charactersBefore.add(0);
            }
            firstLineOf.add(lines.size());
            int characters = 0;
            layOut(block, width);
            for (int line = blockOfLine.size(); line < lines.size(); line++) {
                blockOfLine.add(b);
                charactersBefore.add(characters);
                for (Piece piece : lines.get(line)) {
                    characters += piece.text.length();
                }
            }
            previous = block;
        }
    }

    private void layOut(Block block, int width) {
        switch (block.kind) {
            case HEADING:
                layOutHeading(block, width);
                break;
            case PARAGRAPH:
                if (!layOutPicture(block, width)) {
                    lines.addAll(wrapped(block.runs, width, 0, 0, null, getTheme()));
                }
                break;
            case LIST_ITEM:
                layOutListItem(block, width);
                break;
            case QUOTE:
                layOutQuote(block, width);
                break;
            case CODE:
                if (embeds.containsKey(block.language.toLowerCase())) {
                    layOutEmbedded(block, width);
                } else {
                    layOutCode(block);
                }
                break;
            case TABLE:
                layOutTable(block, width);
                break;
            case RULE:
                lines.add(line(new Piece(0, repeat('─', width), getTheme().dimColor(), null)));
                break;
            default:
                throw new IllegalStateException("no layout for " + block.kind);
        }
    }

    private void layOutHeading(Block block, int width) {
        Theme theme = getTheme();
        Color color = block.level == 1 ? theme.headingColor() : block.level == 2 ? theme.subheadingColor() : theme.minorHeadingColor();
        List<List<Piece>> title = wrapped(block.runs, width, 0, 0, color, theme);
        lines.addAll(title);
        if (block.level <= 2) {
            int wide = 0;
            for (List<Piece> line : title) {
                Piece last = line.get(line.size() - 1);
                wide = Math.max(wide, last.col + last.text.length());
            }
            lines.add(line(new Piece(0, repeat(block.level == 1 ? '═' : '─', wide), color, null)));
        }
    }

    // a quote: a bar down its left side. A GitHub alert (> [!TIP]): its kind on the first line, bar and kind in the
    // kind's colour - note link, tip success, important heading, warning, caution error
    private void layOutQuote(Block block, int width) {
        Theme theme = getTheme();
        Color bar = block.alert.isEmpty() ? theme.dimColor() : alertColor(block.alert, theme);
        if (!block.alert.isEmpty()) {
            String kind = block.alert.charAt(0) + block.alert.substring(1).toLowerCase();
            List<Piece> heading = line(new Piece(0, "│", bar, null));
            heading.add(new Piece(2, kind, bar, null));
            lines.add(heading);
        }
        for (List<Piece> line : wrapped(block.runs, width, 2, 2, block.alert.isEmpty() ? theme.dimColor() : null, theme)) {
            line.add(0, new Piece(0, "│", bar, null));
            lines.add(line);
        }
    }

    private static Color alertColor(String kind, Theme theme) {
        switch (kind) {
            case "NOTE":      return theme.linkColor();
            case "TIP":       return theme.successColor();
            case "IMPORTANT": return theme.headingColor();
            case "WARNING":   return theme.warningColor();
            default:          return theme.errorColor();           // CAUTION
        }
    }

    private void layOutListItem(Block block, int width) {
        int indent = block.level * 2;
        List<List<Piece>> item = wrapped(block.runs, width, indent + block.marker.length(), indent + block.marker.length(), null, getTheme());
        if (!item.isEmpty()) {
            item.get(0).add(0, new Piece(indent, block.marker, getTheme().subheadingColor(), null));
        }
        lines.addAll(item);
    }

    // not wrapped: code keeps its lines, and the view cuts them at its edge. Java in its colours.
    private void layOutCode(Block block) {
        JavaSyntaxHilighterTextFormatter java = "java".equalsIgnoreCase(block.language) ? new JavaSyntaxHilighterTextFormatter() : null;
        for (String code : block.codeLines) {
            lines.add(line(new Piece(2, java != null ? java.getFormattedText(code) : code,
                                     java != null ? getTheme().textColor() : getTheme().codeColor(), null)));
        }
    }

    // an app's component for the block (embed), drawn off to one side; its segments become this view's lines
    private void layOutEmbedded(Block block, int width) {
        Component<?> component = embeds.get(block.language.toLowerCase()).apply(block, width);
        inViewsTheme(component);
        int wide = Math.min(width, component.getWidth() > 0 ? component.getWidth() : width);
        int high = Math.max(1, component.getHeight());
        if ((component.getWidth() != wide || component.getHeight() != high) && component instanceof CanResize) {
            ((CanResize) component).resize(new Dimension.Simple(high, wide));
        }
        int top = lines.size();
        for (int row = 0; row < high; row++) {
            lines.add(new ArrayList<Piece>());
        }
        for (ScreenLineSegment segment : component.getSegmentsBuffer().getSegments()) {
            int row = segment.getRow() - component.getRow();
            if (row >= 0 && row < high) {
                lines.get(top + row).add(new Piece(segment.getCol() - component.getCol(), segment.getText(), segment.getColors(), null));
            }
        }
    }

    /**
     * Gives a component drawn off the tree (embedded, a picture) the view's theme, unless it has one of its own: off
     * the tree, it has no parent to take one from.
     */
    private void inViewsTheme(Component<?> component) {
        if (component instanceof Theme.HasOwnTheme && ((Theme.HasOwnTheme) component).getOwnTheme() == null) {
            if (component instanceof BoundedComponent) {
                ((BoundedComponent<?>) component).setTheme(getTheme());
            } else if (component instanceof AbstractComponent) {
                ((AbstractComponent<?>) component).setTheme(getTheme());
            }
        }
    }

    /**
     * Lays block out as a picture when pictures are on and it is an image on its own line, alone or as a link's whole
     * text, and the picture can be read; returns false otherwise, and the block is laid out as its words. The picture
     * is drawn off to one side and its segments become this view's lines, each carrying the link its words had, so a
     * click on it does what a click on them did.
     */
    private boolean layOutPicture(Block block, int width) {
        if (pictures == null || source == null) {
            return false;
        }
        Run only = null;
        for (Run run : block.runs) {
            if (!run.text.trim().isEmpty() || run.style != MarkdownDocument.RunStyle.PLAIN) {
                if (only != null) {
                    return false;                                              // more than the image
                }
                only = run;
            }
        }
        String name = only == null ? null
                    : only.style == MarkdownDocument.RunStyle.IMAGE ? only.target
                    : only.style == MarkdownDocument.RunStyle.LINK ? only.image : null;
        if (name == null || name.isEmpty() || name.contains("://") || name.startsWith("data:")) {
            return false;                                                      // words, an http address
        }
        MarkdownPictures asked = pictures;
        Component<?> picture = pictures.drawn(relativeToShowing(name), source, width, () -> {
            if (pictures == asked && laidOutTo > 0) {                         // came later: laid out again with it
                relayOut();
            }
        });
        if (picture == null) {
            return false;
        }
        inViewsTheme(picture);
        int top = lines.size();
        for (int row = 0; row < picture.getHeight(); row++) {
            lines.add(new ArrayList<Piece>());
        }
        for (ScreenLineSegment segment : picture.getSegmentsBuffer().getSegments()) {
            int row = segment.getRow() - picture.getRow();
            if (row >= 0 && row < picture.getHeight()) {
                lines.get(top + row).add(new Piece(segment.getCol() - picture.getCol(), segment.getText(), segment.getColors(), only.target));
            }
        }
        return true;
    }

    // ---- tables: a real TableComponent draws each, off to one side; its segments become this view's lines

    private void layOutTable(Block block, int width) {
        TableModel<Object> model = tableModelOf(block);
        TableComponent<Object> table = new TableComponent<Object>(getTheme().dimColor(), model);
        table.setLinesStyle(TableComponent.TableLinesStyle.INNER);
        table.setSpacedRows(false);
        for (int c = 0; c < model.getColumnCount(); c++) {
            Align align = c < block.tableAlign.size() ? block.tableAlign.get(c) : Align.LEFT;      // ---: right, :---: centre
            TableColumnImpl column = new TableColumnImpl(model.getColumnName(c), null, model.getColumnName(c), c, align, null, true, false);
            column.setColumnRenderer(cells);
            column.setHeaderRenderer(new StyledTextCellRenderer(() -> getTheme().strongColor(), this::getTheme, align));   // as its column
            table.addColumn(column);
        }
        int wide = Math.min(width, table.widthNeeded());
        table.resize(new Dimension.Simple(table.heightAt(wide), wide));
        int skipped = noHeadings(model) ? HEADING_ROWS : 0;              // every heading empty: a key / value list, no heading row
        int top = lines.size() - skipped;
        for (int row = skipped; row < table.getHeight(); row++) {
            lines.add(new ArrayList<Piece>());
        }
        for (ScreenLineSegment segment : table.getSegmentsBuffer().getSegments()) {
            if (segment.getRow() >= skipped) {
                lines.get(top + segment.getRow()).add(new Piece(segment.getCol(), segment.getText(), segment.getColors(), null));
            }
        }
        tables.add(new TableShown(table, model, top, block.tableAlign));
    }

    private static final int HEADING_ROWS = 2;          // a table's heading row and the rule under it (one-line headings)

    private static boolean noHeadings(TableModel<Object> model) {
        for (int c = 0; c < model.getColumnCount(); c++) {
            if (!model.getColumnName(c).trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    // the block's rows as a model: the first are the headings, each cell's value its runs
    private static TableModel<Object> tableModelOf(Block table) {
        int columns = 0;
        for (List<List<Run>> row : table.tableRows) {
            columns = Math.max(columns, row.size());
        }
        int columnCount = columns;
        return new TableModel<Object>() {
            public int getRowCount() {
                return table.tableRows.size() - 1;
            }

            public int getColumnCount() {
                return columnCount;
            }

            public String getColumnName(int column) {
                List<List<Run>> headings = table.tableRows.get(0);
                StringBuilder name = new StringBuilder();
                if (column < headings.size()) {
                    for (Run run : headings.get(column)) {
                        name.append(run.text);
                    }
                }
                return name.toString();
            }

            public Object getValueAt(int row, int column) {
                List<List<Run>> cells = table.tableRows.get(row + 1);
                return column < cells.size() ? cells.get(column) : new ArrayList<Run>();
            }
        };
    }

    // ---- wrapping

    /** runs as lines ending before column end; the first starts at firstCol, the rest at nextCol. forced: every plain word in this colour */
    static List<List<Piece>> wrapped(List<Run> runs, int end, int firstCol, int nextCol, Color forced, Theme theme) {
        return wrapped(runs, end, firstCol, nextCol, forced, theme, false);
    }

    /**
     * as wrapped(..); cut: a word wider than a whole line is cut with … instead of broken onto the next lines - for a
     * table cell, where "wp_backup_2026.tar.gz" or a checksum broken mid-word reads as two values
     */
    static List<List<Piece>> wrapped(List<Run> runs, int end, int firstCol, int nextCol, Color forced, Theme theme, boolean cut) {
        List<List<Piece>> wrapped = new ArrayList<List<Piece>>();
        List<Piece> line = new ArrayList<Piece>();
        int col = firstCol;
        boolean spaceOwed = false;
        for (Run run : runs) {
            Color color = colorOf(run, forced, theme);
            int i = 0;
            while (i < run.text.length()) {
                if (run.text.charAt(i) == ' ') {
                    spaceOwed = !line.isEmpty();
                    i++;
                    continue;
                }
                int wordEnd = run.text.indexOf(' ', i);
                String word = run.text.substring(i, wordEnd < 0 ? run.text.length() : wordEnd);
                i += word.length();
                while (!word.isEmpty()) {
                    int start = col + (spaceOwed ? 1 : 0);
                    if (start + word.length() > end && !line.isEmpty()) {       // the next line
                        wrapped.add(line);
                        line = new ArrayList<Piece>();
                        col = nextCol;
                        spaceOwed = false;
                        continue;
                    }
                    int fits = Math.max(1, Math.min(word.length(), end - start));   // a word wider than the line: broken
                    if (cut && fits < word.length()) {                                // ... or cut, ending in …
                        String shown = fits > 1 ? word.substring(0, fits - 1) + "…" : "…";
                        add(line, start, spaceOwed, shown, color, run.target);
                        col = start + shown.length();
                        spaceOwed = false;
                        word = "";
                        continue;
                    }
                    add(line, start, spaceOwed, word.substring(0, fits), color, run.target);
                    col = start + fits;
                    spaceOwed = false;
                    word = word.substring(fits);
                }
            }
        }
        if (!line.isEmpty()) {
            wrapped.add(line);
        }
        return wrapped;
    }

    // joined to the piece before when it is the same kind of text, so a line isn't a segment a word
    private static void add(List<Piece> line, int col, boolean spaced, String word, Color color, String target) {
        Piece last = line.isEmpty() ? null : line.get(line.size() - 1);
        boolean same = last != null && last.color == color && (target == null ? last.target == null : target.equals(last.target));
        if (same) {
            line.set(line.size() - 1, new Piece(last.col, last.text + (spaced ? " " : "") + word, color, target));
        } else {
            line.add(new Piece(col, word, color, target));
        }
    }

    private static Color colorOf(Run run, Color forced, Theme theme) {
        switch (run.style) {
            case BOLD:   return theme.strongColor();
            case ITALIC: return theme.emphasisColor();
            case CODE:   return theme.codeColor();
            case LINK:   return theme.linkColor();
            case IMAGE:  return theme.linkColor();
            default:     return forced != null ? forced : theme.textColor();
        }
    }

    private static List<Piece> line(Piece piece) {
        List<Piece> line = new ArrayList<Piece>();
        line.add(piece);
        return line;
    }

    private static String repeat(char c, int times) {
        return new String(new char[Math.max(0, times)]).replace('\0', c);
    }

    // ---- drawing

    @Override
    protected void draw(Color color, IScreenLineSegmentsBuffer segments) {
        if (laidOutTo > 0 && getTheme() != laidOutIn) {
            layOutLines(laidOutTo);                         // a new theme: the same lines, in its colours
        }
        for (int row = 0; row < lines.size(); row++) {
            for (Piece piece : lines.get(row)) {
                if (piece.col < getWidth()) {                                  // code wider than the view stops at its edge
                    segments.merge(ScreenLineSegment.UTIL.segmentsOf(piece.text, piece.color,
                            new Rectangle.Simple(row, piece.col, 1, getWidth() - piece.col)));
                }
            }
        }
    }
}

package mizzen.components.scroll;

import mizzen.components.CompositeWithFocusManager;
import mizzen.components.markdown.MarkdownView;
import mizzen.components.composite.VerticalPanel;
import mizzen.core.Canvas;
import mizzen.events.focus.RequestFocusEvent;
import mizzen.events.focus.ToFocusable;
import mizzen.events.keyboard.KeyEvent;
import mizzen.events.keyboard.KeyStroke;
import mizzen.events.keyboard.KeyboardHandler;
import mizzen.events.keyboard.Keys;
import mizzen.geom.Dimension;
import mizzen.supportfortesting.CanvasForTesting;
import mizzen.supportfortesting.SyncEventLoop;
import mizzen.textsegments.ScreenLineSegment;
import junit.framework.TestCase;

/**
 * A scroll pane's search driven by an app, as a pager gives it keys of its own (/ to search, n and N for the next and
 * previous match):
 * <pre>
 *     SearchFunctionForScrollableComponent search = SearchFunctionForScrollableComponent.addFinderToScrollable(pane);
 *     search.find(bus);        // the box opens and takes the keys; Enter searches, then gives the keys back to
 *                              // a document that takes keys (plain text takes none: they stay in the box)
 *     search.next();
 *     search.previous();
 * </pre>
 * The pane's title is left alone: the footer's "1 of 3" says what was found, from one match on.
 */
public class SearchDrivenByAppTest extends TestCase {

    private final SyncEventLoop bus = new SyncEventLoop();
    private final CompositeWithFocusManager root = new CompositeWithFocusManager();
    private ScrollableComponent pane;
    private SearchFunctionForScrollableComponent search;

    /**
     * Shows 40 lines in a focused pane 10 rows high (8 inside its border), titled notes.md. "match" is on lines 3, 20
     * and 30 (rows 2, 19 and 29), "unique" on line 25 only.
     */
    @Override
    protected void setUp() throws Exception {
        VerticalPanel content = new VerticalPanel();
        for (int i = 1; i <= 40; i++) {
            String words = i == 3 || i == 20 || i == 30 ? " match" : i == 25 ? " unique" : "";
            content.addText(String.format("%-40s", "line " + i + words));
        }
        pane = new ScrollableComponent(new Dimension.Simple(10, 70), content).setTitle("notes.md");
        search = SearchFunctionForScrollableComponent.addFinderToScrollable(pane);
        Canvas canvas = CanvasForTesting.buildCanvasForTestingNoControlCodesInOutput();
        root.add(0, 0, pane);
        canvas.addComponentSegments(root);
        bus.setRoot(root);
        bus.deliver(new RequestFocusEvent(ToFocusable.UTIL.toFocusable(pane)));
    }

    /** Sends key, as the terminal would, to whatever has the keys. */
    private void press(KeyStroke key) {
        bus.deliver(new KeyEvent("test", key));
        bus.drain();
    }

    /** Opens the search box as the app does, types text into it and presses Enter. */
    private void searchFor(String text) {
        search.find(bus);
        bus.drain();
        for (char c : text.toCharArray()) {
            press(new KeyStroke(c));
        }
        press(Keys.ENTER_KEYSTROKE);
    }

    /** Returns the text on one of the pane's rows: 0 is its top border, with the title. */
    private String row(int row) {
        StringBuilder text = new StringBuilder();
        for (ScreenLineSegment s : pane.getSegmentsBuffer().getSegments()) {
            if (s.getRow() == row) {
                text.append(s.getText());
            }
        }
        return text.toString();
    }

    /** Returns the bottom border, with the footer: the search box and the count. */
    private String footer() {
        return row(pane.getHeight() - 1);
    }

    /** Returns the content row on the pane's top row. */
    private int top() {
        return pane.getOffsetIntoSource().getRow();
    }

    public void testEnterSearchesAndTheBoxStaysWithTheCount() {
        searchFor("match");
        assertTrue(footer(), footer().contains("1 of    3"));
        assertTrue("the box still has the text: " + footer(), footer().contains("match"));
    }

    /** the app around a reader: it hears the keys nothing inside used, and notes each Esc */
    static class App extends VerticalPanel implements KeyboardHandler {
        int escapes = 0;

        @Override
        public boolean onKey(KeyEvent ke) {
            escapes++;
            return true;
        }

        @Override
        public boolean wantsKey(KeyEvent ke) {
            return ke.isKeyStroke(Keys.ESC_KEYSTROKE);
        }
    }

    private final App app = new App();

    /**
     * Shows 40 paragraphs in a MarkdownView, which takes keys as in a reader ("match" on line 3), in a pane 10 rows
     * high, inside an app that hears what nothing inside used; the MarkdownView has the keys.
     */
    private void inAReader() throws Exception {
        StringBuilder markdown = new StringBuilder();
        for (int i = 1; i <= 40; i++) {
            markdown.append("line ").append(i).append(i == 3 ? " match" : "").append("\n\n");
        }
        MarkdownView document = new MarkdownView(markdown.toString());
        ScrollableComponent reader = MarkdownView.inScrollPane(document);
        reader.resize(new Dimension.Simple(10, 70));
        pane = reader;
        search = SearchFunctionForScrollableComponent.addFinderToScrollable(reader);
        app.add(reader);
        CompositeWithFocusManager readerRoot = new CompositeWithFocusManager();
        readerRoot.add(0, 0, app);
        CanvasForTesting.buildCanvasForTestingNoControlCodesInOutput().addComponentSegments(readerRoot);
        bus.setRoot(readerRoot);
        bus.deliver(new RequestFocusEvent(ToFocusable.UTIL.toFocusable(document)));
        bus.drain();
    }

    public void testAfterEnterTheKeysAreTheDocumentsAgain() throws Exception {
        inAReader();
        searchFor("match");
        press(new KeyStroke('x'));
        assertFalse("x not typed into the box: " + footer(), footer().contains("matchx"));
        int before = top();
        press(Keys.PGDN_KEYSTROKE);
        assertTrue("PgDn scrolls the document", top() > before);
    }

    public void testEscInTheDocumentAfterEnterEndsTheSearch() throws Exception {
        inAReader();
        searchFor("match");
        assertTrue("searching: " + footer(), footer().contains(" of "));
        press(Keys.ESC_KEYSTROKE);
        assertFalse("the box and count are gone: " + footer(), footer().contains("match") || footer().contains(" of "));
        assertTrue("the pane's own footer again: " + footer(), footer().contains("PgDn") && footer().contains("Find"));
    }

    public void testEscEndingTheSearchIsNotTheAppsButTheNextIs() throws Exception {
        inAReader();
        searchFor("match");
        press(Keys.ESC_KEYSTROKE);
        assertEquals("the search took it", 0, app.escapes);
        press(Keys.ESC_KEYSTROKE);
        assertEquals("no search open: the app hears it", 1, app.escapes);
    }

    public void testNextAndPreviousGoThroughTheMatchesAndStopAtTheEnds() {
        searchFor("match");
        search.next();
        assertTrue(footer(), footer().contains("2 of    3"));
        search.next();
        search.next();
        assertTrue("the last again: " + footer(), footer().contains("3 of    3"));
        search.previous();
        assertTrue(footer(), footer().contains("2 of    3"));
    }

    public void testOneMatchIsCountedAndNextShowsItAgain() {
        searchFor("unique");
        assertTrue(footer(), footer().contains("1 of    1"));
        pane.setViewOffset(0, 0);                                     // the reader scrolled away from it
        assertEquals(0, top());
        search.next();
        assertTrue("row 24 is in view again: top " + top(), top() <= 24 && 24 < top() + 8);
    }

    public void testTheFirstMatchShownIsTheFirstFromTheReadersPlace() {
        press(Keys.PGDN_KEYSTROKE);
        press(Keys.PGDN_KEYSTROKE);
        assertEquals("rows 16 to 23 in view", 16, top());
        searchFor("match");
        assertTrue("line 20's, not line 3's: " + footer(), footer().contains("2 of    3"));
    }

    public void testOpeningTheSearchKeepsTheReadersPlace() {
        press(Keys.PGDN_KEYSTROKE);
        search.find(bus);
        bus.drain();
        assertEquals("it used to jump to the top", 8, top());
    }

    public void testTheTitleIsLeftAlone() {
        searchFor("match");
        assertTrue(row(0), row(0).contains("notes.md") && !row(0).contains("Search"));
    }

    public void testFindAgainGivesTheBoxTheKeys() {
        searchFor("match");
        search.find(bus);
        bus.drain();
        press(new KeyStroke('x'));
        assertTrue("typed into the box: " + footer(), footer().contains("matchx"));
    }

    public void testEscEndsTheSearchFromTheDocument() {
        searchFor("match");
        press(Keys.ESC_KEYSTROKE);
        assertFalse("the box and count are gone: " + footer(), footer().contains("match") || footer().contains(" of "));
    }
}

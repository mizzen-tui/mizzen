package mizzen.components.markdown;

import java.util.HashMap;
import java.util.Map;

import mizzen.components.Component;
import mizzen.components.CompositeWithFocusManager;
import mizzen.components.TextComponent;
import mizzen.components.composite.VerticalPanel;
import mizzen.components.scroll.ScrollView;
import mizzen.components.scroll.ScrollableComponent;
import mizzen.events.focus.RequestFocusEvent;
import mizzen.events.focus.ToFocusable;
import mizzen.events.keyboard.KeyEvent;
import mizzen.events.keyboard.KeyStroke;
import mizzen.events.keyboard.Keys;
import mizzen.geom.Dimension;
import mizzen.supportfortesting.SyncEventLoop;
import junit.framework.TestCase;

/**
 * A view in a pane the app made (scrolledBy), as in inScrollPane: links scroll to their place, a new document starts
 * at the top, Back comes back to the reader's place; in a ScrollableComponent the title names the document. A
 * ScrollView's content may hold more than the view: the view scrolls to its own rows.
 */
public class MarkdownScrolledByTest extends TestCase {

    private final SyncEventLoop bus = new SyncEventLoop();
    private final Map<String, String> files = new HashMap<String, String>();
    private MarkdownView view;
    private CompositeWithFocusManager root;          // what onScreen put the pane on

    // a.md: a heading, 40 short paragraphs, "## Part", then 20 more; b.md the same under "# Bee"
    @Override
    protected void setUp() {
        StringBuilder text = new StringBuilder("# Top\n\n");
        for (int i = 1; i <= 40; i++) {
            text.append("line ").append(i).append("\n\n");
        }
        text.append("## Part\n\nhere\n\n");
        for (int i = 1; i <= 20; i++) {
            text.append("after ").append(i).append("\n\n");
        }
        files.put("a.md", text.toString());
        files.put("b.md", text.toString().replace("# Top", "# Bee"));
        view = MarkdownView.reading("a.md").readFrom(DocumentSource.texts(files::get));
    }

    /** Puts pane on a root that the bus routes to; the caller sizes it. */
    private void onScreen(Component<?> pane) {
        root = new CompositeWithFocusManager();
        root.add(pane);
        bus.setRoot(root);
    }

    /** the first words on the view's line at row */
    private String wordsAt(int row) {
        return view.lines.get(row).isEmpty() ? "" : view.lines.get(row).get(0).text;
    }

    // --- an app's own ScrollableComponent, first showing something else

    private ScrollableComponent ownPane() {
        ScrollableComponent pane = new ScrollableComponent(new TextComponent("plain text first"));
        onScreen(pane);
        pane.resize(new Dimension.Simple(12, 40));
        pane.getSegmentsBuffer();
        pane.setComponentBeingViewed(view);
        view.scrolledBy(pane);
        pane.resize(new Dimension.Simple(12, 40));       // as the app's layout would: the view wraps to it
        return pane;
    }

    public void testInItsOwnPaneALinkScrollsToItsPlace() {
        ScrollableComponent pane = ownPane();
        view.goTo("#part");
        assertEquals("Part", wordsAt(pane.getOffsetIntoSource().getRow()));
    }

    public void testInItsOwnPaneAnotherDocumentStartsAtTheTopAndBackComesBack() {
        ScrollableComponent pane = ownPane();
        view.goTo("#part");
        int place = pane.getOffsetIntoSource().getRow();
        view.goTo("b.md");
        assertEquals(0, pane.getOffsetIntoSource().getRow());
        assertEquals("Bee", wordsAt(0));
        view.history().back();
        assertEquals(place, pane.getOffsetIntoSource().getRow());
    }

    public void testInItsOwnPaneTheTitleNamesTheDocument() {
        ScrollableComponent pane = ownPane();
        assertEquals(" a.md ", pane.getTitle());
        view.goTo("b.md");
        assertEquals(" b.md ", pane.getTitle());
    }

    public void testWhileThePaneShowsSomethingElseTheViewLeavesItAlone() {
        ScrollableComponent pane = ownPane();
        pane.setComponentBeingViewed(new TextComponent("the text again"));
        pane.setTitle(" Notes ");
        view.goTo("b.md#part");
        assertEquals(0, pane.getOffsetIntoSource().getRow());
        assertEquals(" Notes ", pane.getTitle());
    }

    // --- a light ScrollView: its content a panel, with a row above the view

    private ScrollView lightPane() {
        VerticalPanel holder = new VerticalPanel();
        holder.add(new TextComponent("a row above the view"));
        holder.add(view);
        view.fitTo(39);                                   // the app wraps it: a column for the bar
        ScrollView light = new ScrollView(holder);
        view.scrolledBy(light);
        onScreen(light);
        light.resize(new Dimension.Simple(12, 40));
        light.getSegmentsBuffer();
        return light;
    }

    public void testInALightPaneALinkScrollsToItsPlaceBelowTheRowsAboveTheView() {
        ScrollView light = lightPane();
        view.goTo("#part");
        assertEquals("Part", wordsAt(light.getTopRow() - 1));
    }

    public void testInALightPaneAnotherDocumentStartsAtTheViewsTopAndBackComesBack() {
        ScrollView light = lightPane();
        view.goTo("#part");
        int place = light.getTopRow();
        view.goTo("b.md");
        assertEquals("the view's first row, under the row above it", 1, light.getTopRow());
        assertEquals("Bee", wordsAt(0));
        view.history().back();
        assertEquals(place, light.getTopRow());
    }

    // --- Alt-Left and Alt-Right, the keys for Back and Forward (a light pane has no ◀ ▶)

    /** Gives the view focus, as a click would, then sends key to whatever has the keys, as the terminal would. */
    private void pressInTheView(KeyStroke key) {
        bus.deliver(new RequestFocusEvent(ToFocusable.UTIL.toFocusable(view)));
        bus.deliver(new KeyEvent("test", key));
        bus.drain();
    }

    public void testAltLeftGoesBackAndAltRightForward() {
        ScrollView light = lightPane();
        view.goTo("#part");
        int place = light.getTopRow();
        view.goTo("b.md");
        pressInTheView(Keys.ALT_LEFT_KEYSTROKE);
        assertEquals("back in a.md", "a.md", view.path());
        assertEquals("at the place left", place, light.getTopRow());
        pressInTheView(Keys.ALT_RIGHT_KEYSTROKE);
        assertEquals("forward again", "b.md", view.path());
    }

    public void testWithNoHistoryKeptAltLeftDoesNothing() {
        lightPane();
        view.keepHistory(false);
        view.goTo("b.md");
        pressInTheView(Keys.ALT_LEFT_KEYSTROKE);
        assertEquals("b.md", view.path());
    }

    public void testCtrlLeftAndCtrlRightGoBackAndForwardToo() {
        lightPane();
        view.goTo("b.md");
        pressInTheView(Keys.CTRL_LEFT_KEYSTROKE);
        assertEquals("a.md", view.path());
        pressInTheView(Keys.CTRL_RIGHT_KEYSTROKE);
        assertEquals("b.md", view.path());
    }
}

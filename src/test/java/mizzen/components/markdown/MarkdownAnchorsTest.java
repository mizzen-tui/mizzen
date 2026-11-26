package mizzen.components.markdown;

import static mizzen.events.mouse.MouseEventsForTesting.click;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import mizzen.components.CompositeWithFocusManager;
import mizzen.components.markdown.MarkdownDocument.Heading;
import mizzen.components.scroll.ScrollableComponent;
import mizzen.geom.Dimension;
import mizzen.supportfortesting.SyncEventLoop;
import mizzen.textsegments.ScreenLineSegment;
import junit.framework.TestCase;

/**
 * Places in a markdown document by id, as GitHub names them: the ids, the headings for a table of contents, goTo and
 * links to "#id" and "other.md#id" in a scroll pane at any width, and Back and Forward to where the reader was.
 */
public class MarkdownAnchorsTest extends TestCase {

    private final SyncEventLoop bus = new SyncEventLoop();
    private final Map<String, String> files = new HashMap<String, String>();
    private MarkdownView view;
    private ScrollableComponent pane;

    // a.md and b.md: a heading, links, 40 short paragraphs, then "## Part" and a little under it
    @Override
    protected void setUp() throws Exception {
        StringBuilder text = new StringBuilder("# Top\n\n[to part](#part) and [b at part](b.md#part) and [b missing](b.md#nope)\n\n");
        for (int i = 1; i <= 40; i++) {
            text.append("line ").append(i).append("\n\n");
        }
        text.append("## Part\n\nhere\n\n");
        for (int i = 1; i <= 20; i++) {
            text.append("after ").append(i).append("\n\n");
        }
        files.put("a.md", text.toString());
        files.put("b.md", text.toString().replace("# Top", "# Bee"));
        view = new MarkdownView("a.md", files::get);
        pane = MarkdownView.inScrollPane(view);
        CompositeWithFocusManager root = new CompositeWithFocusManager();
        root.add(pane);
        bus.setRoot(root);
        pane.resize(new Dimension.Simple(12, 40));
        pane.getSegmentsBuffer();
    }

    /** the first words on the pane's top row */
    private String top() {
        List<MarkdownView.Piece> line = view.lines.get(pane.getOffsetIntoSource().getRow());
        return line.isEmpty() ? "" : line.get(0).text;
    }

    /** the pane's top border as drawn: its title, and ◀ ▶ when shown */
    private String topBorder() {
        char[] row = new char[pane.getWidth()];
        Arrays.fill(row, ' ');
        for (ScreenLineSegment segment : pane.getSegmentsBuffer().getSegments()) {
            if (segment.getRow() == pane.getRow()) {
                String text = segment.getText();
                for (int i = 0; i < text.length() && segment.getCol() - pane.getCol() + i < row.length; i++) {
                    row[segment.getCol() - pane.getCol() + i] = text.charAt(i);
                }
            }
        }
        return new String(row);
    }

    private void clickLink(String target) {
        for (int row = 0; row < view.lines.size(); row++) {
            for (int col = 0; col < view.getWidth(); col++) {
                if (target.equals(view.linkAt(row, col))) {
                    view.onClick(click(row, col, bus));
                    bus.drain();
                    return;
                }
            }
        }
        fail("no link to " + target);
    }

    public void testIdsAreGitHubs() {
        assertEquals("quick-start", MarkdownDocument.idOf("Quick start"));
        assertEquals("1-yes-or-no", MarkdownDocument.idOf("1. Yes or no"));
        assertEquals("whats-new", MarkdownDocument.idOf("What's new?"));
        assertEquals("appreadsstdin-call", MarkdownDocument.idOf("appReadsStdin() call"));
        assertEquals("snake_case-and-dash-es", MarkdownDocument.idOf("snake_case and dash-es"));
    }

    public void testHeadingsWithTheirIdsLevelsAndParents() {
        MarkdownDocument doc = MarkdownParser.parse("# Mizzen\n\n## Install\n\n#### From `source`\n\n## Notes\n\n## Notes\n\n## Use");
        List<String> shown = new ArrayList<String>();
        for (Heading h : doc.headings()) {
            shown.add(h + " under " + (h.parent == null ? "-" : h.parent.text));
        }
        assertEquals("[1 Mizzen #mizzen under -, 2 Install #install under Mizzen, 4 From source #from-source under Install,"
                   + " 2 Notes #notes under Mizzen, 2 Notes #notes-1 under Mizzen, 2 Use #use under Mizzen]", shown.toString());
    }

    public void testAnATagIsAnIdAndIdsIgnoreCaseAndEscapes() {
        MarkdownDocument doc = MarkdownParser.parse("# Quick start\n\n<a name=\"faq\"></a>\n**Why?** Because\n\nend <a id='late'></a>");
        assertEquals(0, doc.blockOf("Quick-Start"));
        assertEquals(1, doc.blockOf("faq"));
        assertEquals(2, doc.blockOf("late"));
        assertEquals(-1, doc.blockOf("nope"));
        assertEquals("quick start", MarkdownAnchor.of("#quick%20start").id);
        assertEquals("the tag shows nothing", "Why?", MarkdownDocument.textOf(doc.blocks.get(1).runs).substring(0, 4));
    }

    public void testAnchorsFromTargets() {
        assertEquals("docs/B.md|native", MarkdownAnchor.of("docs/B.md#native").document + "|" + MarkdownAnchor.of("docs/B.md#native").id);
        assertEquals("|part", MarkdownAnchor.of("#part").document + "|" + MarkdownAnchor.of("#part").id);
        assertTrue(MarkdownAnchor.isAnchor("#part"));
        assertTrue(MarkdownAnchor.isAnchor("b.md#part"));
        assertFalse(MarkdownAnchor.isAnchor("#"));
        assertFalse(MarkdownAnchor.isAnchor("https://x.org/a.md#part"));
        assertFalse(MarkdownAnchor.isAnchor("X.java#main"));
    }

    public void testGoToPutsTheHeadingAtThePanesTop() {
        assertTrue(view.goTo("#part"));
        assertEquals("Part", top());
        assertFalse("no such id: nothing moves", view.goTo("#nope"));
        assertEquals("Part", top());
    }

    public void testNearTheEndItGoesAsFarAsTheEndAllows() {
        files.put("a.md", "# Top\n\nx\n\n## Last\n\nend");
        view.readFrom(DocumentSource.texts(files::get));
        assertTrue(view.goTo("#last"));
        assertEquals("the document fits: nothing to scroll", 0, pane.getOffsetIntoSource().getRow());
    }

    public void testGoToAtAnotherWidthAndTheWordsAtTheTopStayOnAResize() {
        pane.resize(new Dimension.Simple(12, 20));
        pane.getSegmentsBuffer();
        assertTrue(view.goTo("#part"));
        assertEquals("Part", top());
        pane.resize(new Dimension.Simple(12, 60));
        pane.getSegmentsBuffer();
        assertEquals("after a resize", "Part", top());
    }

    public void testLinksToAnIdHereAndInAnotherDocument() {
        clickLink("#part");
        assertEquals("Part", top());
        pane.setViewOffset(0, 0);
        clickLink("b.md#part");
        assertEquals(" b.md ", pane.getTitle());
        assertEquals("Part", top());
        assertEquals("b's headings now", "Bee", view.headings().get(0).text);
    }

    public void testAnotherDocumentWithNoSuchIdOpensAtItsTop() {
        clickLink("b.md#nope");
        assertEquals(" b.md ", pane.getTitle());
        assertEquals(0, pane.getOffsetIntoSource().getRow());
    }

    public void testBackReturnsToWhereTheReaderWasAndForwardUndoesIt() {
        pane.setViewOffset(6, 0);                                // a blank line between two paragraphs: Back returns to it too
        String reading = top();
        assertEquals("the blank line", "", reading);
        clickLink("b.md#part");
        assertTrue(view.history().back());
        assertEquals(" a.md ", pane.getTitle());
        assertEquals("where the reader was", reading, top());
        assertTrue(view.history().forward());
        assertEquals("Part", top());
    }

    public void testAJumpInTheDocumentIsAStepBack() {
        clickLink("#part");
        assertTrue(view.history().back());
        assertEquals("Top", top());
    }

    public void testTheArrowsAreOnTheBorderOnlyOnceThereIsHistory() {
        assertFalse(topBorder(), topBorder().contains("◀"));
        clickLink("#part");
        assertTrue(topBorder(), topBorder().contains("◀") && topBorder().contains("▶"));
    }

    public void testWithoutHistoryLinksStillWork() {
        view.keepHistory(false);
        clickLink("b.md#part");
        assertEquals("Part", top());
        assertFalse(view.history().canGoBack());
        assertFalse("no arrows: " + topBorder(), topBorder().contains("◀"));
    }

    public void testShowNameFalseLeavesTheTitleToTheApp() {
        view.showName(false);
        pane.setTitle(" Help ");
        clickLink("b.md#part");
        assertEquals(" Help ", pane.getTitle());
    }

    public void testListenersHearEachDocumentShown() {
        List<String> heard = new ArrayList<String>();
        view.onDocumentShown(() -> heard.add(view.headings().get(0).text));
        clickLink("#part");
        clickLink("b.md#part");
        view.history().back();
        view.setMarkdown("# New");
        assertEquals("a jump in the document is no new document", "[Bee, Top, New]", heard.toString());
    }

    /** mdread's table of contents: a second view of generated links, whose clicks go to the document */
    public void testATableOfContents() {
        StringBuilder toc = new StringBuilder();
        for (Heading h : view.headings()) {
            toc.append("- [").append(h.text).append("](#").append(h.id).append(")\n");
        }
        MarkdownView contents = new MarkdownView(toc.toString());
        contents.onLink((target) -> target.startsWith("#"), (te) -> view.goTo(te.getTarget()));
        CompositeWithFocusManager root = (CompositeWithFocusManager) pane.getParentContainer();
        root.add(contents);
        contents.fitTo(20);
        for (int row = 0; row < contents.lines.size(); row++) {
            for (int col = 0; col < 20; col++) {
                if ("#part".equals(contents.linkAt(row, col))) {
                    contents.onClick(click(row, col, bus));
                    bus.drain();
                    assertEquals("Part", top());
                    return;
                }
            }
        }
        fail("no #part in the contents");
    }
}

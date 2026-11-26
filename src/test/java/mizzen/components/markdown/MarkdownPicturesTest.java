package mizzen.components.markdown;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import mizzen.components.markdown.MarkdownDocument.Run;
import junit.framework.TestCase;

/**
 * Pictures in a MarkdownView, when the app turns them on: an image on a line of its own is drawn where its words
 * were, read from the view's source relative to the document showing; anything else stays its words.
 */
public class MarkdownPicturesTest extends TestCase {

    private final Map<String, byte[]> files = new HashMap<String, byte[]>();
    private final List<String> asked = new ArrayList<String>();               // every name the source was asked for
    private MarkdownView view;

    /**
     * README.md has a picture inside a link, then a line of text; docs/img/wide.png is 80 x 40 pixels (twice as wide
     * as high), so at 40 columns it is 10 rows high: 40 * 40 / 80 / 2.
     */
    @Override
    protected void setUp() throws Exception {
        files.put("docs/img/wide.png", png(80, 40));
        readme("[![Quick start](docs/img/wide.png)](QuickStart.java)\n\nafter the picture");
    }

    /** Puts markdown in README.md and shows it in a new view, 40 wide, reading from files and noting each name asked. */
    private void readme(String markdown) {
        files.put("README.md", markdown.getBytes(StandardCharsets.UTF_8));
        view = MarkdownView.reading("README.md").readFrom((path) -> {
            asked.add(path);
            return files.get(path);
        });
        view.fitTo(40);
    }

    /** Returns a picture w by h pixels, red on the left half and blue on the right, as PNG bytes. */
    private static byte[] png(int w, int h) throws Exception {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                image.setRGB(x, y, x < w / 2 ? 0xff0000 : 0x0000ff);
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    /** Returns the text of one laid-out line. */
    private String line(int i) {
        StringBuilder text = new StringBuilder();
        for (MarkdownView.Piece piece : view.lines.get(i)) {
            text.append(piece.text);
        }
        return text.toString();
    }

    /** Returns the line holding text, or -1. */
    private int lineWith(String text) {
        for (int i = 0; i < view.lines.size(); i++) {
            if (line(i).contains(text)) {
                return i;
            }
        }
        return -1;
    }

    /** Returns how many times the source was asked for name. */
    private int timesAsked(String name) {
        int n = 0;
        for (String a : asked) {
            n += a.equals(name) ? 1 : 0;
        }
        return n;
    }

    public void testWithNoPicturesTheImageIsItsWordsAndNoPictureIsRead() {
        assertEquals("Quick start", line(0));
        assertEquals(0, timesAsked("docs/img/wide.png"));
    }

    public void testOnTheImageIsDrawnAsWideAsTheTextAndTheTextGoesOnBelowIt() {
        view.pictures(MarkdownView.inBlocks());
        assertEquals("the words are gone", -1, lineWith("Quick start"));
        assertEquals("10 rows of picture, a blank line, then the text", 11, lineWith("after the picture"));
        int widest = 0;
        for (int i = 0; i < 10; i++) {
            for (MarkdownView.Piece piece : view.lines.get(i)) {
                widest = Math.max(widest, piece.col + piece.text.length());
            }
        }
        assertEquals("as wide as the text", 40, widest);
    }

    public void testAClickOnThePictureGoesWhereItsLinkWent() {
        view.pictures(MarkdownView.inBlocks());
        assertEquals("QuickStart.java", view.linkAt(5, 20));
    }

    public void testAPictureWithNoLinkClicksAsItsOwnName() {
        readme("![Wide](docs/img/wide.png)");
        view.pictures(MarkdownView.inBlocks());
        assertEquals("docs/img/wide.png", view.linkAt(5, 20));
    }

    public void testAResizeDrawsItAgainWithoutReadingItAgain() {
        view.pictures(MarkdownView.inBlocks());
        view.fitTo(20);
        assertEquals("20 wide: 5 rows", 6, lineWith("after the picture"));
        assertEquals(1, timesAsked("docs/img/wide.png"));
    }

    public void testNoHigherThanMaxRowsAndNarrowerThen() {
        view.pictures(MarkdownView.inBlocks(), 4);
        assertEquals(5, lineWith("after the picture"));
        int widest = 0;
        for (MarkdownView.Piece piece : view.lines.get(0)) {
            widest = Math.max(widest, piece.col + piece.text.length());
        }
        assertEquals("4 rows high: 16 wide, keeping its proportions", 16, widest);
    }

    public void testOffAgainTheWordsAreBack() {
        view.pictures(MarkdownView.inBlocks());
        view.pictures(null);
        assertEquals("Quick start", line(0));
        assertEquals(2, lineWith("after the picture"));
    }

    public void testWhatIsNotAPictureStaysItsWords() {
        files.put("notes.txt", "not a picture".getBytes(StandardCharsets.UTF_8));
        readme("![Gone](gone.png)\n\n![Text](notes.txt)\n\n![Web](https://example.com/a.png)");
        view.pictures(MarkdownView.inBlocks());
        assertEquals("[Gone]", line(0));
        assertEquals("[Text]", line(2));
        assertEquals("[Web]", line(4));
        assertEquals("no network fetch", 0, timesAsked("https://example.com/a.png"));
    }

    public void testAnImageInASentenceStaysItsWords() {
        readme("see ![Wide](docs/img/wide.png) here");
        view.pictures(MarkdownView.inBlocks());
        assertEquals("one line of words", 1, view.lines.size());
        assertTrue(line(0), line(0).contains("[Wide]"));
    }

    public void testANameIsRelativeToTheDocumentShowing() {
        files.put("docs/GUIDE.md", "![Wide](img/wide.png)".getBytes(StandardCharsets.UTF_8));
        view.pictures(MarkdownView.inBlocks());
        view.open("docs/GUIDE.md");
        assertEquals("drawn: no words", -1, lineWith("Wide"));
        assertEquals(1, timesAsked("docs/img/wide.png"));
    }

    public void testALinkAroundAnImageKeepsTheImagesName() {
        Run link = MarkdownParser.parse("[![Quick start](docs/img/wide.png)](QuickStart.java)").blocks.get(0).runs.get(0);
        assertEquals("QuickStart.java", link.target);
        assertEquals("docs/img/wide.png", link.image);
        Run words = MarkdownParser.parse("[see ![a](a.png)](X.java)").blocks.get(0).runs.get(0);
        assertNull("words beside it: not a picture", words.image);
    }
}

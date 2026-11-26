package mizzen.components.markdown;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.imageio.ImageIO;

import mizzen.components.CompositeWithFocusManager;
import mizzen.components.scroll.ScrollableComponent;
import mizzen.geom.Dimension;
import mizzen.supportfortesting.SyncEventLoop;
import junit.framework.TestCase;

/**
 * A source that answers later (a pipe to another process, the network): its fetch returns at once and gives the bytes
 * when they come, on the event bus thread. The view shows a page saying the document is on its way, and pictures as
 * their words, then the document and the pictures when they come; an answer for a document the reader has left is
 * dropped. answeringOn(bus) hands an answer from another thread to the bus.
 */
public class DocumentSourceLaterTest extends TestCase {

    /** Answers only when the test says so (answer), as a source waiting on another process would. */
    private static class Later implements DocumentSource {
        final Map<String, List<Consumer<byte[]>>> waiting = new HashMap<String, List<Consumer<byte[]>>>();
        final List<String> asked = new ArrayList<String>();

        @Override
        public byte[] bytes(String path) {
            return null;                                       // nothing at once
        }

        @Override
        public void fetch(String path, Consumer<byte[]> onFetched) {
            asked.add(path);
            waiting.computeIfAbsent(path, (p) -> new ArrayList<Consumer<byte[]>>()).add(onFetched);
        }

        /** Gives everyone waiting for path its bytes (null: nothing by that name), as the bus thread would. */
        void answer(String path, byte[] bytes) {
            List<Consumer<byte[]>> those = waiting.remove(path);
            for (Consumer<byte[]> onFetched : those == null ? new ArrayList<Consumer<byte[]>>() : those) {
                onFetched.accept(bytes);
            }
        }

        void answer(String path, String text) {
            answer(path, text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private final Later later = new Later();
    private MarkdownView view;

    @Override
    protected void setUp() {
        view = MarkdownView.reading("a.md").readFrom(later);
        view.fitTo(40);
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

    /** Returns a picture w by h pixels, all red, as PNG bytes. */
    private static byte[] png(int w, int h) throws Exception {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                image.setRGB(x, y, 0xff0000);
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    public void testADocumentOnItsWayShowsAPageSayingSoThenItself() {
        assertEquals("Loading a.md ...", line(0));
        later.answer("a.md", "# A\n\nfirst words");
        assertEquals("A", line(0));
        assertTrue(lineWith("first words") > 0);
    }

    public void testAMissingDocumentThatAnswersLaterIsNotFound() {
        later.answer("a.md", (byte[]) null);
        assertEquals("Not found", line(0));
    }

    public void testTheListenersHearWhenTheLinkedDocumentComesNotBefore() {
        later.answer("a.md", "# A");
        int[] heard = {0};
        view.onDocumentShown(() -> heard[0]++);
        view.open("b.md");
        assertEquals("it names the document asked for at once", "b.md", view.path());
        assertEquals(0, heard[0]);
        later.answer("b.md", "# B");
        assertEquals(1, heard[0]);
        assertEquals("B", line(0));
    }

    public void testAnAnswerForADocumentLeftMeanwhileIsDropped() {
        later.answer("a.md", "# A");
        view.open("b.md");
        view.open("c.md");
        later.answer("b.md", "# B");
        assertEquals("still waiting for c", "Loading c.md ...", line(0));
        later.answer("c.md", "# C");
        assertEquals("C", line(0));
        assertEquals("c.md", view.path());
    }

    public void testNewTextDropsADocumentStillComing() {
        view.setMarkdown("# Report");
        later.answer("a.md", "# A");
        assertEquals("Report", line(0));
    }

    public void testANewSourceDropsADocumentStillComingFromTheOld() {
        view.readFrom(DocumentSource.of("a.md", "# From the new source"));
        later.answer("a.md", "# A");
        assertEquals("From the new source", line(0));
    }

    public void testAPictureIsItsWordsUntilItComesAndIsAskedForOnce() throws Exception {
        later.answer("a.md", "![Wide](wide.png)\n\nafter the picture");
        view.pictures(MarkdownView.inBlocks());
        assertEquals("its words meanwhile", "[Wide]", line(0));
        view.fitTo(20);
        view.fitTo(40);
        assertEquals("asked once, though laid out three times", 1,
                     later.asked.stream().filter("wide.png"::equals).count());
        later.answer("wide.png", png(80, 40));
        assertEquals("drawn: 10 rows, a blank line, the text", 11, lineWith("after the picture"));
        assertEquals(-1, lineWith("[Wide]"));
    }

    public void testAPictureThatComesAsNothingStaysItsWords() {
        later.answer("a.md", "![Wide](wide.png)");
        view.pictures(MarkdownView.inBlocks());
        later.answer("wide.png", (byte[]) null);
        assertEquals("[Wide]", line(0));
        view.fitTo(30);
        assertEquals("not asked again", 1, later.asked.stream().filter("wide.png"::equals).count());
    }

    public void testOrElseAsksTheNextWhenTheFirstAnswersNothingLater() {
        Later second = new Later();
        view = MarkdownView.reading("a.md").readFrom(later.orElse(second));
        view.fitTo(40);
        assertTrue("the second is asked only after the first answers", second.asked.isEmpty());
        later.answer("a.md", (byte[]) null);
        assertEquals(1, second.asked.size());
        second.answer("a.md", "# From the second");
        assertEquals("From the second", line(0));
    }

    public void testAnswersFromAnotherThreadReachTheViewOnTheBus() throws Exception {
        SyncEventLoop bus = new SyncEventLoop();
        view = MarkdownView.reading("a.md").readFrom(later.answeringOn(bus));
        view.fitTo(40);
        Thread reader = new Thread(() -> later.answer("a.md", "# From the pipe"));   // a pipe reader's thread
        reader.start();
        reader.join();
        assertEquals("not yet: the bus hasn't run it", "Loading a.md ...", line(0));
        bus.drain();
        assertEquals("From the pipe", line(0));
    }

    public void testAPlaceInADocumentOnItsWayIsScrolledToWhenItComes() {
        StringBuilder text = new StringBuilder("# B\n\n");
        for (int i = 1; i <= 40; i++) {
            text.append("line ").append(i).append("\n\n");
        }
        text.append("## Part\n\nhere\n\n");
        for (int i = 1; i <= 20; i++) {
            text.append("after ").append(i).append("\n\n");          // enough below Part for it to reach the top row
        }
        later.answer("a.md", "# A");
        ScrollableComponent pane = MarkdownView.inScrollPane(view);
        CompositeWithFocusManager root = new CompositeWithFocusManager();
        root.add(pane);
        new SyncEventLoop().setRoot(root);
        pane.resize(new Dimension.Simple(12, 40));
        pane.getSegmentsBuffer();

        assertTrue("true: it may have the place, once it comes", view.goTo("b.md#part"));
        assertEquals(0, pane.getOffsetIntoSource().getRow());
        later.answer("b.md", text.toString());
        assertEquals("Part", view.lines.get(pane.getOffsetIntoSource().getRow()).get(0).text);
    }
}

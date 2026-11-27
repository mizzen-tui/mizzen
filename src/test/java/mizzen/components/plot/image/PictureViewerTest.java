package mizzen.components.plot.image;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import javax.imageio.ImageIO;

import mizzen.components.input.Button;
import mizzen.components.plot.RenderType;
import mizzen.components.plot.image.ImageViewerFactory.ImageRenderRequest;
import mizzen.events.EventBus;
import mizzen.geom.Dimension;
import mizzen.textsegments.ScreenLineSegment;
import junit.framework.TestCase;

/**
 * A picture viewer shows a still picture or an animation alike, as a browser's img tag does: from bytes it finds out
 * which it has. It has an Options button unless told withoutOptions(); a change of settings draws the picture again;
 * start(..) plays an animation and does nothing for a still picture.
 */
public class PictureViewerTest extends TestCase {

    private static final String GIF = "src/main/resources/mizzen/examples/sampledata/images/bouncing-ball.gif";

    /** Returns a request to draw in blocks, 10 rows by 20 columns. */
    private static ImageRenderRequest request() {
        ImageRenderRequest request = new ImageRenderRequest();
        request.setImageRenderType(RenderType.BLOCK);
        request.setDesiredImgSizeInCharacters(new Dimension.Simple(10, 20));
        return request;
    }

    /** Returns a picture 40 by 20 pixels, red on the left half and blue on the right. */
    private static BufferedImage picture() {
        BufferedImage image = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 40; x++) {
            for (int y = 0; y < 20; y++) {
                image.setRGB(x, y, x < 20 ? 0xff0000 : 0x0000ff);
            }
        }
        return image;
    }

    /** Returns the picture above as PNG bytes, as a file would hold it. */
    private static byte[] png() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(picture(), "png", bytes);
        return bytes.toByteArray();
    }

    /** Returns how many Options buttons the viewer holds. */
    private static long buttons(PictureViewer viewer) {
        return viewer.getWrappedComponent().getChildren().stream().filter((c) -> c instanceof Button).count();
    }

    /** Returns everything the viewer draws, as text, segment after segment. */
    private static String drawn(PictureViewer viewer) {
        StringBuilder text = new StringBuilder();
        for (ScreenLineSegment segment : viewer.getSegmentsBuffer().getSegments()) {
            text.append(segment.getText()).append('\n');
        }
        return text.toString();
    }

    public void testOptionsByDefault() {
        try (PictureViewer viewer = new PictureViewer(picture(), request())) {
            assertEquals(1, buttons(viewer));
        }
    }

    public void testWithoutOptionsHasNoButton() {
        try (PictureViewer viewer = new PictureViewer(picture(), request()).withoutOptions().withoutOptions()) {   // twice is harmless
            assertEquals(0, buttons(viewer));
        }
    }

    public void testAStillPictureHasNothingToPlay() {
        try (PictureViewer viewer = new PictureViewer(picture(), request())) {
            assertSame("start does nothing, and says so by returning the viewer", viewer, viewer.start((EventBus) null, 100));
        }
    }

    public void testFromPngBytesItIsAStillPicture() throws IOException {
        try (PictureViewer viewer = PictureViewer.of(png(), request())) {
            assertFalse(drawn(viewer).trim().isEmpty());
            viewer.start((EventBus) null, 100);                    // no bus needed: there is nothing to play
        }
    }

    public void testFromGifBytesItPlays() throws IOException {
        try (PictureViewer viewer = PictureViewer.of(Files.readAllBytes(Paths.get(GIF)), request())) {
            assertTrue("more frames to show", viewer.hasFramesToPlay());
        }
    }

    public void testBytesThatAreNotAPictureAreRefused() {
        try {
            PictureViewer.of("not a picture".getBytes(StandardCharsets.UTF_8), request());
            fail("text bytes should be refused");
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().startsWith("not a picture"));
        }
    }

    public void testAChangeOfSettingsDrawsAStillPictureAgain() {
        ImageRenderRequest request = request();
        try (PictureViewer viewer = new PictureViewer(picture(), request).withoutOptions()) {
            String inBlocks = drawn(viewer);
            request.setImageRenderType(RenderType.ASCII);   // as the Options dialog does
            viewer.drawAgain();
            assertFalse("drawn the new way", inBlocks.equals(drawn(viewer)));
        }
    }
}

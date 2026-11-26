package mizzen.components.markdown;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import javax.imageio.ImageIO;

import mizzen.components.Component;
import mizzen.components.plot.image.ImageViewerFactory;
import mizzen.components.plot.image.ImageViewerFactory.ImageRenderRequest;
import mizzen.geom.Dimension;

/**
 * The pictures of a MarkdownView that shows them (MarkdownView.pictures(..)): reads each from the view's source,
 * keeps it once read, and draws it to a width in the way the app chose.
 * <p/>
 * It is a class of its own, made only when an app turns pictures on, so the image reading (ImageIO, AWT) is reached
 * only then. A native binary (GraalVM) of an app that never shows pictures leaves it out, and stays one file, with no
 * AWT libraries beside it.
 * <pre>
 *     view.pictures(MarkdownView.inBlocks());      // makes one of these
 * </pre>
 */
final class MarkdownPictures {

    private final ImageRenderRequest how;               // the app's: copied for each picture, never changed
    private final int maxRows;
    private static final BufferedImage COMING = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);  // a marker: asked for, not here yet

    private final Map<String, BufferedImage> kept = new HashMap<String, BufferedImage>();   // read, by name; null: not a picture; COMING: on its way

    /** Pictures drawn as how says, at most maxRows high. */
    MarkdownPictures(ImageRenderRequest how, int maxRows) {
        this.how = new ImageRenderRequest().copyFrom(how);
        this.maxRows = maxRows;
    }

    /** Returns pictures drawn the same way that have read nothing yet: for a view given a new source. */
    MarkdownPictures again() {
        return new MarkdownPictures(how, maxRows);
    }

    /**
     * Returns the picture named name drawn to width (or narrower, if maxRows makes it so), keeping its proportions;
     * null when source has nothing by that name, it is not a picture ImageIO can read (an SVG, a text file), or it is
     * still on its way. Each name is fetched once: a resize draws it again from what was read, and a name asked for
     * again while its fetch is out is not fetched again. When a picture comes later (the source's fetch answers
     * after it returns), arrived runs, so the view can lay the document out again with it.
     * <pre>
     *     Component&lt;?&gt; drawn = pictures.drawn("docs/img/arch.png", source, 80, this::relayOut);   // 80 wide
     * </pre>
     */
    Component<?> drawn(String name, DocumentSource source, int width, Runnable arrived) {
        if (!kept.containsKey(name)) {
            kept.put(name, COMING);
            boolean[] returned = {false};
            source.fetch(name, (bytes) -> {
                kept.put(name, read(bytes));
                if (returned[0]) {                      // it came later: the view lays out again
                    arrived.run();
                }
            });
            returned[0] = true;
        }
        BufferedImage image = kept.get(name);
        if (image == null || image == COMING || width < 1) {
            return null;
        }
        // a cell is about twice as tall as it is wide: a picture w wide and h high is width * h / w / 2 rows high
        int rows = (int) Math.round(width * (double) image.getHeight() / image.getWidth() / 2);
        int cols = width;
        if (rows > maxRows) {
            rows = maxRows;
            cols = (int) Math.round(rows * 2.0 * image.getWidth() / image.getHeight());
        }
        ImageRenderRequest request = new ImageRenderRequest().copyFrom(how);
        request.setImageToView(image);
        request.setDesiredImgSizeInCharacters(new Dimension.Simple(Math.max(1, rows), Math.max(1, Math.min(width, cols))));
        try {
            return ImageViewerFactory.fromImage(request);
        } catch (Exception cannotDraw) {                // grabbing its pixels failed: its words, then
            return null;
        }
    }

    /** Returns the picture in bytes, or null if there are none or they are not a picture ImageIO can read. */
    private static BufferedImage read(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));     // null: not a format it knows
        } catch (IOException | RuntimeException notAPicture) {
            return null;
        }
    }
}

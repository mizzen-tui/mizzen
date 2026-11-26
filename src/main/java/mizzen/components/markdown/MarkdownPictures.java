package mizzen.components.markdown;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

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

    /**
     * How the app wants pictures drawn (blocks or braille, the colours, the plot rule). It is a copy of the request the
     * app gave pictures(..), so the app changing its own request later changes nothing here. Each picture is drawn
     * with a copy of this one, which is never changed.
     */
    private final ImageRenderRequest how;

    /** The most rows a picture may take. A picture that would be taller is drawn narrower, keeping its proportions. */
    private final int maxRows;

    /**
     * The pictures already fetched from the source and decoded, by the name the document gives them, so each is
     * fetched only once: a resize draws it again from here. A name whose value is null was fetched, but its bytes
     * were not a picture ImageIO can read (an SVG, a text file, nothing by that name). It is cached as null so that it
     * is not fetched again, and MarkdownView shows the image's alt text (the words in ![words](name)) instead.
     */
    private final Map<String, BufferedImage> pictureCache = new HashMap<String, BufferedImage>();

    /**
     * The names asked of the source whose bytes have not come yet: a source that answers later (a pipe, the network)
     * has them out. A name in here is not asked for again while it is out.
     * <p/>
     * It is a set of names on purpose, not a marker image put in pictureCache: this class must not make an AWT object
     * (such as a BufferedImage) in a static initializer. MarkdownView names this class, so a native binary
     * (GraalVM) keeps its static initializer, and an AWT object made there brings AWT's libraries into the binary of
     * every app with a MarkdownView, even one that never shows pictures.
     */
    private final Set<String> namesBeingFetched = new HashSet<String>();

    /** Pictures drawn as how says, at most maxRows high. */
    MarkdownPictures(ImageRenderRequest how, int maxRows) {
        this.how = new ImageRenderRequest().copyFrom(how);
        this.maxRows = maxRows;
    }

    /**
     * Returns a new MarkdownPictures that draws pictures the same way as this one, with an empty cache. A view calls
     * it when it is given a new source: the pictures cached so far came from the old source.
     */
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
        if (!pictureCache.containsKey(name) && !namesBeingFetched.contains(name)) {
            namesBeingFetched.add(name);
            boolean[] returned = {false};               // set once fetch returns: an answer after that came later
            source.fetch(name, (bytes) -> {
                namesBeingFetched.remove(name);
                pictureCache.put(name, read(bytes));
                if (returned[0]) {                      // it came later: the view lays out again
                    arrived.run();
                }
            });
            returned[0] = true;
        }
        BufferedImage image = pictureCache.get(name);
        if (image == null || width < 1) {
            // Nothing to draw: the picture hasn't come from the source yet, its bytes weren't a picture, or there is no
            // width. MarkdownView then shows the image's alt text (the words in ![words](name)) where it would be.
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
        } catch (Exception cannotDraw) {
            // Drawing failed (reading the picture's pixels can throw for an unusual image format): nothing to draw, so
            // MarkdownView shows the image's alt text instead, as for a file that isn't a picture.
            return null;
        }
    }

    /**
     * Decodes the bytes a source gave for a picture's name into an image, with ImageIO. Returns null when bytes is
     * null (the source had nothing by that name) or isn't in a format ImageIO can read (an SVG, a text file).
     */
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

package mizzen.components.plot.image;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.NoSuchElementException;

import javax.imageio.ImageIO;

import mizzen.components.Component;
import mizzen.components.ComponentWithFocus;
import mizzen.components.composite.Composite;
import mizzen.components.plot.image.ImageViewerFactory.ImageRenderRequest;
import mizzen.components.plot.image.animate.AnimatedGifImageIterator;
import mizzen.components.plot.image.animate.ImageAnimatorComponent;
import mizzen.components.plot.image.animate.ImageIterator;
import mizzen.controlcodes.color.Color;
import mizzen.events.ChainedEventHandler;
import mizzen.events.EventBus;
import mizzen.events.TerminalEvent;
import mizzen.geom.Align;
import mizzen.geom.VAlign;
import mizzen.geom.position.Position;
import mizzen.geom.position.PositionRelativeFactory;

/**
 * A picture on screen, still or animated, as a browser's img tag shows a JPEG and an animated GIF alike. It has an
 * Options button at its top right, which opens a dialog of render settings (blocks, braille or ASCII, the colours,
 * which dots to plot); the picture is drawn again as they change. withoutOptions() leaves the picture alone.
 * <p/>
 * A picture of one frame (a PNG, a JPEG, a one-frame GIF) is drawn once. One of several frames (an animated GIF, or
 * any ImageIterator) plays once start(..) is called: start does nothing for a still picture, so an app can call it
 * for every picture without asking which kind it has.
 * <pre>
 *     PictureViewer logo = PictureViewer.of(bytes, request);      // a PNG or a GIF: it finds out which
 *     panel.add(logo);
 *     logo.start(eventBus, 100);                                   // plays, if it has frames
 *
 *     new PictureViewer(bufferedImage, request).withoutOptions()   // a still picture, no button
 * </pre>
 * It replaced MovingPicturesViewer (2026-11), which played animations only, so a still picture's Options button had
 * to be made and placed by each app. A film player (frames streamed from ffmpeg, play, pause, seek) is meant to be a
 * component of its own that holds one of these, not more of this class.
 */
public class PictureViewer extends ComponentWithFocus<Composite, PictureViewer> implements AutoCloseable {

    /**
     * Passes the Options dialog's "settings changed" events on to the dialog's own handlers. The dialog is shown over
     * the app's screen, but its events arrive here, at the picture it changes.
     */
    private final ChainedEventHandler optionsEvents;

    /** Draws the frames, one after another while playing; the picture itself is the first frame. */
    private final ImageAnimatorComponent frames;

    /** The way the picture is drawn: the request the app gave, which the Options dialog changes in place. */
    private final ImageRenderRequest request;

    /** The Options button at the picture's top right; null after withoutOptions(). */
    private Component<?> optionsButton;

    /**
     * Returns a viewer of the picture in bytes, whatever its format: a GIF is read as frames (so an animated one
     * plays once start(..) is called, and a one-frame GIF is a still picture), anything else ImageIO reads (PNG,
     * JPEG, BMP) as a still picture.
     * <pre>
     *     PictureViewer picture = PictureViewer.of(Files.readAllBytes(path), request);
     * </pre>
     *
     * @throws IOException when the bytes are not a picture ImageIO can read (an SVG, a text file)
     */
    public static PictureViewer of(byte[] bytes, ImageRenderRequest request) throws IOException {
        if (bytes.length >= 4 && bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == '8') {
            return new PictureViewer(new AnimatedGifImageIterator(bytes), request);
        }
        BufferedImage picture = ImageIO.read(new ByteArrayInputStream(bytes));
        if (picture == null) {
            throw new IOException("not a picture ImageIO can read (" + bytes.length + " bytes)");
        }
        return new PictureViewer(picture, request);
    }

    /** A still picture, drawn as request says, in its theme's colours, with an Options button. */
    public PictureViewer(BufferedImage picture, ImageRenderRequest request) {
        this((Color) null, new OnePicture(picture), request);
    }

    /** The frames of frames (an animated GIF), in its theme's colours, with an Options button; start(..) plays them. */
    public PictureViewer(ImageIterator frames, ImageRenderRequest request) {
        this((Color) null, frames, request);
    }

    /**
     * The frames of frames in color, drawn as request says, with an Options button at the top right. The first frame
     * shows at once; the rest play once start(..) is called. One frame is a still picture.
     */
    public PictureViewer(Color color, ImageIterator frames, ImageRenderRequest request) {
        super(color, new Composite(color));
        this.request = request;

        optionsEvents = ChainedEventHandler.useChainOfResponsibilityStrategy(this);
        focus().handleEvents(optionsEvents.asConditionalEventHandler());

        this.frames = new ImageAnimatorComponent(color, request, frames, request.getDesiredImgSizeInCharacters());
        getPanel().add(this.frames);

        // a setting changed in the dialog: the frame showing is drawn again at once (a playing picture's next frame
        // would show it anyway; a still picture has no next frame)
        optionsButton = ImageManipulationControls.popupOnClick("Options", request, getPanel(), optionsEvents,
                                                                 (te) -> drawAgain());
        Position topRight = PositionRelativeFactory.fromAlign(VAlign.TOP, Align.RIGHT, getPanel(), optionsButton);
        getPanel().add(topRight, optionsButton);
    }

    /** Takes the Options button away: the picture alone, for a viewer that only shows, or one set up in code. */
    public PictureViewer withoutOptions() {
        if (optionsButton != null) {
            getPanel().remove(optionsButton);
            optionsButton = null;
        }
        return this;
    }

    /**
     * Plays the frames, one each interval milliseconds, on eventBus's idle events. A still picture has nothing to play,
     * so for it this does nothing.
     */
    public PictureViewer start(EventBus eventBus, int interval) {
        if (hasFramesToPlay()) {
            frames.setupTimer(eventBus, interval);
        }
        return this;
    }

    /**
     * Says whether the picture has frames still to play: true for an animation, false for a still picture (and for an
     * animation that has finished).
     */
    public boolean hasFramesToPlay() {
        return frames.canShowNext();
    }

    /** As start(eventBus, interval), with the bus of te. */
    public PictureViewer start(TerminalEvent<?> te, int interval) {
        return start(te.getEventBus(), interval);
    }

    /** Stops playing and lets go of the frames (an animated GIF's file is closed): the viewer is done with. */
    @Override
    public void close() {
        frames.close();
    }

    /**
     * Draws the frame showing again, with the request as it is now: after the Options dialog changed a setting. The
     * request still holds the frame drawn last, so the same picture is drawn the new way. Package-level for its test,
     * which changes the request as the dialog would.
     */
    void drawAgain() {
        try {
            ImageViewerFactory.fromImage(frames.getWrappedComponent(), request);
        } catch (Exception cannotDraw) {
            throw new IllegalStateException("PictureViewer: could not draw the picture again", cannotDraw);
        }
        frames.markAsDirty();
    }

    /**
     * The frames of a still picture: the picture once, then no more. A frame source of one, so that a still picture
     * and an animation are drawn by the same code.
     */
    private static final class OnePicture implements ImageIterator {

        /** The picture, until it has been given out; null after. */
        private BufferedImage picture;

        /** Holds picture, to give out once. */
        OnePicture(BufferedImage picture) {
            this.picture = picture;
        }

        /** Says whether the picture is still to be given out. */
        @Override
        public boolean hasNext() {
            return picture != null;
        }

        /** Returns the picture, the first time; there is nothing after it. */
        @Override
        public BufferedImage next() {
            if (picture == null) {
                throw new NoSuchElementException("a still picture has one frame");
            }
            BufferedImage once = picture;
            picture = null;
            return once;
        }

        /** Nothing to let go of: the picture was given in memory. */
        @Override
        public void close() {
        }
    }
}

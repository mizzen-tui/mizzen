import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.IndexColorModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

import mizzen.components.plot.RenderType;
import mizzen.components.plot.image.ImageViewerFactory;
import mizzen.components.plot.image.ImageViewerFactory.ImageRenderRequest;
import mizzen.components.plot.image.animate.AnimatedGifImageIterator;
import mizzen.core.TextSnapshot;
import mizzen.geom.Dimension;

/**
 * Makes sure a Mizzen app built into a native binary (GraalVM native-image, see native/README.md) can show any picture
 * the same app shows on the JVM.
 * <p/>
 * Why it is needed: a native binary holds only the classes, fields and resources the build could see being used.
 * What the JDK reaches by name at run time (by reflection, from native code through JNI, or as a resource file) is
 * left out unless the build is told about it. Mizzen tells it in reachability-metadata.json in its jar
 * (src/main/resources/META-INF/native-image/io.github.mizzen-tui/mizzen/). That metadata is made by tracing: running
 * the examples on GraalVM's JVM with its agent, which records everything reached by name.
 * <p/>
 * A trace records only what its run reached, and pictures are where that bites. AWT reads each kind of picture into a
 * different raster class (an 8-bit PNG into a ByteInterleavedRaster, a GIF of 16 colours into a BytePackedRaster, a
 * 16-bit PNG into a ShortInterleavedRaster), and each raster's native code looks up that class's fields by name.
 * Mizzen's first traces used 8-bit pictures only, so the binary crashed on the first small GIF:
 * <pre>
 *     java.lang.NoSuchFieldError: sun.awt.image.BytePackedRaster.data
 * </pre>
 * This class makes one picture of each kind ImageIO reads and draws each one the way Mizzen does, so one trace covers
 * them all, and a native binary of this class checks that every one draws. pictures.sh runs both.
 * <p/>
 * Two halves, run apart so the trace holds only what drawing needs, not what writing the pictures needs:
 * <pre>
 *     java -cp mizzen.jar:pictures.jar TracePictures make DIR     on a JVM, no agent: writes the pictures to DIR
 *     java -cp mizzen.jar:pictures.jar TracePictures show DIR     under native-trace, or as the native binary
 * </pre>
 * show prints one line per picture: the raster ImageIO read it into, and "drawn" or what went wrong; it exits 1 if any
 * went wrong.
 */
public class TracePictures {

    private static final int W = 24, H = 12;

    /**
     * Makes or shows the pictures.
     */
    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !(args[0].equals("make") || args[0].equals("show"))) {
            System.err.println("usage: TracePictures make|show DIR");
            System.exit(2);
        }
        File dir = new File(args[1]);
        if (args[0].equals("make")) {
            make(dir);
        } else {
            System.exit(show(dir) ? 0 : 1);
        }
    }

    // ---- show ------------------------------------------------------------------------------------------------------

    /**
     * Draws each picture in the folder as Mizzen does, in each render type; a GIF frame by frame, as it plays.
     * Returns whether every picture was drawn.
     */
    static boolean show(File dir) {
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) {
            System.out.println("no pictures in " + dir);
            return false;
        }
        Arrays.sort(files);
        boolean all = true;
        for (File file : files) {
            String result;
            try {
                result = showOne(file);
            } catch (Throwable wrong) {
                all = false;
                result = "FAILED: " + wrong;
            }
            System.out.printf("%-26s %s%n", file.getName(), result);
        }
        return all;
    }

    /**
     * Draws one picture, and plays it first if it is a GIF. Returns the raster ImageIO read it into, and "drawn".
     * <p/>
     * A method of its own, not inlined in show's try: GraalVM 25.0.5's compiler fails ("Must not have guards attached
     * to exception object node") on a catch of Throwable around this much code.
     */
    static String showOne(File file) throws Exception {
        boolean played = false;
        if (file.getName().endsWith(".gif")) {
            AnimatedGifImageIterator movie = new AnimatedGifImageIterator(file.getPath());
            try {
                for (int frames = 0; movie.hasNext() && frames < 10; frames++) {
                    draw(movie.next());
                    played = true;
                }
            } finally {
                movie.close();
            }
        }
        BufferedImage image = ImageIO.read(file);
        if (image == null) {
            throw new IOException("ImageIO has no reader for it");
        }
        draw(image);
        return String.format("%-26s drawn%s", image.getRaster().getClass().getSimpleName(), played ? ", and played" : "");
    }

    /**
     * Draws a picture in each render type and colour map, at a size that scales it down.
     */
    static void draw(BufferedImage image) throws Exception {
        for (RenderType type : RenderType.values()) {
            ImageRenderRequest request = new ImageRenderRequest();
            request.setImageToView(image);
            request.setImageRenderType(type);
            request.setDesiredImgSizeInCharacters(new Dimension.Simple(5, 10));
            request.setToPlotOrNot(ImageViewerFactory.PLOT_ALWAYS);
            request.setColorMap(type == RenderType.ASCII ? ImageViewerFactory.rgbColorMapRCol : ImageViewerFactory.rgbColorMapDIRECT);
            new TextSnapshot(5, 10).render(ImageViewerFactory.fromImage(request));
        }
    }

    // ---- make ------------------------------------------------------------------------------------------------------

    /**
     * Writes one picture of each kind: palettes of 1, 2, 4 and 8 bits; grey and colour at 8 and 16 bits, with and
     * without alpha; a JPEG and a PNG with a colour profile of their own (as cameras and phones write them, drawn through
 * AWT's colour management); and each format ImageIO reads (GIF, PNG, JPEG, BMP, TIFF, WBMP).
     */
    static void make(File dir) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("can't make " + dir);
        }
        for (int bits : new int[] { 1, 2, 4, 8 }) {
            BufferedImage indexed = indexed(bits);
            write(indexed, "gif", new File(dir, "gif-palette-" + bits + "bit.gif"));
            write(indexed, "png", new File(dir, "png-palette-" + bits + "bit.png"));
        }
        animatedGif(new File(dir, "gif-animated-4bit.gif"));
        for (int bits : new int[] { 1, 2, 4 }) {
            write(packedGrey(bits), "png", new File(dir, "png-grey-" + bits + "bit.png"));
        }
        write(painted(BufferedImage.TYPE_BYTE_GRAY), "png", new File(dir, "png-grey-8bit.png"));
        write(painted(BufferedImage.TYPE_USHORT_GRAY), "png", new File(dir, "png-grey-16bit.png"));
        write(painted(BufferedImage.TYPE_3BYTE_BGR), "png", new File(dir, "png-rgb-8bit.png"));
        write(painted(BufferedImage.TYPE_INT_ARGB), "png", new File(dir, "png-rgba-8bit.png"));
        write(sixteenBits(ColorSpace.CS_sRGB, false), "png", new File(dir, "png-rgb-16bit.png"));
        write(sixteenBits(ColorSpace.CS_sRGB, true), "png", new File(dir, "png-rgba-16bit.png"));
        write(sixteenBits(ColorSpace.CS_GRAY, true), "png", new File(dir, "png-greyalpha-16bit.png"));
        write(eightBits(ColorSpace.CS_GRAY, true), "png", new File(dir, "png-greyalpha-8bit.png"));
        write(painted(BufferedImage.TYPE_3BYTE_BGR), "jpg", new File(dir, "jpeg-rgb.jpg"));
        write(painted(BufferedImage.TYPE_BYTE_GRAY), "jpg", new File(dir, "jpeg-grey.jpg"));
        withProfile(painted(BufferedImage.TYPE_3BYTE_BGR), "jpg", new File(dir, "jpeg-icc-profile.jpg"));
        withProfile(painted(BufferedImage.TYPE_3BYTE_BGR), "png", new File(dir, "png-icc-profile.png"));
        write(indexed(1), "bmp", new File(dir, "bmp-palette-1bit.bmp"));
        write(indexed(4), "bmp", new File(dir, "bmp-palette-4bit.bmp"));
        write(indexed(8), "bmp", new File(dir, "bmp-palette-8bit.bmp"));
        write(painted(BufferedImage.TYPE_USHORT_565_RGB), "bmp", new File(dir, "bmp-565-16bit.bmp"));
        write(painted(BufferedImage.TYPE_USHORT_555_RGB), "bmp", new File(dir, "bmp-555-16bit.bmp"));
        write(painted(BufferedImage.TYPE_3BYTE_BGR), "bmp", new File(dir, "bmp-rgb-24bit.bmp"));
        write(painted(BufferedImage.TYPE_INT_RGB), "bmp", new File(dir, "bmp-rgb-32bit.bmp"));
        write(painted(BufferedImage.TYPE_3BYTE_BGR), "tiff", new File(dir, "tiff-rgb-8bit.tiff"));
        write(painted(BufferedImage.TYPE_INT_ARGB), "tiff", new File(dir, "tiff-rgba-8bit.tiff"));
        write(sixteenBits(ColorSpace.CS_sRGB, false), "tiff", new File(dir, "tiff-rgb-16bit.tiff"));
        write(painted(BufferedImage.TYPE_USHORT_GRAY), "tiff", new File(dir, "tiff-grey-16bit.tiff"));
        write(indexed(4), "tiff", new File(dir, "tiff-palette-4bit.tiff"));
        write(indexed(1), "wbmp", new File(dir, "wbmp-1bit.wbmp"));
    }

    /**
     * Writes a picture, failing if ImageIO can't write that kind in that format.
     */
    static void write(BufferedImage image, String format, File file) throws IOException {
        if (!ImageIO.write(image, format, file)) {
            throw new IOException("ImageIO can't write " + file.getName());
        }
    }

    /**
     * Writes a JPEG or PNG with a colour profile of its own (linear RGB, not sRGB), as a camera writes Adobe RGB or a
     * phone Display P3. ImageIO's writers don't embed one, so it is put in by hand: in a JPEG an APP2 "ICC_PROFILE"
     * marker after the start, in a PNG an iCCP chunk after the header.
     */
    static void withProfile(BufferedImage image, String format, File file) throws IOException {
        ByteArrayOutputStream written = new ByteArrayOutputStream();
        if (!ImageIO.write(image, format, written)) {
            throw new IOException("ImageIO can't write " + file.getName());
        }
        byte[] picture = written.toByteArray();
        byte[] profile = ICC_Profile.getInstance(ColorSpace.CS_LINEAR_RGB).getData();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(out);
        if (format.equals("jpg")) {
            byte[] name = "ICC_PROFILE\0".getBytes(StandardCharsets.US_ASCII);
            out.write(picture, 0, 2);                              // the start of image
            data.writeShort(0xFFE2);
            data.writeShort(2 + name.length + 2 + profile.length);
            data.write(name);
            data.write(1);                                         // this marker's number, of how many
            data.write(1);
            data.write(profile);
            out.write(picture, 2, picture.length - 2);
        } else {
            int afterHeader = 8 + 4 + 4 + 13 + 4;                  // the signature, then IHDR: length, type, 13 bytes, crc
            ByteArrayOutputStream chunk = new ByteArrayOutputStream();
            chunk.write("iCCPlinear\0\0".getBytes(StandardCharsets.US_ASCII));    // type, name, compression 0
            DeflaterOutputStream deflated = new DeflaterOutputStream(chunk);
            deflated.write(profile);
            deflated.finish();
            byte[] typeAndData = chunk.toByteArray();
            CRC32 crc = new CRC32();
            crc.update(typeAndData);
            out.write(picture, 0, afterHeader);
            data.writeInt(typeAndData.length - 4);
            data.write(typeAndData);
            data.writeInt((int) crc.getValue());
            out.write(picture, afterHeader, picture.length - afterHeader);
        }
        data.flush();
        Files.write(file.toPath(), out.toByteArray());
    }

    /**
     * Returns a picture with a palette of 2^bits colours, in stripes of each: packed into bytes below 8 bits.
     */
    static BufferedImage indexed(int bits) {
        int colours = 1 << bits;
        byte[] r = new byte[colours], g = new byte[colours], b = new byte[colours];
        for (int i = 0; i < colours; i++) {
            Color c = Color.getHSBColor(i / (float) colours, 0.8f, 0.4f + 0.6f * (i % 2));
            r[i] = (byte) c.getRed();
            g[i] = (byte) c.getGreen();
            b[i] = (byte) c.getBlue();
        }
        IndexColorModel palette = new IndexColorModel(bits, colours, r, g, b);
        BufferedImage image = new BufferedImage(W, H, bits == 8 ? BufferedImage.TYPE_BYTE_INDEXED : BufferedImage.TYPE_BYTE_BINARY, palette);
        WritableRaster raster = image.getRaster();
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                raster.setSample(x, y, 0, (x + y) % colours);
            }
        }
        return image;
    }

    /**
     * Returns a grey picture of 1, 2 or 4 bits a pixel (a grey ramp as its palette, which PNG writes as grey).
     */
    static BufferedImage packedGrey(int bits) {
        int levels = 1 << bits;
        byte[] grey = new byte[levels];
        for (int i = 0; i < levels; i++) {
            grey[i] = (byte) (i * 255 / (levels - 1));
        }
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_BYTE_BINARY, new IndexColorModel(bits, levels, grey, grey, grey));
        WritableRaster raster = image.getRaster();
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                raster.setSample(x, y, 0, x % levels);
            }
        }
        return image;
    }

    /**
     * Returns a picture of one of BufferedImage's types with a few shapes painted on it, half see-through where the
     * type has alpha.
     */
    static BufferedImage painted(int type) {
        BufferedImage image = new BufferedImage(W, H, type);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(30, 120, 200, 200));
        g.fillRect(0, 0, W / 2, H);
        g.setColor(new Color(230, 180, 40, 255));
        g.fillOval(W / 3, 1, W / 2, H - 2);
        g.dispose();
        return image;
    }

    /**
     * Returns a 16-bit picture: grey or RGB, with or without alpha.
     */
    static BufferedImage sixteenBits(int colorSpace, boolean alpha) {
        return components(colorSpace, alpha, DataBuffer.TYPE_USHORT, 65535);
    }

    /**
     * Returns an 8-bit picture: grey or RGB, with or without alpha.
     */
    static BufferedImage eightBits(int colorSpace, boolean alpha) {
        return components(colorSpace, alpha, DataBuffer.TYPE_BYTE, 255);
    }

    /**
     * Returns a picture with a component colour model of this colour space and sample type, filled with a gradient.
     */
    static BufferedImage components(int colorSpace, boolean alpha, int dataType, int max) {
        ColorSpace space = ColorSpace.getInstance(colorSpace);
        int bands = space.getNumComponents() + (alpha ? 1 : 0);
        ComponentColorModel model = new ComponentColorModel(space, alpha, false,
                alpha ? Transparency.TRANSLUCENT : Transparency.OPAQUE, dataType);
        WritableRaster raster = Raster.createInterleavedRaster(dataType, W, H, bands, null);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                for (int band = 0; band < bands; band++) {
                    raster.setSample(x, y, band, (x * max / (W - 1) + band * max / 3) % (max + 1));
                }
            }
        }
        return new BufferedImage(model, raster, false, null);
    }

    /**
     * Writes a GIF of three 4-bit frames, the palette shifted in each, as an animation.
     */
    static void animatedGif(File file) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        file.delete();
        ImageOutputStream out = ImageIO.createImageOutputStream(file);
        try {
            writer.setOutput(out);
            writer.prepareWriteSequence(null);
            for (int frame = 0; frame < 3; frame++) {
                BufferedImage image = indexed(4);
                WritableRaster raster = image.getRaster();
                for (int y = 0; y < H; y++) {
                    for (int x = 0; x < W; x++) {
                        raster.setSample(x, y, 0, (x + y + frame * 3) % 16);
                    }
                }
                IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), null);
                String format = metadata.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree(format);
                IIOMetadataNode control = new IIOMetadataNode("GraphicControlExtension");
                control.setAttribute("disposalMethod", "none");
                control.setAttribute("userInputFlag", "FALSE");
                control.setAttribute("transparentColorFlag", "FALSE");
                control.setAttribute("delayTime", "10");
                control.setAttribute("transparentColorIndex", "0");
                root.appendChild(control);
                metadata.setFromTree(format, root);
                writer.writeToSequence(new IIOImage(image, null, metadata), null);
            }
            writer.endWriteSequence();
        } finally {
            out.close();
            writer.dispose();
        }
    }
}

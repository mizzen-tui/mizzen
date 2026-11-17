package mizzen.components.plot.image;

import junit.framework.TestCase;
import mizzen.components.plot.image.ImageViewerFactory.RGBToAnsiColorControlCode;
import mizzen.controlcodes.color.Colors;

/** enhanced colours: more saturated and brighter, the hue kept; 0 leaves the map as it is */
public class EnhanceTest extends TestCase {

    private int[] seen;

    private final RGBToAnsiColorControlCode recording = (r, g, b) -> {
        seen = new int[] { r, g, b };
        return Colors.RCol;
    };

    public void testZeroIsTheMapItself() {
        assertSame(recording, ImageViewerFactory.enhanced(recording, 0));
    }

    public void testAColourGetsMoreVivid() {
        ImageViewerFactory.enhanced(recording, 50).toControlCode(100, 80, 60);     // a dull brown
        float[] before = java.awt.Color.RGBtoHSB(100, 80, 60, null);
        float[] after = java.awt.Color.RGBtoHSB(seen[0], seen[1], seen[2], null);
        assertEquals("the same hue", before[0], after[0], 0.02f);
        assertTrue("more saturated", after[1] > before[1] * 1.4f);
        assertTrue("brighter", after[2] > before[2] * 1.4f);
    }

    public void testNothingGoesPastFull() {
        ImageViewerFactory.enhanced(recording, 100).toControlCode(250, 250, 250);
        assertEquals(255, Math.max(seen[0], Math.max(seen[1], seen[2])));
    }

    public void testTheRequestCarriesItAndDrawsWithIt() {
        ImageViewerFactory.ImageRenderRequest rqst = new ImageViewerFactory.ImageRenderRequest().setColorMap(recording);
        assertSame(recording, rqst.getColorMapToDraw());
        rqst.setEnhance(150);
        assertEquals("at most 100", 100, rqst.getEnhance());
        assertNotSame(recording, rqst.getColorMapToDraw());
        ImageViewerFactory.ImageRenderRequest copy = new ImageViewerFactory.ImageRenderRequest().copyFrom(rqst);
        assertEquals(100, copy.getEnhance());
        assertTrue("the same request, enhance included", copy.isSameRequest(rqst));
        assertFalse("another enhance: another request", copy.setEnhance(10).isSameRequest(rqst));
    }
}

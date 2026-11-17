package mizzen.components.plot.shape;

import java.util.HashSet;
import java.util.Set;

import mizzen.components.plot.PointPlotter;
import mizzen.geom.Rectangle;
import junit.framework.TestCase;

/**
 * Circles and ellipses scan only what the plotter can show (its clip): the same points inside it as with no clip, and a
 * circle far bigger than the plot costs the plot's points, not its own - it used to scan (2r+1)^2 points, for ever on a
 * view zoomed far in.
 */
public class ClippedAlgorithmsTest extends TestCase {

    /** keeps every point plotted, and counts them; clip: what it says it can show (null: everything) */
    static class Recording implements PointPlotter {
        final Set<String> points = new HashSet<String>();
        long plotted;
        final Rectangle clip;

        Recording(Rectangle clip) {
            this.clip = clip;
        }

        public void plot(float x, float y) {
            plotted++;
            points.add(Math.round(x) + "," + Math.round(y));
        }

        public mizzen.controlcodes.color.Color setNextPlotColor(mizzen.controlcodes.color.Color color) {
            return null;
        }

        public void clearPlots() {
        }

        @Override
        public Rectangle clip() {
            return clip;
        }
    }

    public void testInsideTheClipTheSamePoints() {
        Recording unclipped = new Recording(null), clipped = new Recording(new Rectangle.Simple(0, 0, 100, 100));
        new CircleAlgorithm(true).draw(50, 50, 20, unclipped);
        new CircleAlgorithm(true).draw(50, 50, 20, clipped);
        assertEquals(unclipped.points, clipped.points);
        Recording ellipse = new Recording(null), ellipseClipped = new Recording(new Rectangle.Simple(0, 0, 100, 100));
        new EllipseAlgorithm().draw(50, 50, 40, 20, ellipse);
        new EllipseAlgorithm().draw(50, 50, 40, 20, ellipseClipped);
        assertEquals(ellipse.points, ellipseClipped.points);
    }

    public void testAHugeCircleCostsOnlyTheClip() {
        Recording clipped = new Recording(new Rectangle.Simple(0, 0, 40, 80));          // 40 rows, 80 columns
        new CircleAlgorithm(true).draw(0, 0, 5_000_000, clipped);                       // filled: covers all of it
        assertEquals(40 * 80, clipped.plotted);
    }

    public void testOnlyThePartInsideShows() {
        Recording clipped = new Recording(new Rectangle.Simple(0, 0, 10, 10));
        new CircleAlgorithm(true).draw(0, 0, 3, clipped);                               // a quarter of it inside
        for (String point : clipped.points) {
            String[] xy = point.split(",");
            assertTrue(point, Integer.parseInt(xy[0]) >= 0 && Integer.parseInt(xy[1]) >= 0);
        }
    }
}

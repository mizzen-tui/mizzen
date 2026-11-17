package mizzen.components.plot.shape;

import java.util.Objects;

import mizzen.components.plot.PointPlotter;
import mizzen.components.plot.shape.CircleAlgorithm.CirclePlotCondition;
import mizzen.components.plot.shape.Ellipse.DrawEllipseAlgorithm;
import mizzen.geom.Rectangle;

/**
 * Doesn't work yet.  sigh ..
 *
 */
public class EllipseAlgorithm implements DrawEllipseAlgorithm {

    
    @FunctionalInterface
    static interface EllipsePlotCondition {
        boolean test(int x, int y, double radius, double distance, int midX, int midY);
        
        default CirclePlotCondition and(CirclePlotCondition other) {
            Objects.requireNonNull(other);
            return (int x, int y, double radius, double distance, int midX, int midY) -> {
                return test(x, y, radius, distance, midX, midY) && 
                       other.test(x, y, radius, distance, midX, midY);
                };
        }        
    }

    public void draw(float x, float y, float width, float height, PointPlotter plot) {
        double a = width / 2d;
        double b = height / 2d;
        double c = Math.sqrt(Math.abs(Math.pow(a, 2) - Math.pow(b, 2)));
        double f1x = x - c;
        double f1y = y;
        double f2x = x + c;
        double f2y = y;
        // the box around it - only the part the plotter can show (its clip), as CircleAlgorithm: a huge ellipse costs
        // the plot's dots, not its own
        long fromX = (long) (x - a), toX = (long) Math.floor(x + a);
        long fromY = (long) (y - b), toY = (long) Math.floor(y + b);
        Rectangle clip = plot.clip();
        if (clip != null) {
            fromX = Math.max(fromX, clip.getCol());
            toX = Math.min(toX, (long) clip.getCol() + clip.getWidth() - 1);
            fromY = Math.max(fromY, clip.getRow());
            toY = Math.min(toY, (long) clip.getRow() + clip.getHeight() - 1);
        }
        for (long x1 = fromX; x1 <= toX; x1++) {
            for (long y1 = fromY; y1 <= toY; y1++) {
                double d1 = Math.sqrt(Math.pow(f1x - x1, 2) + Math.pow(f1y - y1, 2));
                double d2 = Math.sqrt(Math.pow(f2x - x1, 2) + Math.pow(f2y - y1, 2));
                if (compare(d1 + d2, 2 * a, 0.5d) == 0)
                    plot.plot(x1, y1);
            }
        }

    }

    protected int compare(double d1, double d2, double precision) {
        double diff = d1 - d2;
        if (Math.abs(diff) < precision)
            return 0;
        if (diff < 0d)
            return -1;
        else
            return 1;
    }

}

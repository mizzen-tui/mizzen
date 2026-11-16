package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;
import java.util.function.ToDoubleFunction;

/**
 * Pulls each node toward a circle around x, y - toward or away from the centre, never around it - as d3's
 * forceRadial does. The radius is the node's own, so neighbours can go on one ring and the centre stay at 0.
 * <pre>
 *     new RadialForce(0, 0, (node) -> node == hub ? 0 : 20)
 * </pre>
 * A radius of NaN leaves that node alone. Strength is the part of the way it goes each tick (at full heat).
 */
public class RadialForce implements Force {

    private final double x;
    private final double y;
    private final ToDoubleFunction<SimNode> radius;
    private double strength = 0.1;
    private List<SimNode> nodes;

    public RadialForce(double x, double y, ToDoubleFunction<SimNode> radius) {
        this.x = x;
        this.y = y;
        this.radius = radius;
    }

    public RadialForce strength(double strength) {
        this.strength = strength;
        return this;
    }

    @Override
    public void init(List<SimNode> nodes, Random random) {
        this.nodes = nodes;
    }

    @Override
    public void apply(double alpha) {
        for (SimNode node : nodes) {
            double wanted = radius.applyAsDouble(node);
            if (Double.isNaN(wanted)) {
                continue;
            }
            double dx = node.x - x;
            double dy = node.y - y;
            if (dx == 0 && dy == 0) {
                dx = 1e-6;
            }
            double r = Math.sqrt(dx * dx + dy * dy);
            double k = (wanted - r) * strength * alpha / r;
            node.vx += dx * k;
            node.vy += dy * k;
        }
    }
}

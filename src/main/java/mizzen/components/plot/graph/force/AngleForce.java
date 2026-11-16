package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;
import java.util.function.ToDoubleFunction;

/**
 * Turns each node around x, y toward its own angle - along the circle it is on, never toward or away from the
 * centre. With RadialForce it puts nodes in sectors: the ring from RadialForce, the place on it from this.
 * <pre>
 *     // a device's neighbours by group: each group's wedge centred on its own angle
 *     new AngleForce(0, 0, (node) -> angleOf(groupOf(node)))
 * </pre>
 * Angles in radians, as Math.atan2 gives them in the caller's own units (counter-clockwise from x with y up). An
 * angle of NaN leaves that node alone. It takes the short way round. (Not in d3: ours, for a view that groups a
 * node's neighbours by what they are.)
 */
public class AngleForce implements Force {

    private final double x;
    private final double y;
    private final ToDoubleFunction<SimNode> angle;
    private double strength = 0.1;
    private List<SimNode> nodes;

    public AngleForce(double x, double y, ToDoubleFunction<SimNode> angle) {
        this.x = x;
        this.y = y;
        this.angle = angle;
    }

    /** the part of the way round it goes each tick (at full heat) */
    public AngleForce strength(double strength) {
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
            double wanted = angle.applyAsDouble(node);
            if (Double.isNaN(wanted)) {
                continue;
            }
            double dx = node.x - x;
            double dy = node.y - y;
            if (dx == 0 && dy == 0) {
                continue;                                     // at the centre: no way round
            }
            double turn = wanted - Math.atan2(dy, dx);
            turn = Math.atan2(Math.sin(turn), Math.cos(turn));  // the short way: -pi .. pi
            double k = turn * strength * alpha;               // (-dy, dx) is as long as the radius: an arc of r * turn
            node.vx += -dy * k;
            node.vy += dx * k;
        }
    }
}

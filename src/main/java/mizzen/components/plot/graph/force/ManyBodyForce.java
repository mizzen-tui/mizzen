package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;

/**
 * Every node pushes every other away (or, with a positive strength, pulls it), weaker with distance, as d3's
 * forceManyBody does: what spreads a graph out so its nodes don't bunch.
 * <pre>
 *     new ManyBodyForce()                      // strength -30
 *     new ManyBodyForce().strength(-80)        // spread wider
 * </pre>
 * Each pair is worked out directly, so the cost grows with the square of the nodes: fine for the few dozen a
 * terminal can show (d3 uses a quadtree for thousands; one can come here if it is ever needed). distanceMin keeps
 * two nodes very close from flinging each other off.
 */
public class ManyBodyForce implements Force {

    private double strength = -30;
    private double distanceMin = 1;
    private double distanceMax = Double.POSITIVE_INFINITY;
    private List<SimNode> nodes;
    private Random random = new Random(1);

    public ManyBodyForce strength(double strength) {
        this.strength = strength;
        return this;
    }

    public ManyBodyForce distanceMin(double distanceMin) {
        this.distanceMin = distanceMin;
        return this;
    }

    /** beyond this, nodes don't affect each other */
    public ManyBodyForce distanceMax(double distanceMax) {
        this.distanceMax = distanceMax;
        return this;
    }

    @Override
    public void init(List<SimNode> nodes, Random random) {
        this.nodes = nodes;
        this.random = random;
    }

    @Override
    public void apply(double alpha) {
        double min2 = distanceMin * distanceMin;
        double max2 = distanceMax * distanceMax;
        for (SimNode node : nodes) {
            for (SimNode other : nodes) {
                if (other == node) {
                    continue;
                }
                double x = other.x - node.x;
                double y = other.y - node.y;
                if (x == 0) {
                    x = Simulation.jiggle(random);
                }
                if (y == 0) {
                    y = Simulation.jiggle(random);
                }
                double l = x * x + y * y;
                if (l >= max2) {
                    continue;
                }
                if (l < min2) {
                    l = Math.sqrt(min2 * l);
                }
                double w = strength * alpha / l;
                node.vx += x * w;
                node.vy += y * w;
            }
        }
    }
}

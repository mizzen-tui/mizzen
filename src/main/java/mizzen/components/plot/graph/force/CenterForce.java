package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;

/**
 * Keeps the graph as a whole centred: each tick it slides every node by the same amount, so their middle (the mean
 * of their positions) is at x, y. It changes no node's place relative to another, as d3's forceCenter.
 * <pre>
 *     new CenterForce(0, 0)
 * </pre>
 * Pinned nodes are held where they are pinned, so a graph with one pinned is centred on that one instead: leave
 * this out there.
 */
public class CenterForce implements Force {

    private final double x;
    private final double y;
    private double strength = 1;
    private List<SimNode> nodes;

    public CenterForce(double x, double y) {
        this.x = x;
        this.y = y;
    }

    /** the part of the way to the centre it slides each tick: 1 all of it */
    public CenterForce strength(double strength) {
        this.strength = strength;
        return this;
    }

    @Override
    public void init(List<SimNode> nodes, Random random) {
        this.nodes = nodes;
    }

    @Override
    public void apply(double alpha) {
        if (nodes.isEmpty()) {
            return;
        }
        double sx = 0;
        double sy = 0;
        for (SimNode node : nodes) {
            sx += node.x;
            sy += node.y;
        }
        sx = (sx / nodes.size() - x) * strength;
        sy = (sy / nodes.size() - y) * strength;
        for (SimNode node : nodes) {
            node.x -= sx;
            node.y -= sy;
        }
    }
}

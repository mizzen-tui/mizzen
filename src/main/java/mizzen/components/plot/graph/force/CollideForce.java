package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;

/**
 * Keeps nodes' boxes from overlapping: two that overlap are pushed apart the short way out, across or up and down.
 * Boxes, not circles (d3's forceCollide), because what must not overlap in a terminal is labels - wide and one
 * row high.
 * <pre>
 *     node.size(label.length() * characterWidth, characterHeight);
 *     new CollideForce().padding(characterWidth)        // a space between labels
 * </pre>
 * A pinned node is not pushed: the other goes the whole way. It looks where the nodes are about to be (position
 * plus velocity), as d3 does, so it corrects what the other forces are doing this tick, not the last. Not scaled
 * by heat: an overlap is cleared however cool the simulation is.
 */
public class CollideForce implements Force {

    private double padding = 0;
    private double strength = 0.7;
    private List<SimNode> nodes;
    private Random random = new Random(1);

    /** extra room kept around each box */
    public CollideForce padding(double padding) {
        this.padding = padding;
        return this;
    }

    /** the part of an overlap cleared each tick: 1 all of it (can jitter), lower is smoother */
    public CollideForce strength(double strength) {
        this.strength = strength;
        return this;
    }

    @Override
    public void init(List<SimNode> nodes, Random random) {
        this.nodes = nodes;
        this.random = random;
    }

    @Override
    public void apply(double alpha) {
        for (int i = 0; i < nodes.size(); i++) {
            SimNode a = nodes.get(i);
            for (int j = i + 1; j < nodes.size(); j++) {
                SimNode b = nodes.get(j);
                double dx = (b.x + b.vx) - (a.x + a.vx);
                double dy = (b.y + b.vy) - (a.y + a.vy);
                double overlapX = (a.width + b.width) / 2 + padding - Math.abs(dx);
                double overlapY = (a.height + b.height) / 2 + padding - Math.abs(dy);
                if (overlapX <= 0 || overlapY <= 0) {
                    continue;
                }
                double shareA = a.isPinned() ? 0 : b.isPinned() ? 1 : 0.5;
                double shareB = b.isPinned() ? 0 : a.isPinned() ? 1 : 0.5;
                if (overlapX < overlapY) {
                    double way = dx != 0 ? Math.signum(dx) : Math.signum(Simulation.jiggle(random));
                    double push = overlapX * strength * way;
                    a.vx -= push * shareA;
                    b.vx += push * shareB;
                } else {
                    double way = dy != 0 ? Math.signum(dy) : Math.signum(Simulation.jiggle(random));
                    double push = overlapY * strength * way;
                    a.vy -= push * shareA;
                    b.vy += push * shareB;
                }
            }
        }
    }
}

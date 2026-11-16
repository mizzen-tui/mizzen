package mizzen.components.plot.graph.force;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A force-directed layout that runs a tick at a time, as d3-force does: each tick the forces nudge the nodes'
 * velocities, the velocities decay, and the nodes move. It starts hot (alpha 1) and cools each tick; once alpha is
 * below alphaMin it has settled and a caller can stop ticking.
 * <pre>
 *     Simulation sim = new Simulation(nodes)
 *             .force("links", new LinkForce(links).distance(12))
 *             .force("repel", new ManyBodyForce())
 *             .force("centre", new CenterForce(0, 0));
 *     while (!sim.isSettled()) {
 *         sim.tick();                                   // a view ticks it from a timer and redraws after each
 *     }
 * </pre>
 * Dragging, as in d3: pin the node where the mouse is and keep the simulation warm while the drag lasts, so the
 * others make room; let it cool when the drag ends.
 * <pre>
 *     drag start:  node.pin(x, y); sim.alphaTarget(0.3).reheat();
 *     each drag:   node.pin(x, y);
 *     drag end:    sim.alphaTarget(0); node.unpin();        (or leave it pinned where it was put)
 * </pre>
 * New data reheats it the same way (reheat()): what is already placed stays near where it was.
 * <p/>
 * Plain numbers, no drawing: the caller decides what the units are and draws the nodes where they end up. Ties
 * (two nodes on one spot) are broken by a random number seeded the same each time, so a layout comes out the same
 * on every run.
 */
public class Simulation {

    private List<SimNode> nodes = new ArrayList<SimNode>();
    private final Map<String, Force> forces = new LinkedHashMap<String, Force>();
    private final Random random = new Random(1);

    private double alpha = 1;
    private double alphaMin = 0.001;
    private double alphaDecay = 1 - Math.pow(0.001, 1.0 / 300);    // from 1 to alphaMin in about 300 ticks
    private double alphaTarget = 0;
    private double velocityDecay = 0.4;                             // the part of its speed a node loses each tick

    public Simulation() {
    }

    public Simulation(List<SimNode> nodes) {
        nodes(nodes);
    }

    /** the nodes it moves; those not yet placed go on a spiral around 0, 0. Forces see the new nodes */
    public Simulation nodes(List<SimNode> nodes) {
        this.nodes = new ArrayList<SimNode>(nodes);
        place();
        for (Force force : forces.values()) {
            force.init(this.nodes, random);
        }
        return this;
    }

    public List<SimNode> getNodes() {
        return Collections.unmodifiableList(nodes);
    }

    /** adds a force by name, or replaces the one of that name; null removes it */
    public Simulation force(String name, Force force) {
        if (force == null) {
            forces.remove(name);
        } else {
            forces.put(name, force);
            force.init(nodes, random);
        }
        return this;
    }

    @SuppressWarnings("unchecked")
    public <F extends Force> F getForce(String name) {
        return (F) forces.get(name);
    }

    /** one step: cool a little, let each force nudge the velocities, move the nodes (pinned ones stay put) */
    public Simulation tick() {
        alpha += (alphaTarget - alpha) * alphaDecay;
        for (Force force : forces.values()) {
            force.apply(alpha);
        }
        for (SimNode node : nodes) {
            if (Double.isNaN(node.fx)) {
                node.vx *= 1 - velocityDecay;
                node.x += node.vx;
            } else {
                node.x = node.fx;
                node.vx = 0;
            }
            if (Double.isNaN(node.fy)) {
                node.vy *= 1 - velocityDecay;
                node.y += node.vy;
            } else {
                node.y = node.fy;
                node.vy = 0;
            }
        }
        return this;
    }

    /** ticks until it settles, at most max ticks: a layout worked out before it is shown */
    public Simulation settle(int max) {
        for (int i = 0; i < max && !isSettled(); i++) {
            tick();
        }
        return this;
    }

    /** cool enough to stop ticking: alpha below alphaMin and not being held warm (alphaTarget) */
    public boolean isSettled() {
        return alpha < alphaMin && alphaTarget < alphaMin;
    }

    /** hot again, to move to new data or around a dragged node */
    public Simulation reheat() {
        return reheat(1);
    }

    public Simulation reheat(double alpha) {
        this.alpha = alpha;
        return this;
    }

    public double getAlpha() {
        return alpha;
    }

    /** the heat it cools toward: above 0 it never settles - e.g. 0.3 while a node is dragged */
    public Simulation alphaTarget(double alphaTarget) {
        this.alphaTarget = alphaTarget;
        return this;
    }

    public Simulation alphaMin(double alphaMin) {
        this.alphaMin = alphaMin;
        return this;
    }

    /** how fast it cools: the part of the way to alphaTarget alpha goes each tick */
    public Simulation alphaDecay(double alphaDecay) {
        this.alphaDecay = alphaDecay;
        return this;
    }

    /** the part of its speed a node loses each tick: 0 slides on forever, 1 stops dead */
    public Simulation velocityDecay(double velocityDecay) {
        this.velocityDecay = velocityDecay;
        return this;
    }

    // nodes not yet placed: on a spiral (a sunflower's), 10 apart, around 0, 0 - as d3 does
    private void place() {
        double turn = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < nodes.size(); i++) {
            SimNode node = nodes.get(i);
            if (!node.isPlaced()) {
                double radius = 10 * Math.sqrt(0.5 + i);
                double angle = i * turn;
                node.x = radius * Math.cos(angle);
                node.y = radius * Math.sin(angle);
            }
            if (Double.isNaN(node.vx) || Double.isNaN(node.vy)) {
                node.vx = 0;
                node.vy = 0;
            }
        }
    }

    // a tiny random nudge, for two nodes on one spot (a direction to push them apart)
    static double jiggle(Random random) {
        return (random.nextDouble() - 0.5) * 1e-6;
    }
}

package mizzen.components.plot.graph.force;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Springs along links: each pulls (or pushes) its two nodes toward its distance apart, as d3's forceLink does.
 * <pre>
 *     new LinkForce(links).distance(12)
 * </pre>
 * A link's strength, unless it has its own, is 1 over the link count of the busier of its two nodes, and the pull is
 * shared so that the node with fewer links moves more: a hub with forty links stays put while its leaves come to it.
 * <p/>
 * Its links are fixed when it is made; for other links, make another and put it in the simulation under the same
 * name.
 */
public class LinkForce implements Force {

    private final List<SimLink> links;
    private double distance = 30;
    private Random random = new Random(1);
    private double[] strengths;
    private double[] bias;                              // the target's share of the pull
    private List<SimNode> nodes;
    private boolean checked;

    public LinkForce(List<SimLink> links) {
        this.links = new ArrayList<SimLink>(links);
    }

    /** the distance of links without their own */
    public LinkForce distance(double distance) {
        this.distance = distance;
        return this;
    }

    public List<SimLink> getLinks() {
        return links;
    }

    @Override
    public void init(List<SimNode> nodes, Random random) {
        this.random = random;
        this.nodes = nodes;
        this.checked = false;
        Map<SimNode, Integer> count = new IdentityHashMap<SimNode, Integer>();
        for (SimLink link : links) {
            count.merge(link.source, 1, Integer::sum);
            count.merge(link.target, 1, Integer::sum);
        }
        strengths = new double[links.size()];
        bias = new double[links.size()];
        for (int i = 0; i < links.size(); i++) {
            SimLink link = links.get(i);
            int s = count.get(link.source);
            int t = count.get(link.target);
            strengths[i] = Double.isNaN(link.strength) ? 1.0 / Math.min(s, t) : link.strength;
            bias[i] = (double) s / (s + t);
        }
    }

    @Override
    public void apply(double alpha) {
        if (strengths == null) {
            init(null, random);
        }
        if (!checked) {
            check();
        }
        for (int i = 0; i < links.size(); i++) {
            SimLink link = links.get(i);
            SimNode s = link.source;
            SimNode t = link.target;
            double x = t.x + t.vx - s.x - s.vx;
            double y = t.y + t.vy - s.y - s.vy;
            if (x == 0) {
                x = Simulation.jiggle(random);
            }
            if (y == 0) {
                y = Simulation.jiggle(random);
            }
            double length = Math.sqrt(x * x + y * y);
            double wanted = Double.isNaN(link.distance) ? distance : link.distance;
            double k = (length - wanted) / length * alpha * strengths[i];
            x *= k;
            y *= k;
            double b = bias[i];
            t.vx -= x * b;
            t.vy -= y * b;
            s.vx += x * (1 - b);
            s.vy += y * (1 - b);
        }
    }

    /**
     * A link to a node the simulation doesn't move is a mistake: said on the first tick after the nodes or links
     * change, not as they change - a caller changes both (sim.nodes(...), then a new LinkForce), and in between the
     * old links may name a node just removed.
     */
    private void check() {
        checked = true;
        if (nodes == null) {
            return;
        }
        Map<SimNode, Boolean> moved = new IdentityHashMap<SimNode, Boolean>();
        for (SimNode node : nodes) {
            moved.put(node, true);
        }
        for (SimLink link : links) {
            if (!moved.containsKey(link.source) || !moved.containsKey(link.target)) {
                throw new IllegalArgumentException("a link " + link.source + " - " + link.target
                        + " has a node that is not in the simulation's " + nodes.size() + " nodes");
            }
        }
    }
}

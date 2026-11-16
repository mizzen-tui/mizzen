package mizzen.components.plot.graph.force;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import mizzen.geom.position.Vec2;

/**
 * Springs along links: each pulls (or pushes) its two bodies toward its distance apart, as d3's forceLink does.
 * <pre>
 *     new LinkForce&lt;&gt;(links).distance(12)
 * </pre>
 * A link's strength, unless it has its own, is 1 over the link count of the busier of its two bodies, and the pull is
 * shared so that the body with fewer links moves more: a hub with forty links stays put while its leaves come to it.
 * links(..) changes them in place - new data without a new force.
 */
public class LinkForce<B extends ForceBody> implements Force<B> {

    private List<SimLink<B>> links;
    private float distance = 30;
    private Random random = new Random(1);
    private List<? extends B> bodies;
    private float[] strengths;
    private float[] bias;                               // the target's share of the pull
    private boolean checked;

    public LinkForce(List<SimLink<B>> links) {
        this.links = new ArrayList<SimLink<B>>(links);
    }

    /** the distance of links without their own */
    public LinkForce<B> distance(float distance) {
        this.distance = distance;
        return this;
    }

    /** other links: worked out again at once */
    public LinkForce<B> links(List<SimLink<B>> links) {
        this.links = new ArrayList<SimLink<B>>(links);
        init(bodies, random);
        return this;
    }

    public List<SimLink<B>> getLinks() {
        return links;
    }

    @Override
    public void init(List<? extends B> bodies, Random random) {
        this.random = random;
        this.bodies = bodies;
        this.checked = false;
        Map<ForceBody, Integer> count = new IdentityHashMap<ForceBody, Integer>();
        for (SimLink<B> link : links) {
            count.merge(link.source, 1, Integer::sum);
            count.merge(link.target, 1, Integer::sum);
        }
        strengths = new float[links.size()];
        bias = new float[links.size()];
        for (int i = 0; i < links.size(); i++) {
            SimLink<B> link = links.get(i);
            int s = count.get(link.source);
            int t = count.get(link.target);
            strengths[i] = Float.isNaN(link.strength) ? 1f / Math.min(s, t) : link.strength;
            bias[i] = (float) s / (s + t);
        }
    }

    @Override
    public void apply(float alpha) {
        if (strengths == null) {
            init(bodies, random);
        }
        if (!checked) {
            check();
        }
        for (int i = 0; i < links.size(); i++) {
            SimLink<B> link = links.get(i);
            B s = link.source;
            B t = link.target;
            // where each is about to be (its velocity added): the spring corrects what the other forces are doing
            Vec2<?> between = t.where().offsetAdd(t.getVelocity()).sub(s.where().offsetAdd(s.getVelocity()));
            float length = between.magnitude();
            if (length == 0) {
                between = Vec2.xy(Simulation.jiggle(random), Simulation.jiggle(random));
                length = between.magnitude();
            }
            float wanted = Float.isNaN(link.distance) ? distance : link.distance;
            Vec2<?> pull = between.mul((length - wanted) / length * alpha * strengths[i]);
            t.setVelocity(t.getVelocity().sub(pull.mul(bias[i])));
            s.setVelocity(s.getVelocity().offsetAdd(pull.mul(1 - bias[i])));
        }
    }

    /**
     * A link to a body the simulation doesn't move is a mistake: said on the first tick after the bodies or links
     * change, not as they change - a caller changes both (sim.bodies(..), then links(..)), and in between the old links
     * may name a body just removed.
     */
    private void check() {
        checked = true;
        if (bodies == null) {
            return;
        }
        Map<ForceBody, Boolean> moved = new IdentityHashMap<ForceBody, Boolean>();
        for (ForceBody body : bodies) {
            moved.put(body, true);
        }
        for (SimLink<B> link : links) {
            if (!moved.containsKey(link.source) || !moved.containsKey(link.target)) {
                throw new IllegalArgumentException("a link " + link.source + " - " + link.target
                        + " has a body that is not in the simulation's " + bodies.size() + " bodies");
            }
        }
    }
}

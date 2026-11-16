package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;

import mizzen.geom.position.Vec2;

/**
 * Every body pushes every other away (or, with a positive strength, pulls it), weaker with distance, as d3's
 * forceManyBody does: what spreads a graph out so its bodies don't bunch.
 * <pre>
 *     new ManyBodyForce()                      // strength -30
 *     new ManyBodyForce().strength(-80)        // spread wider
 * </pre>
 * Each pair is worked out directly, so the cost grows with the square of the bodies: fine for the few dozen a
 * terminal can show (d3 uses a quadtree for thousands). distanceMin keeps two bodies very close from flinging each
 * other off.
 */
public class ManyBodyForce implements Force<ForceBody> {

    private float strength = -30;
    private float distanceMin = 1;
    private float distanceMax = Float.POSITIVE_INFINITY;
    private List<? extends ForceBody> bodies;
    private Random random = new Random(1);

    public ManyBodyForce strength(float strength) {
        this.strength = strength;
        return this;
    }

    public ManyBodyForce distanceMin(float distanceMin) {
        this.distanceMin = distanceMin;
        return this;
    }

    /** beyond this, bodies don't affect each other */
    public ManyBodyForce distanceMax(float distanceMax) {
        this.distanceMax = distanceMax;
        return this;
    }

    @Override
    public void init(List<? extends ForceBody> bodies, Random random) {
        this.bodies = bodies;
        this.random = random;
    }

    @Override
    public void apply(float alpha) {
        float min2 = distanceMin * distanceMin;
        float max2 = distanceMax * distanceMax;
        for (ForceBody body : bodies) {
            Vec2<?> push = Vec2.xy(0, 0);
            for (ForceBody other : bodies) {
                if (other == body) {
                    continue;
                }
                Vec2<?> towards = other.where().sub(body.where());
                if (towards.getX() == 0 && towards.getY() == 0) {
                    towards = Vec2.xy(Simulation.jiggle(random), Simulation.jiggle(random));
                }
                float l = towards.lengthSquared();
                if (l >= max2) {
                    continue;
                }
                if (l < min2) {
                    l = (float) Math.sqrt(min2 * l);
                }
                push = push.offsetAdd(towards.mul(strength * alpha / l));
            }
            body.setVelocity(body.getVelocity().offsetAdd(push));
        }
    }
}

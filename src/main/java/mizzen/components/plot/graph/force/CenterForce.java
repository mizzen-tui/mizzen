package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;

import mizzen.geom.position.Vec2;

/**
 * Keeps the graph as a whole centred: each tick it slides every body by the same amount, so their middle (the mean of
 * their positions) is at the centre. It changes no body's place relative to another, as d3's forceCenter.
 * <pre>
 *     new CenterForce(Vec2.xy(0, 0))
 * </pre>
 * Held bodies are put back where they are held, so a graph with one held is centred on that one instead: leave this
 * out there.
 */
public class CenterForce implements Force<ForceBody> {

    private final Vec2<?> centre;
    private float strength = 1;
    private List<? extends ForceBody> bodies;

    public CenterForce(Vec2<?> centre) {
        this.centre = centre;
    }

    /** the part of the way to the centre it slides each tick: 1 all of it */
    public CenterForce strength(float strength) {
        this.strength = strength;
        return this;
    }

    @Override
    public void init(List<? extends ForceBody> bodies, Random random) {
        this.bodies = bodies;
    }

    @Override
    public void apply(float alpha) {
        if (bodies.isEmpty()) {
            return;
        }
        Vec2<?> sum = Vec2.xy(0, 0);
        for (ForceBody body : bodies) {
            sum = sum.offsetAdd(body.where());
        }
        Vec2<?> shift = sum.mul(1f / bodies.size()).sub(centre).mul(strength);
        for (ForceBody body : bodies) {
            body.putAt(body.where().sub(shift));
        }
    }
}

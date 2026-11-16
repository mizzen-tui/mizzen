package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;

import mizzen.geom.position.Vec2;

/**
 * Keeps the graph centred: each tick it slides the free bodies by the same amount, so their middle (the mean of their
 * positions) is at the centre. It changes no free body's place relative to another, as d3's forceCenter.
 * <pre>
 *     new CenterForce(Vec2.xy(0, 0))
 * </pre>
 * Held bodies (getPinnedAt) are left out - neither counted nor moved. d3 counts them, which with one held off to a side
 * (a node the user dropped there) shifts every other body away from it, tick after tick: the graph drifts off.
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
        Vec2<?> sum = Vec2.xy(0, 0);
        int free = 0;
        for (ForceBody body : bodies) {
            if (!body.isPinned()) {
                sum = sum.offsetAdd(body.where());
                free++;
            }
        }
        if (free == 0) {
            return;
        }
        Vec2<?> shift = sum.mul(1f / free).sub(centre).mul(strength);
        for (ForceBody body : bodies) {
            if (!body.isPinned()) {
                body.putAt(body.where().sub(shift));
            }
        }
    }
}

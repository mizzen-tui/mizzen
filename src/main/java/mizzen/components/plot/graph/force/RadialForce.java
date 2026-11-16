package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;
import java.util.function.ToDoubleFunction;

import mizzen.geom.position.Vec2;

/**
 * Pulls each body toward a circle round a centre - toward or away from the centre, never round it - as d3's
 * forceRadial does. The radius is the body's own, so neighbours can go on one ring and the centre stay at 0.
 * <pre>
 *     new RadialForce&lt;ForceBody.Simple&lt;Device&gt;&gt;(Vec2.xy(0, 0), (b) -&gt; b.getData() == hub ? Double.NaN : 20)
 * </pre>
 * A radius of NaN leaves that body alone. Strength is the part of the way it goes each tick (at full heat).
 */
public class RadialForce<B extends ForceBody> implements Force<B> {

    private final Vec2<?> centre;
    private final ToDoubleFunction<? super B> radius;
    private float strength = 0.1f;
    private List<? extends B> bodies;

    public RadialForce(Vec2<?> centre, ToDoubleFunction<? super B> radius) {
        this.centre = centre;
        this.radius = radius;
    }

    public RadialForce<B> strength(float strength) {
        this.strength = strength;
        return this;
    }

    @Override
    public void init(List<? extends B> bodies, Random random) {
        this.bodies = bodies;
    }

    @Override
    public void apply(float alpha) {
        for (B body : bodies) {
            double wanted = radius.applyAsDouble(body);
            if (Double.isNaN(wanted)) {
                continue;
            }
            Vec2<?> out = body.where().sub(centre);
            if (out.getX() == 0 && out.getY() == 0) {
                out = Vec2.xy(1e-6f, 0);
            }
            float r = out.magnitude();
            float k = (float) (wanted - r) * strength * alpha / r;
            body.setVelocity(body.getVelocity().offsetAdd(out.mul(k)));
        }
    }
}

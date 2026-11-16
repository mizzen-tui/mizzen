package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;
import java.util.function.ToDoubleFunction;

import mizzen.geom.position.Vec2;

/**
 * Turns each body round a centre toward its own angle - along the circle it is on, never toward or away from the
 * centre. With RadialForce it puts bodies in sectors: the ring from RadialForce, the place on it from this.
 * <pre>
 *     // a device's neighbours by rack: each rack's wedge round its own angle
 *     new AngleForce&lt;ForceBody.Simple&lt;Device&gt;&gt;(Vec2.xy(0, 0), (b) -&gt; angleOf(b.getData().rack))
 * </pre>
 * Angles in radians, as Math.atan2 gives them in the caller's units (counter-clockwise from x with y up). An angle of
 * NaN leaves that body alone. It takes the short way round. (Not in d3: ours, for a view that groups a device's
 * neighbours by what they are.)
 */
public class AngleForce<B extends ForceBody> implements Force<B> {

    private final Vec2<?> centre;
    private final ToDoubleFunction<? super B> angle;
    private float strength = 0.1f;
    private List<? extends B> bodies;

    public AngleForce(Vec2<?> centre, ToDoubleFunction<? super B> angle) {
        this.centre = centre;
        this.angle = angle;
    }

    /** the part of the way round it goes each tick (at full heat) */
    public AngleForce<B> strength(float strength) {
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
            double wanted = angle.applyAsDouble(body);
            if (Double.isNaN(wanted)) {
                continue;
            }
            Vec2<?> out = body.where().sub(centre);
            if (out.getX() == 0 && out.getY() == 0) {
                continue;                                     // at the centre: no way round
            }
            double turn = wanted - Math.atan2(out.getY(), out.getX());
            turn = Math.atan2(Math.sin(turn), Math.cos(turn));  // the short way: -pi .. pi
            Vec2<?> round = Vec2.xy(-out.getY(), out.getX());  // along the circle, as long as the radius: an arc of r * turn
            body.setVelocity(body.getVelocity().offsetAdd(round.mul((float) turn * strength * alpha)));
        }
    }
}

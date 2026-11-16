package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;

import mizzen.geom.Dimension2D;
import mizzen.geom.position.Vec2;

/**
 * Keeps bodies' boxes from overlapping: two that overlap are pushed apart the short way out, across or up and down.
 * Boxes, not circles (d3's forceCollide), because what must not overlap in a terminal is labels - wide and one row
 * high.
 * <pre>
 *     body.size(new Dimension2D.Simple(label.length() * characterWidth, characterHeight));
 *     new CollideForce().padding(characterWidth)        // a space between labels
 * </pre>
 * A held body is not pushed: the other goes the whole way. It looks where the bodies are about to be (position plus
 * velocity), as d3 does, so it corrects what the other forces are doing this tick, not the last. Not scaled by heat:
 * an overlap is cleared however cool the simulation is.
 */
public class CollideForce implements Force<ForceBody> {

    private float padding = 0;
    private float strength = 0.7f;
    private List<? extends ForceBody> bodies;
    private Random random = new Random(1);

    /** extra room kept round each box */
    public CollideForce padding(float padding) {
        this.padding = padding;
        return this;
    }

    /** the part of an overlap cleared each tick: 1 all of it (can jitter), lower is smoother */
    public CollideForce strength(float strength) {
        this.strength = strength;
        return this;
    }

    @Override
    public void init(List<? extends ForceBody> bodies, Random random) {
        this.bodies = bodies;
        this.random = random;
    }

    @Override
    public void apply(float alpha) {
        for (int i = 0; i < bodies.size(); i++) {
            ForceBody a = bodies.get(i);
            for (int j = i + 1; j < bodies.size(); j++) {
                ForceBody b = bodies.get(j);
                Vec2<?> apart = b.where().offsetAdd(b.getVelocity()).sub(a.where().offsetAdd(a.getVelocity()));
                Dimension2D sa = a.getSize();
                Dimension2D sb = b.getSize();
                float overlapX = (sa.getWidth() + sb.getWidth()) / 2 + padding - Math.abs(apart.getX());
                float overlapY = (sa.getHeight() + sb.getHeight()) / 2 + padding - Math.abs(apart.getY());
                if (overlapX <= 0 || overlapY <= 0) {
                    continue;
                }
                float shareA = a.isPinned() ? 0 : b.isPinned() ? 1 : 0.5f;
                float shareB = b.isPinned() ? 0 : a.isPinned() ? 1 : 0.5f;
                Vec2<?> push;
                if (overlapX < overlapY) {
                    push = Vec2.xy(overlapX * strength * way(apart.getX()), 0);
                } else {
                    push = Vec2.xy(0, overlapY * strength * way(apart.getY()));
                }
                a.setVelocity(a.getVelocity().sub(push.mul(shareA)));
                b.setVelocity(b.getVelocity().offsetAdd(push.mul(shareB)));
            }
        }
    }

    private float way(float d) {
        return d != 0 ? Math.signum(d) : Math.signum(Simulation.jiggle(random));
    }
}

package mizzen.components.plot.graph.force;

/**
 * A link between two bodies, for LinkForce: a spring that pulls them toward its distance apart.
 * <pre>
 *     new SimLink&lt;&gt;(hub, leaf)                    // the force's distance and strength
 *     new SimLink&lt;&gt;(hub, leaf).distance(20)       // this one longer
 * </pre>
 * Strength left unset is the force's rule: weaker for bodies with many links, so a hub is not torn apart.
 */
public class SimLink<B extends ForceBody> {

    final B source;
    final B target;
    float distance = Float.NaN;                     // NaN: the force's
    float strength = Float.NaN;

    public SimLink(B source, B target) {
        this.source = source;
        this.target = target;
    }

    public B getSource() {
        return source;
    }

    public B getTarget() {
        return target;
    }

    public SimLink<B> distance(float distance) {
        this.distance = distance;
        return this;
    }

    public SimLink<B> strength(float strength) {
        this.strength = strength;
        return this;
    }
}

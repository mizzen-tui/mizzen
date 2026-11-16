package mizzen.components.plot.graph.force;

/**
 * A link between two nodes, for LinkForce: a spring that pulls them toward its distance apart.
 * <pre>
 *     new SimLink(hub, leaf)                      // the force's distance and strength
 *     new SimLink(hub, leaf).distance(20)         // this one longer
 * </pre>
 * Strength left unset is the force's rule: weaker for nodes with many links, so a hub is not torn apart.
 */
public class SimLink {

    final SimNode source;
    final SimNode target;
    double distance = Double.NaN;                   // NaN: the force's
    double strength = Double.NaN;

    public SimLink(SimNode source, SimNode target) {
        this.source = source;
        this.target = target;
    }

    public SimNode getSource() {
        return source;
    }

    public SimNode getTarget() {
        return target;
    }

    public SimLink distance(double distance) {
        this.distance = distance;
        return this;
    }

    public SimLink strength(double strength) {
        this.strength = strength;
        return this;
    }
}

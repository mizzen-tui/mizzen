package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;

/**
 * One force in a Simulation: on each tick it nudges the nodes' velocities (vx, vy), scaled by alpha - the
 * simulation's heat, from 1 when it starts down to near 0 when it settles. The simulation then moves the nodes.
 * <pre>
 *     simulation.force("ring", new RadialForce(0, 0, (n) -> 20));
 * </pre>
 * init is called when the force is added and whenever the nodes change: a force works out what it needs once
 * there (a link force counts each node's links). random breaks ties - two nodes on one spot - the same way each
 * run, so a layout can be tested.
 */
public interface Force {

    default void init(List<SimNode> nodes, Random random) {
    }

    void apply(double alpha);
}

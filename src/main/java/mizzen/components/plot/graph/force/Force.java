package mizzen.components.plot.graph.force;

import java.util.List;
import java.util.Random;

/**
 * One force in a Simulation: on each tick it nudges the bodies' velocities, scaled by alpha - the simulation's heat,
 * from 1 when it starts down to near 0 when it settles. The simulation then moves the bodies by their velocities.
 * <pre>
 *     simulation.force("ring", new RadialForce&lt;&gt;(centre, (body) -&gt; 20));
 * </pre>
 * init is called when the force is added and whenever the bodies change: a force works out there what it needs once
 * (a link force counts each body's links). random breaks ties - two bodies on one spot - the same way each run, so a
 * layout can be tested.
 */
public interface Force<B extends ForceBody> {

    default void init(List<? extends B> bodies, Random random) {
    }

    void apply(float alpha);
}

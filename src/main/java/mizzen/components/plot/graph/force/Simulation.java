package mizzen.components.plot.graph.force;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import mizzen.events.EventBus;
import mizzen.events.EventHandler;
import mizzen.events.OnIdleEventEventHandler;
import mizzen.events.Registration;
import mizzen.events.TerminalEvent;
import mizzen.geom.position.Vec2;

/**
 * A force-directed layout that runs a tick at a time: each tick the forces nudge the bodies' velocities, the
 * velocities slow (velocityDecay), and the bodies move by them. It starts hot (alpha 1) and cools each tick; once
 * alpha is below alphaMin it has settled. It moves bodies and draws nothing: what watches it draws.
 * <pre>
 *     Simulation&lt;ForceBody.Simple&lt;Device&gt;&gt; sim = new Simulation&lt;&gt;(bodies)
 *             .force("links", new LinkForce&lt;&gt;(links).distance(12))
 *             .force("repel", new ManyBodyForce&lt;&gt;())
 *             .force("collide", new CollideForce&lt;&gt;());
 *     sim.onTick((te) -&gt; plot.redraw());              // watchers, as an input's onChange
 *     sim.start(eventBus);                               // ticks on the event bus until it settles, then stops by itself
 * </pre>
 * It ticks as the library's animations do: a repeating idle handler on the event bus (start / stop), so a settled
 * graph costs nothing. reheat (new data, a drag) warms it and starts it again. tick() is one step by hand - for tests,
 * or a layout worked out before it is shown (settle).
 * <p/>
 * Dragging: hold the body where the mouse is and keep the simulation warm while the drag lasts, so the others make
 * room; let it cool when the drag ends:
 * <pre>
 *     drag start, each drag:  body.setPinnedAt(mouseAt); sim.alphaTarget(0.3).reheat(0.3);
 *     drag end:               sim.alphaTarget(0); body.setPinnedAt(null);      (or leave it held where it was put)
 * </pre>
 * The model is d3-force's (alpha, alphaTarget, alphaDecay, velocityDecay, its link and many-body rules), in the
 * library's own terms: Vec2 positions and velocities, a pin where d3 has fx / fy, the event bus where d3 has a timer.
 * Ties - two bodies on one spot - are broken by a random number seeded the same each time, so a layout comes out the
 * same on every run.
 */
public class Simulation<B extends ForceBody> {

    private List<B> bodies = new ArrayList<B>();
    private final Map<String, Force<? super B>> forces = new LinkedHashMap<String, Force<? super B>>();
    private final Random random = new Random(1);

    private float alpha = 1;
    private float alphaMin = 0.001f;
    private float alphaDecay = (float) (1 - Math.pow(0.001, 1.0 / 300));   // from 1 to alphaMin in about 300 ticks
    private float alphaTarget = 0;
    private float velocityDecay = 0.4f;                     // the part of its speed a body loses each tick

    private final List<EventHandler> tickWatchers = new ArrayList<EventHandler>();
    private final List<EventHandler> endWatchers = new ArrayList<EventHandler>();
    private long interval = 40;                             // between ticks on the event bus, in milliseconds
    private EventBus eventBus;                              // where it ticks, once started
    private OnIdleEventEventHandler ticker;                 // on the event bus while it ticks; null: stopped

    public Simulation() {
    }

    public Simulation(List<? extends B> bodies) {
        bodies(bodies);
    }

    /** the bodies it moves; its forces see the new ones (what is already placed stays where it is) */
    public Simulation<B> bodies(List<? extends B> bodies) {
        this.bodies = new ArrayList<B>(bodies);
        for (Force<? super B> force : forces.values()) {
            force.init(this.bodies, random);
        }
        return this;
    }

    public List<B> getBodies() {
        return Collections.unmodifiableList(bodies);
    }

    /** where each body is: what plot.fitTo and pen.points take */
    public List<Vec2<?>> positions() {
        List<Vec2<?>> positions = new ArrayList<Vec2<?>>();
        for (B body : bodies) {
            positions.add(body.where());
        }
        return positions;
    }

    /** adds a force by name, or replaces the one of that name; null removes it */
    public Simulation<B> force(String name, Force<? super B> force) {
        if (force == null) {
            forces.remove(name);
        } else {
            forces.put(name, force);
            force.init(bodies, random);
        }
        return this;
    }

    @SuppressWarnings("unchecked")
    public <F extends Force<? super B>> F getForce(String name) {
        return (F) forces.get(name);
    }

    // ---- running ----------------------------------------------------------------------------------------------------

    /** one step: cool a little, let each force nudge the velocities, move the bodies (held ones stay where held) */
    public Simulation<B> tick() {
        alpha += (alphaTarget - alpha) * alphaDecay;
        for (Force<? super B> force : forces.values()) {
            force.apply(alpha);
        }
        for (B body : bodies) {
            Vec2<?> held = body.getPinnedAt();
            if (held != null) {
                body.putAt(held);
                body.setVelocity(Vec2.xy(0, 0));
            } else {
                Vec2<?> velocity = body.getVelocity().mul(1 - velocityDecay);
                body.setVelocity(velocity);
                body.putAt(body.where().offsetAdd(velocity));
            }
        }
        return this;
    }

    /** ticks until it settles, at most max ticks: a layout worked out before it is shown */
    public Simulation<B> settle(int max) {
        for (int i = 0; i < max && !isSettled(); i++) {
            tick();
        }
        return this;
    }

    /**
     * Ticks on the event bus - every interval milliseconds while the app is idle - telling the onTick watchers after
     * each, until it settles: then the onEnd watchers, and it takes itself off the event bus.
     */
    public Simulation<B> start(EventBus eventBus) {
        this.eventBus = eventBus;
        if (ticker == null && eventBus != null) {
            ticker = new OnIdleEventEventHandler.RepeatingInterval(interval, this::step);
            eventBus.appendIdleEventHandler(ticker);
        }
        return this;
    }

    /** off the event bus: no more ticks until start (or reheat) */
    public Simulation<B> stop() {
        if (ticker != null && eventBus != null) {
            eventBus.removeEventHandler(ticker);
        }
        ticker = null;
        return this;
    }

    public boolean isRunning() {
        return ticker != null;
    }

    /** one tick from the event bus: tick, tell the watchers; settled - stop, and tell the end watchers */
    void step(TerminalEvent<?> te) {
        tick();
        tell(tickWatchers, te);
        if (isSettled()) {
            stop();
            tell(endWatchers, te);
        }
    }

    private static void tell(List<EventHandler> watchers, TerminalEvent<?> te) {
        for (EventHandler watcher : new ArrayList<EventHandler>(watchers)) {   // one may stop watching as it is told
            watcher.handle(te);
        }
    }

    /** after each tick on the event bus: draw what moved. Any number of watchers; te.getEventBus() is the app's */
    public Registration onTick(EventHandler watcher) {
        tickWatchers.add(watcher);
        return () -> tickWatchers.remove(watcher);
    }

    /** once it has settled and stopped ticking */
    public Registration onEnd(EventHandler watcher) {
        endWatchers.add(watcher);
        return () -> endWatchers.remove(watcher);
    }

    /** the time between ticks on the event bus, in milliseconds (40: 25 a second) */
    public Simulation<B> interval(long milliseconds) {
        this.interval = milliseconds;
        return this;
    }

    // ---- heat ---------------------------------------------------------------------------------------------------------

    /** cool enough to stop ticking: alpha below alphaMin and not being held warm (alphaTarget) */
    public boolean isSettled() {
        return alpha < alphaMin && alphaTarget < alphaMin;
    }

    /** hot again, to move to new data: ticking again if it had stopped on its event bus */
    public Simulation<B> reheat() {
        return reheat(1);
    }

    public Simulation<B> reheat(float alpha) {
        this.alpha = alpha;
        return start(eventBus);
    }

    public float getAlpha() {
        return alpha;
    }

    /** the heat it cools toward: above alphaMin it never settles - e.g. 0.3 while a body is dragged */
    public Simulation<B> alphaTarget(float alphaTarget) {
        this.alphaTarget = alphaTarget;
        return this;
    }

    public Simulation<B> alphaMin(float alphaMin) {
        this.alphaMin = alphaMin;
        return this;
    }

    /** how fast it cools: the part of the way to alphaTarget alpha goes each tick */
    public Simulation<B> alphaDecay(float alphaDecay) {
        this.alphaDecay = alphaDecay;
        return this;
    }

    /** the part of its speed a body loses each tick: 0 slides on forever, 1 stops dead */
    public Simulation<B> velocityDecay(float velocityDecay) {
        this.velocityDecay = velocityDecay;
        return this;
    }

    // ---- placing --------------------------------------------------------------------------------------------------------

    /**
     * Places bodies on a spiral (a sunflower's) round a centre, spacing apart - as d3 places nodes it is given without
     * a position: none starts on top of another. For bodies the caller has no better place for.
     */
    public static void spiral(List<? extends ForceBody> bodies, Vec2<?> centre, float spacing) {
        double turn = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < bodies.size(); i++) {
            double radius = spacing * Math.sqrt(0.5 + i);
            double angle = i * turn;
            bodies.get(i).putAt(centre.add((float) (radius * Math.cos(angle)), (float) (radius * Math.sin(angle))));
        }
    }

    // a tiny random nudge, for two bodies on one spot (a direction to push them apart)
    static float jiggle(Random random) {
        return (float) ((random.nextDouble() - 0.5) * 1e-6);
    }
}

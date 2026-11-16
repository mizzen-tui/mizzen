package mizzen.components.plot.graph.force;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import junit.framework.TestCase;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventBus;
import mizzen.events.EventHandlerContainer;
import mizzen.events.OnIdleEventEventHandler;
import mizzen.events.TerminalEvent;
import mizzen.geom.Dimension2D;
import mizzen.geom.position.Vec2;

/** the force simulation on plain numbers: each force alone, the loop on the bus, then a device and its neighbours */
public class SimulationTest extends TestCase {

    private static final Vec2<?> ORIGIN = Vec2.xy(0, 0);

    private static ForceBody.Simple<Integer> body(float x, float y) {
        return new ForceBody.Simple<Integer>(0, Vec2.xy(x, y));
    }

    private static float distance(ForceBody a, ForceBody b) {
        return a.where().sub(b.where()).magnitude();
    }

    private static float x(ForceBody b) {
        return b.where().getX();
    }

    private static float y(ForceBody b) {
        return b.where().getY();
    }

    /** it starts hot and cools to settled in about 300 ticks, as d3 does */
    public void testItCoolsAndSettles() {
        Simulation<ForceBody> sim = new Simulation<ForceBody>(Arrays.asList(body(0, 0)));
        assertEquals(1f, sim.getAlpha());
        int ticks = 0;
        while (!sim.isSettled()) {
            sim.tick();
            ticks++;
        }
        assertTrue("about 300: " + ticks, ticks > 250 && ticks < 350);
    }

    /** held warm (a drag): it doesn't settle; let go, it cools again */
    public void testAlphaTargetHoldsItWarm() {
        Simulation<ForceBody> sim = new Simulation<ForceBody>(Arrays.asList(body(0, 0))).alphaTarget(0.3f);
        sim.settle(1000);
        assertFalse(sim.isSettled());
        assertEquals(0.3f, sim.getAlpha(), 0.01f);
        sim.alphaTarget(0).settle(1000);
        assertTrue(sim.isSettled());
    }

    /** spiral: bodies placed round a centre, none on top of another */
    public void testSpiralSpreadsBodiesOut() {
        List<ForceBody> bodies = new ArrayList<ForceBody>();
        for (int i = 0; i < 20; i++) {
            bodies.add(body(0, 0));
        }
        Simulation.spiral(bodies, Vec2.xy(5, 5), 10);
        for (int i = 0; i < bodies.size(); i++) {
            for (int j = i + 1; j < bodies.size(); j++) {
                assertTrue(i + " and " + j, distance(bodies.get(i), bodies.get(j)) > 1);
            }
        }
    }

    /** a link pulls two far bodies to its distance, and pushes two close ones out to it */
    public void testALinkSettlesAtItsDistance() {
        ForceBody.Simple<Integer> a = body(0, 0);
        ForceBody.Simple<Integer> b = body(100, 0);
        new Simulation<ForceBody.Simple<Integer>>(Arrays.asList(a, b))
                .force("links", new LinkForce<ForceBody.Simple<Integer>>(Arrays.asList(new SimLink<ForceBody.Simple<Integer>>(a, b))).distance(20))
                .settle(1000);
        assertEquals(20, distance(a, b), 0.5);

        ForceBody.Simple<Integer> c = body(0, 0);
        ForceBody.Simple<Integer> d = body(1, 0);
        new Simulation<ForceBody.Simple<Integer>>(Arrays.asList(c, d))
                .force("links", new LinkForce<ForceBody.Simple<Integer>>(Arrays.asList(new SimLink<ForceBody.Simple<Integer>>(c, d).distance(15))))
                .settle(1000);
        assertEquals("its own distance", 15, distance(c, d), 0.5);
    }

    /** a link to a body the simulation doesn't have is a mistake, said on the next tick */
    public void testALinkToAMissingBodyFails() {
        ForceBody.Simple<Integer> a = body(0, 0);
        ForceBody.Simple<Integer> stranger = body(5, 5);
        Simulation<ForceBody.Simple<Integer>> sim = new Simulation<ForceBody.Simple<Integer>>(Arrays.asList(a))
                .force("links", new LinkForce<ForceBody.Simple<Integer>>(Arrays.asList(new SimLink<ForceBody.Simple<Integer>>(a, stranger))));
        try {
            sim.tick();
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("not in the simulation"));
        }
    }

    /** bodies and links changed together, in either order: a linked body removed, then one added */
    public void testChangingBodiesAndLinksTogether() {
        ForceBody.Simple<Integer> hub = body(0, 0);
        ForceBody.Simple<Integer> a = body(5, 0);
        ForceBody.Simple<Integer> b = body(0, 5);
        LinkForce<ForceBody.Simple<Integer>> links = new LinkForce<ForceBody.Simple<Integer>>(Arrays.asList(
                new SimLink<ForceBody.Simple<Integer>>(hub, a), new SimLink<ForceBody.Simple<Integer>>(hub, b)));
        Simulation<ForceBody.Simple<Integer>> sim = new Simulation<ForceBody.Simple<Integer>>(Arrays.asList(hub, a, b)).force("links", links);
        sim.tick();
        sim.bodies(Arrays.asList(hub, a));                         // b gone: the links still name it, until ...
        links.links(Arrays.asList(new SimLink<ForceBody.Simple<Integer>>(hub, a)));
        sim.tick();
        ForceBody.Simple<Integer> c = body(-5, 0);
        links.links(Arrays.asList(new SimLink<ForceBody.Simple<Integer>>(hub, a), new SimLink<ForceBody.Simple<Integer>>(hub, c)));
        sim.bodies(Arrays.asList(hub, a, c));
        sim.tick();
    }

    /** a hub with many links barely moves; its leaves come to it */
    public void testAHubStaysPutWhileItsLeavesCome() {
        ForceBody.Simple<Integer> hub = body(0, 0);
        List<ForceBody.Simple<Integer>> bodies = new ArrayList<ForceBody.Simple<Integer>>(Arrays.asList(hub));
        List<SimLink<ForceBody.Simple<Integer>>> links = new ArrayList<SimLink<ForceBody.Simple<Integer>>>();
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            ForceBody.Simple<Integer> leaf = body((float) (80 * Math.cos(angle)), (float) (80 * Math.sin(angle) + 3));
            bodies.add(leaf);
            links.add(new SimLink<ForceBody.Simple<Integer>>(hub, leaf));
        }
        new Simulation<ForceBody.Simple<Integer>>(bodies).force("links", new LinkForce<ForceBody.Simple<Integer>>(links).distance(10)).settle(1000);
        assertTrue("the hub: " + hub, hub.where().magnitude() < 5);
        for (ForceBody leaf : bodies.subList(1, bodies.size())) {
            assertEquals(10, distance(hub, leaf), 1);
        }
    }

    /** many-body pushes two close bodies apart */
    public void testManyBodyPushesApart() {
        ForceBody a = body(0, 0);
        ForceBody b = body(1, 0);
        new Simulation<ForceBody>(Arrays.asList(a, b)).force("repel", new ManyBodyForce()).settle(1000);
        assertTrue(distance(a, b) > 10);
    }

    /** centring slides the whole graph so its middle is at the centre, keeping its shape */
    public void testCenterKeepsTheShape() {
        ForceBody a = body(10, 10);
        ForceBody b = body(20, 10);
        new Simulation<ForceBody>(Arrays.asList(a, b)).force("centre", new CenterForce(ORIGIN)).tick();
        assertEquals(-5, x(a), 1e-5);
        assertEquals(5, x(b), 1e-5);
        assertEquals(0, y(a), 1e-5);
    }

    /** a held body is left out of centring: the free ones are centred, the held one stays - nothing drifts */
    public void testCenterLeavesHeldBodiesOut() {
        ForceBody held = body(30, 0);
        held.setPinnedAt(Vec2.xy(30, 0));
        ForceBody a = body(10, 10);
        ForceBody b = body(20, 10);
        Simulation<ForceBody> sim = new Simulation<ForceBody>(Arrays.asList(held, a, b)).force("centre", new CenterForce(ORIGIN));
        for (int i = 0; i < 50; i++) {
            sim.tick();
        }
        assertEquals(30f, x(held));
        assertEquals("the free ones' middle at the centre", 0, (x(a) + x(b)) / 2, 1e-4);
        assertEquals("their shape kept", 10, x(b) - x(a), 1e-4);
    }

    /** radial pulls bodies onto their own circles: the leaves on the ring, the hub (radius 0) to the centre */
    public void testRadialPutsBodiesOnTheirRing() {
        ForceBody.Simple<Integer> hub = body(3, 3);
        List<ForceBody.Simple<Integer>> bodies = new ArrayList<ForceBody.Simple<Integer>>(Arrays.asList(hub));
        for (int i = 0; i < 6; i++) {
            bodies.add(body(i - 3, 2 * i - 5));
        }
        new Simulation<ForceBody.Simple<Integer>>(bodies)
                .force("ring", new RadialForce<ForceBody.Simple<Integer>>(ORIGIN, (b) -> b == hub ? 0 : 20))
                .settle(1000);
        assertTrue("the hub at the centre: " + hub, hub.where().magnitude() < 2);
        for (ForceBody leaf : bodies.subList(1, bodies.size())) {
            assertEquals(20, leaf.where().magnitude(), 2);
        }
    }

    /** angle turns a body round to its own angle, the short way, keeping its distance roughly */
    public void testAngleTurnsABodyToItsAngle() {
        ForceBody.Simple<Integer> b = body(20, 0);                        // at angle 0
        new Simulation<ForceBody.Simple<Integer>>(Arrays.asList(b))
                .force("ring", new RadialForce<ForceBody.Simple<Integer>>(ORIGIN, (n) -> 20))
                .force("angle", new AngleForce<ForceBody.Simple<Integer>>(ORIGIN, (n) -> -Math.PI * 3 / 4))
                .settle(1000);
        assertEquals(-Math.PI * 3 / 4, Math.atan2(y(b), x(b)), 0.05);
        assertEquals(20, b.where().magnitude(), 1);
    }

    /** boxes that overlap are pushed apart the short way: two labels side by side end up apart */
    public void testCollideSeparatesBoxes() {
        ForceBody a = body(0, 0).size(new Dimension2D.Simple(8, 1));
        ForceBody b = body(3, 0.2f).size(new Dimension2D.Simple(8, 1));
        new Simulation<ForceBody>(Arrays.asList(a, b)).force("collide", new CollideForce()).settle(1000);
        assertTrue("the short way: up and down " + a + " " + b, Math.abs(y(a) - y(b)) >= 1 - 0.05);
    }

    /** a held body stays exactly where held; the others move round it; let go, the forces take it */
    public void testAHeldBodyStays() {
        ForceBody held = body(0, 0);
        held.setPinnedAt(Vec2.xy(5, 5));
        ForceBody other = body(5.5f, 5);
        Simulation<ForceBody> sim = new Simulation<ForceBody>(Arrays.asList(held, other)).force("repel", new ManyBodyForce());
        sim.settle(1000);
        assertEquals(5f, x(held));
        assertEquals(5f, y(held));
        assertTrue(distance(held, other) > 10);
        held.setPinnedAt(null);
        sim.reheat().settle(1000);
        assertTrue("let go: pushed off", Math.abs(x(held) - 5) > 1 || Math.abs(y(held) - 5) > 1);
    }

    /** where every body is, as Vec2s: what plot.fitTo and pen.points take */
    public void testPositions() {
        Simulation<ForceBody> sim = new Simulation<ForceBody>(Arrays.asList(body(1, 2), body(3, 4)));
        assertEquals(3f, sim.positions().get(1).getX());
        assertEquals(4f, sim.positions().get(1).getY());
    }

    /** on the bus: watchers told after each tick; settled, the end watchers told and it takes itself off the bus */
    public void testOnTheBusItTicksUntilItSettles() {
        List<OnIdleEventEventHandler> onBus = new ArrayList<OnIdleEventEventHandler>();
        EventBus bus = new EventBus.STUBBED() {
            @Override
            public EventBus appendIdleEventHandler(OnIdleEventEventHandler handler) {
                onBus.add(handler);
                return this;
            }

            @Override
            public EventHandlerContainer removeEventHandler(ConditionalEventHandler handler) {
                onBus.remove(handler);
                return this;
            }
        };
        Simulation<ForceBody> sim = new Simulation<ForceBody>(Arrays.asList(body(0, 0), body(1, 0))).force("repel", new ManyBodyForce());
        int[] ticks = { 0 };
        int[] ends = { 0 };
        sim.onTick((te) -> ticks[0]++);
        sim.onEnd((te) -> ends[0]++);
        sim.start(bus);
        sim.start(bus);
        assertEquals("on the bus once", 1, onBus.size());
        TerminalEvent<Object> idle = new TerminalEvent<Object>(this, TerminalEvent.TYPE.TIMER, null);
        while (sim.isRunning()) {
            sim.step(idle);
        }
        assertTrue("about 300 ticks: " + ticks[0], ticks[0] > 250 && ticks[0] < 350);
        assertEquals(1, ends[0]);
        assertTrue("off the bus", onBus.isEmpty());
        sim.reheat(0.5f);
        assertEquals("reheated: on the bus again", 1, onBus.size());
    }

    /** the same bodies and forces give the same layout every run */
    public void testTheSameEveryRun() {
        assertEquals(egoLayout(), egoLayout());
    }

    /**
     * A device and its neighbours in sectors by group: the device held at the centre, twelve neighbours in three
     * groups. Each ends on the ring, inside its group's third of the circle, and no two labels overlap.
     */
    public void testADeviceAndItsNeighboursInSectors() {
        List<ForceBody.Simple<Integer>> bodies = ego();
        assertEquals(0f, x(bodies.get(0)));
        for (ForceBody.Simple<Integer> leaf : bodies.subList(1, bodies.size())) {
            int group = leaf.getData();
            double angle = Math.atan2(y(leaf), x(leaf));
            double off = Math.abs(Math.atan2(Math.sin(angle - sector(group)), Math.cos(angle - sector(group))));
            assertTrue("group " + group + " at " + leaf + ": in its third", off < Math.PI / 3);
            assertEquals("on the ring: " + leaf, 20, leaf.where().magnitude(), 4);
        }
        for (int i = 1; i < bodies.size(); i++) {
            for (int j = i + 1; j < bodies.size(); j++) {
                ForceBody a = bodies.get(i);
                ForceBody b = bodies.get(j);
                boolean apart = Math.abs(x(a) - x(b)) >= 6 - 0.3 || Math.abs(y(a) - y(b)) >= 1 - 0.3;
                assertTrue(i + " " + a + " and " + j + " " + b + " overlap", apart);
            }
        }
    }

    private static double sector(int group) {
        return group * 2 * Math.PI / 3;
    }

    private static List<ForceBody.Simple<Integer>> ego() {
        ForceBody.Simple<Integer> hub = new ForceBody.Simple<Integer>(-1, ORIGIN).size(new Dimension2D.Simple(8, 1));
        hub.setPinnedAt(ORIGIN);
        List<ForceBody.Simple<Integer>> bodies = new ArrayList<ForceBody.Simple<Integer>>(Arrays.asList(hub));
        List<SimLink<ForceBody.Simple<Integer>>> links = new ArrayList<SimLink<ForceBody.Simple<Integer>>>();
        for (int i = 0; i < 12; i++) {
            // placed in its own wedge to start, as a view does: labels can't pass each other round the ring (collide),
            // so a neighbour started in another group's wedge would stay there; the forces only tidy
            int group = i % 3;
            double start = sector(group) + (i / 3 - 1.5) * 0.2;
            ForceBody.Simple<Integer> leaf = new ForceBody.Simple<Integer>(group,
                    Vec2.xy((float) (20 * Math.cos(start)), (float) (20 * Math.sin(start)))).size(new Dimension2D.Simple(6, 1));
            bodies.add(leaf);
            links.add(new SimLink<ForceBody.Simple<Integer>>(hub, leaf));
        }
        new Simulation<ForceBody.Simple<Integer>>(bodies)
                .force("links", new LinkForce<ForceBody.Simple<Integer>>(links).distance(20))
                .force("ring", new RadialForce<ForceBody.Simple<Integer>>(ORIGIN, (b) -> b == hub ? Double.NaN : 20).strength(0.3f))
                .force("sectors", new AngleForce<ForceBody.Simple<Integer>>(ORIGIN, (b) -> b == hub ? Double.NaN : sector(b.getData())).strength(0.05f))
                .force("repel", new ManyBodyForce().strength(-10))
                .force("collide", new CollideForce())
                .settle(1000);
        return bodies;
    }

    private static String egoLayout() {
        StringBuilder sb = new StringBuilder();
        for (ForceBody body : ego()) {
            sb.append(body).append(' ');
        }
        return sb.toString();
    }
}

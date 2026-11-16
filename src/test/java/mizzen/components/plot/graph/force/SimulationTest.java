package mizzen.components.plot.graph.force;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import junit.framework.TestCase;

/** the force simulation on plain numbers: each force alone, then a device and its neighbours in sectors */
public class SimulationTest extends TestCase {

    private static double distance(SimNode a, SimNode b) {
        return Math.hypot(a.getX() - b.getX(), a.getY() - b.getY());
    }

    /** it starts hot and cools to settled in about 300 ticks, as d3 does */
    public void testItCoolsAndSettles() {
        Simulation sim = new Simulation(Arrays.asList(new SimNode(0, 0)));
        assertEquals(1.0, sim.getAlpha());
        int ticks = 0;
        while (!sim.isSettled()) {
            sim.tick();
            ticks++;
        }
        assertTrue("about 300: " + ticks, ticks > 250 && ticks < 350);
    }

    /** held warm (a drag): it doesn't settle; let go, it cools again */
    public void testAlphaTargetHoldsItWarm() {
        Simulation sim = new Simulation(Arrays.asList(new SimNode(0, 0))).alphaTarget(0.3);
        sim.settle(1000);
        assertFalse(sim.isSettled());
        assertEquals(0.3, sim.getAlpha(), 0.01);
        sim.alphaTarget(0).settle(1000);
        assertTrue(sim.isSettled());
    }

    /** nodes without a place go on a spiral: none on top of another */
    public void testUnplacedNodesAreSpreadOut() {
        List<SimNode> nodes = new ArrayList<SimNode>();
        for (int i = 0; i < 20; i++) {
            nodes.add(new SimNode());
        }
        new Simulation(nodes);
        for (int i = 0; i < nodes.size(); i++) {
            for (int j = i + 1; j < nodes.size(); j++) {
                assertTrue(i + " and " + j, distance(nodes.get(i), nodes.get(j)) > 1);
            }
        }
    }

    /** a link pulls two far nodes to its distance, and pushes two close ones out to it */
    public void testALinkSettlesAtItsDistance() {
        SimNode a = new SimNode(0, 0);
        SimNode b = new SimNode(100, 0);
        new Simulation(Arrays.asList(a, b))
                .force("links", new LinkForce(Arrays.asList(new SimLink(a, b))).distance(20))
                .settle(1000);
        assertEquals(20, distance(a, b), 0.5);

        SimNode c = new SimNode(0, 0);
        SimNode d = new SimNode(1, 0);
        new Simulation(Arrays.asList(c, d))
                .force("links", new LinkForce(Arrays.asList(new SimLink(c, d).distance(15))))
                .settle(1000);
        assertEquals("its own distance", 15, distance(c, d), 0.5);
    }

    /** a link to a node the simulation doesn't have is a mistake, said on the next tick */
    public void testALinkToAMissingNodeFails() {
        SimNode a = new SimNode(0, 0);
        SimNode stranger = new SimNode(5, 5);
        Simulation sim = new Simulation(Arrays.asList(a)).force("links", new LinkForce(Arrays.asList(new SimLink(a, stranger))));
        try {
            sim.tick();
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("not in the simulation"));
        }
    }

    /** a hub with many links barely moves; its leaves come to it */
    public void testAHubStaysPutWhileItsLeavesCome() {
        SimNode hub = new SimNode(0, 0);
        List<SimNode> nodes = new ArrayList<SimNode>(Arrays.asList(hub));
        List<SimLink> links = new ArrayList<SimLink>();
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            SimNode leaf = new SimNode(80 * Math.cos(angle), 80 * Math.sin(angle) + 3);
            nodes.add(leaf);
            links.add(new SimLink(hub, leaf));
        }
        new Simulation(nodes).force("links", new LinkForce(links).distance(10)).settle(1000);
        assertTrue("the hub: " + hub, Math.hypot(hub.getX(), hub.getY()) < 5);
        for (SimNode leaf : nodes.subList(1, nodes.size())) {
            assertEquals(10, distance(hub, leaf), 1);
        }
    }

    /** many-body pushes two close nodes apart */
    public void testManyBodyPushesApart() {
        SimNode a = new SimNode(0, 0);
        SimNode b = new SimNode(1, 0);
        new Simulation(Arrays.asList(a, b)).force("repel", new ManyBodyForce()).settle(1000);
        assertTrue(distance(a, b) > 10);
    }

    /** centring slides the whole graph so its middle is at the centre, keeping its shape */
    public void testCenterKeepsTheShape() {
        SimNode a = new SimNode(10, 10);
        SimNode b = new SimNode(20, 10);
        new Simulation(Arrays.asList(a, b)).force("centre", new CenterForce(0, 0)).tick();
        assertEquals(-5, a.getX(), 1e-9);
        assertEquals(5, b.getX(), 1e-9);
        assertEquals(0, a.getY(), 1e-9);
    }

    /** radial pulls nodes onto their own circles: the leaves on the ring, the hub (radius 0) to the centre */
    public void testRadialPutsNodesOnTheirRing() {
        SimNode hub = new SimNode(3, 3);
        List<SimNode> nodes = new ArrayList<SimNode>(Arrays.asList(hub));
        for (int i = 0; i < 6; i++) {
            nodes.add(new SimNode(i - 3, 2 * i - 5));
        }
        new Simulation(nodes)
                .force("ring", new RadialForce(0, 0, (node) -> node == hub ? 0 : 20))
                .settle(1000);
        assertTrue("the hub at the centre: " + hub, Math.hypot(hub.getX(), hub.getY()) < 2);
        for (SimNode leaf : nodes.subList(1, nodes.size())) {
            assertEquals(20, Math.hypot(leaf.getX(), leaf.getY()), 2);
        }
    }

    /** angle turns a node round to its own angle, the short way, keeping its distance roughly */
    public void testAngleTurnsANodeToItsAngle() {
        SimNode node = new SimNode(20, 0);                                // at angle 0
        new Simulation(Arrays.asList(node))
                .force("ring", new RadialForce(0, 0, (n) -> 20))
                .force("angle", new AngleForce(0, 0, (n) -> -Math.PI * 3 / 4))
                .settle(1000);
        assertEquals(-Math.PI * 3 / 4, Math.atan2(node.getY(), node.getX()), 0.05);
        assertEquals(20, Math.hypot(node.getX(), node.getY()), 1);
    }

    /** boxes that overlap are pushed apart the short way: two labels side by side end up apart */
    public void testCollideSeparatesBoxes() {
        SimNode a = new SimNode(0, 0).size(8, 1);
        SimNode b = new SimNode(3, 0.2).size(8, 1);
        new Simulation(Arrays.asList(a, b)).force("collide", new CollideForce()).settle(1000);
        boolean apartAcross = Math.abs(a.getX() - b.getX()) >= 8 - 0.05;
        boolean apartUpDown = Math.abs(a.getY() - b.getY()) >= 1 - 0.05;
        assertTrue(a + " " + b, apartAcross || apartUpDown);
        assertTrue("the short way: up and down", apartUpDown);
    }

    /** a pinned node stays exactly where pinned; the others move round it */
    public void testAPinnedNodeStays() {
        SimNode pinned = new SimNode(0, 0).pin(5, 5);
        SimNode other = new SimNode(5.5, 5);
        new Simulation(Arrays.asList(pinned, other)).force("repel", new ManyBodyForce()).settle(1000);
        assertEquals(5.0, pinned.getX());
        assertEquals(5.0, pinned.getY());
        assertTrue(distance(pinned, other) > 10);
        pinned.unpin();
        assertFalse(pinned.isPinned());
    }

    /** nodes and links changed together, in either order: removing a linked node, then adding one */
    public void testChangingNodesAndLinksTogether() {
        SimNode hub = new SimNode(0, 0);
        SimNode a = new SimNode(5, 0);
        SimNode b = new SimNode(0, 5);
        Simulation sim = new Simulation(Arrays.asList(hub, a, b))
                .force("links", new LinkForce(Arrays.asList(new SimLink(hub, a), new SimLink(hub, b))));
        sim.tick();
        sim.nodes(Arrays.asList(hub, a));                           // b gone: the old links still name it, until ...
        sim.force("links", new LinkForce(Arrays.asList(new SimLink(hub, a))));
        sim.tick();
        SimNode c = new SimNode(-5, 0);
        sim.force("links", new LinkForce(Arrays.asList(new SimLink(hub, a), new SimLink(hub, c))));   // c not yet a node
        sim.nodes(Arrays.asList(hub, a, c));
        sim.tick();
    }

    /** a node the user placed (stick) stays there whatever the forces do, until released */
    public void testAStickyNodeStaysWhereItWasPut() {
        SimNode placed = new SimNode(7, -3).stick();
        SimNode other = new SimNode(7.5, -3);
        Simulation sim = new Simulation(Arrays.asList(placed, other))
                .force("repel", new ManyBodyForce())
                .force("centre", new CenterForce(0, 0).strength(0))
                .force("pull", new RadialForce(0, 0, (n) -> 0));
        sim.settle(1000);
        assertEquals(7.0, placed.getX());
        assertEquals(-3.0, placed.getY());
        assertTrue(placed.isSticky());
        sim.reheat().settle(1000);
        assertEquals("a reheat doesn't undo it", 7.0, placed.getX());
        placed.release();
        assertFalse(placed.isSticky());
        assertFalse(placed.isPinned());
        sim.reheat().settle(1000);
        assertTrue("released: the forces take it", Math.abs(placed.getX() - 7) > 1);
    }

    /** the same nodes and forces give the same layout every run (ties broken by a seeded random) */
    public void testTheSameEveryRun() {
        assertEquals(egoLayout(), egoLayout());
    }

    /**
     * A device and its neighbours in sectors by group: the device pinned at the centre, twelve neighbours in three
     * groups. Each ends on the ring, inside its group's third of the circle, and no two labels overlap.
     */
    public void testADeviceAndItsNeighboursInSectors() {
        List<SimNode> nodes = ego();
        SimNode hub = nodes.get(0);
        assertEquals(0.0, hub.getX());
        for (SimNode leaf : nodes.subList(1, nodes.size())) {
            int group = leaf.<Integer>getData();
            double angle = Math.atan2(leaf.getY(), leaf.getX());
            double off = Math.abs(Math.atan2(Math.sin(angle - sector(group)), Math.cos(angle - sector(group))));
            assertTrue("group " + group + " at " + leaf + ": in its third", off < Math.PI / 3);
            assertEquals("on the ring: " + leaf, 20, Math.hypot(leaf.getX(), leaf.getY()), 4);
        }
        for (int i = 1; i < nodes.size(); i++) {
            for (int j = i + 1; j < nodes.size(); j++) {
                SimNode a = nodes.get(i);
                SimNode b = nodes.get(j);
                boolean apart = Math.abs(a.getX() - b.getX()) >= 6 - 0.3 || Math.abs(a.getY() - b.getY()) >= 1 - 0.3;
                assertTrue(i + " " + a + " and " + j + " " + b + " overlap", apart);
            }
        }
    }

    private static double sector(int group) {
        return group * 2 * Math.PI / 3;
    }

    private static List<SimNode> ego() {
        SimNode hub = new SimNode(0, 0).pin(0, 0).size(8, 1);
        List<SimNode> nodes = new ArrayList<SimNode>(Arrays.asList(hub));
        List<SimLink> links = new ArrayList<SimLink>();
        for (int i = 0; i < 12; i++) {
            // placed in its own wedge to start, as a view does: labels can't pass each other round the ring (collide),
            // so a neighbour started in another group's wedge would stay there; the forces only tidy
            int group = i % 3;
            double start = sector(group) + (i / 3 - 1.5) * 0.2;
            SimNode leaf = new SimNode(20 * Math.cos(start), 20 * Math.sin(start)).size(6, 1).setData(group);
            nodes.add(leaf);
            links.add(new SimLink(hub, leaf));
        }
        new Simulation(nodes)
                .force("links", new LinkForce(links).distance(20))
                .force("ring", new RadialForce(0, 0, (n) -> n == hub ? Double.NaN : 20).strength(0.3))
                .force("sectors", new AngleForce(0, 0, (n) -> n == hub ? Double.NaN : sector(n.<Integer>getData())).strength(0.05))
                .force("repel", new ManyBodyForce().strength(-10))
                .force("collide", new CollideForce())
                .settle(1000);
        return nodes;
    }

    private static String egoLayout() {
        StringBuilder sb = new StringBuilder();
        for (SimNode node : ego()) {
            sb.append(node).append(' ');
        }
        return sb.toString();
    }
}

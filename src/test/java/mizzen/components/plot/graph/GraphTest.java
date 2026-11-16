package mizzen.components.plot.graph;

import java.util.Arrays;

import junit.framework.TestCase;

/** nodes, links both ways, neighbours within hops, the shortest path */
public class GraphTest extends TestCase {

    //  a - b - c - d
    //      |       |
    //      e ----- f        g (alone)
    private Graph<String> graph() {
        return new Graph<String>().link("a", "b").link("b", "c").link("c", "d").link("b", "e").link("e", "f").link("d", "f").add("g");
    }

    public void testLinksGoBothWays() {
        Graph<String> g = graph();
        assertTrue(g.isLinked("a", "b"));
        assertTrue(g.isLinked("b", "a"));
        assertEquals("[a, c, e]", g.neighbours("b").toString());
        assertEquals("[a, b, c, d, e, f, g]", g.nodes().toString());
        assertTrue(g.neighbours("nowhere").isEmpty());
    }

    public void testNeighboursWithinHopsNearestFirst() {
        Graph<String> g = graph();
        assertEquals("[b]", g.neighbours("a", 1).toString());
        assertEquals("[b, c, e]", g.neighbours("a", 2).toString());
        assertEquals("[b, c, e, d, f]", g.neighbours("a", 3).toString());
        assertTrue("alone", g.neighbours("g", 5).isEmpty());
        assertTrue("no hops", g.neighbours("a", 0).isEmpty());
    }

    public void testShortestPath() {
        Graph<String> g = graph();
        assertEquals(Arrays.asList("a", "b", "c", "d"), g.path("a", "d"));
        assertEquals(Arrays.asList("c", "d", "f"), g.path("c", "f"));
        assertEquals(Arrays.asList("a"), g.path("a", "a"));
        assertTrue("not connected", g.path("a", "g").isEmpty());
        assertTrue("not in the graph", g.path("a", "nowhere").isEmpty());
    }

    public void testRemoveTakesItsLinks() {
        Graph<String> g = graph().remove("b");
        assertFalse(g.contains("b"));
        assertTrue(g.neighbours("a").isEmpty());
        assertEquals("[d]", g.neighbours("c").toString());
        assertTrue("now the long way", g.path("a", "f").isEmpty());
        assertEquals(Arrays.asList("c", "d", "f", "e"), g.path("c", "e"));
    }

    public void testANodeLinkedToItselfIsAMistake() {
        try {
            new Graph<String>().link("a", "a");
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("itself"));
        }
    }
}

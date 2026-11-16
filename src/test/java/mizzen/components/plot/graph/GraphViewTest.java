package mizzen.components.plot.graph;

import java.util.Arrays;

import junit.framework.TestCase;
import mizzen.components.plot.graph.force.ForceBody;
import mizzen.geom.Dimension;
import mizzen.geom.position.Vec2;

/** what a graph view shows, and where nodes start - without a screen */
public class GraphViewTest extends TestCase {

    private final Graph<String> network = new Graph<String>()
            .link("spine", "leaf-1").link("spine", "leaf-2").link("leaf-1", "host-1").link("leaf-2", "host-2");

    private GraphView<String> view() {
        return new GraphView<String>(new Dimension.Simple(20, 60));
    }

    public void testShowsTheGraph() {
        GraphView<String> view = view().show(network);
        assertEquals("[spine, leaf-1, leaf-2, host-1, host-2]", view.shown().toString());
        assertEquals(5, view.getSimulation().getBodies().size());
    }

    /** some nodes only (a filter, a node and its neighbours): the others aren't there */
    public void testShowsSomeNodes() {
        GraphView<String> view = view().show(network, Arrays.asList("spine", "leaf-1", "leaf-2", "nowhere"));
        assertEquals("[spine, leaf-1, leaf-2]", view.shown().toString());
        assertNull(view.bodyOf("host-1"));
    }

    /** a node shown again keeps its body and its place; one newly shown starts beside the node it is linked to */
    public void testANodeKeepsItsPlaceAndANewOneStartsBesideItsNeighbour() {
        GraphView<String> view = view().show(network, Arrays.asList("spine", "leaf-1"));
        ForceBody.Simple<String> leaf = view.bodyOf("leaf-1");
        leaf.putAt(Vec2.xy(40, 40));
        view.show(network, Arrays.asList("spine", "leaf-1", "host-1"));
        assertSame(leaf, view.bodyOf("leaf-1"));
        assertEquals(40f, leaf.where().getX());
        float apart = view.bodyOf("host-1").where().sub(leaf.where()).magnitude();
        assertTrue("beside its leaf: " + apart, apart <= 12);
    }

    /** the graph changed (a node removed): refresh shows what is left */
    public void testRefreshAfterTheGraphChanges() {
        GraphView<String> view = view().show(network);
        network.remove("leaf-2");
        view.refresh();
        assertEquals("[spine, leaf-1, host-1, host-2]", view.shown().toString());
        view.select("host-2");
        network.remove("host-2");
        view.refresh();
        assertNull("the selected node went with it", view.getSelected());
    }
}

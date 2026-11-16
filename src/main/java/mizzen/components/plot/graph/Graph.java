package mizzen.components.plot.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nodes of your own type and the links between them - each link both ways - with what every graph needs asked of it:
 * the neighbours within some hops, and the shortest path between two nodes.
 * <pre>
 *     Graph&lt;Device&gt; network = new Graph&lt;Device&gt;();
 *     network.link(spine, leaf);                      // adds both if they are new
 *     network.neighbours(leaf)                        // the nodes linked to it
 *     network.neighbours(leaf, 2)                     // within two hops (not leaf itself)
 *     network.path(hostA, hostB)                      // fewest hops, hostA first; empty: not connected
 * </pre>
 * A graph can be built up as it is explored (add, link as each node's neighbours are fetched) and is what a GraphView
 * shows. Nodes are kept in the order added; a node is any object with equals and hashCode.
 */
public class Graph<N> {

    private final Map<N, Set<N>> links = new LinkedHashMap<N, Set<N>>();

    /** adds a node (nothing if it is there already) */
    public Graph<N> add(N node) {
        if (!links.containsKey(node)) {
            links.put(node, new LinkedHashSet<N>());
        }
        return this;
    }

    /** links two nodes, both ways, adding either that is new; a node is never linked to itself */
    public Graph<N> link(N a, N b) {
        if (a.equals(b)) {
            throw new IllegalArgumentException("a node linked to itself: " + a);
        }
        add(a).add(b);
        links.get(a).add(b);
        links.get(b).add(a);
        return this;
    }

    public Graph<N> unlink(N a, N b) {
        if (links.containsKey(a)) {
            links.get(a).remove(b);
        }
        if (links.containsKey(b)) {
            links.get(b).remove(a);
        }
        return this;
    }

    /** takes a node out, and its links */
    public Graph<N> remove(N node) {
        Set<N> was = links.remove(node);
        if (was != null) {
            for (N other : was) {
                links.get(other).remove(node);
            }
        }
        return this;
    }

    public boolean contains(N node) {
        return links.containsKey(node);
    }

    public boolean isLinked(N a, N b) {
        return links.containsKey(a) && links.get(a).contains(b);
    }

    /** every node, in the order added */
    public Set<N> nodes() {
        return Collections.unmodifiableSet(links.keySet());
    }

    /** the nodes linked to node; empty for a node not in the graph */
    public Set<N> neighbours(N node) {
        Set<N> linked = links.get(node);
        return linked == null ? Collections.<N>emptySet() : Collections.unmodifiableSet(linked);
    }

    /** the nodes within hops links of node, nearest first - not node itself */
    public Set<N> neighbours(N node, int hops) {
        Set<N> found = new LinkedHashSet<N>();
        if (!links.containsKey(node)) {
            return found;
        }
        Set<N> seen = new LinkedHashSet<N>(Collections.singleton(node));
        List<N> ring = Collections.singletonList(node);
        for (int hop = 0; hop < hops && !ring.isEmpty(); hop++) {
            List<N> next = new ArrayList<N>();
            for (N at : ring) {
                for (N n : links.get(at)) {
                    if (seen.add(n)) {
                        found.add(n);
                        next.add(n);
                    }
                }
            }
            ring = next;
        }
        return found;
    }

    /** the fewest-hops path from a to b, both included (breadth first); empty if they aren't connected */
    public List<N> path(N a, N b) {
        if (!links.containsKey(a) || !links.containsKey(b)) {
            return Collections.emptyList();
        }
        Map<N, N> cameFrom = new HashMap<N, N>();
        cameFrom.put(a, a);
        Deque<N> queue = new ArrayDeque<N>(Collections.singleton(a));
        while (!queue.isEmpty()) {
            N at = queue.poll();
            if (at.equals(b)) {
                List<N> path = new ArrayList<N>();
                for (N step = b; !step.equals(a); step = cameFrom.get(step)) {
                    path.add(step);
                }
                path.add(a);
                Collections.reverse(path);
                return path;
            }
            for (N n : links.get(at)) {
                if (!cameFrom.containsKey(n)) {
                    cameFrom.put(n, at);
                    queue.add(n);
                }
            }
        }
        return Collections.emptyList();
    }

    public int size() {
        return links.size();
    }
}

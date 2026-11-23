package mizzen.components.plot.graph;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

import mizzen.components.AbstractComponentWrappper;
import mizzen.components.plot.Pen;
import mizzen.components.plot.PlotArea;
import mizzen.components.plot.PlotNavigation;
import mizzen.components.plot.RenderType;
import mizzen.components.plot.graph.force.CenterForce;
import mizzen.components.plot.graph.force.CollideForce;
import mizzen.components.plot.graph.force.Force;
import mizzen.components.plot.graph.force.ForceBody;
import mizzen.components.plot.graph.force.LinkForce;
import mizzen.components.plot.graph.force.ManyBodyForce;
import mizzen.components.plot.graph.force.SimLink;
import mizzen.components.plot.graph.force.Simulation;
import mizzen.components.plot.shape.RectangleShape;
import mizzen.components.plot.shape.Shape;
import mizzen.components.theme.Theme;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.ColorProvider;
import mizzen.events.EventBus;
import mizzen.events.EventHandler;
import mizzen.events.Registration;
import mizzen.geom.Dimension;
import mizzen.geom.Dimension2D;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Vec2;

/**
 * A Graph on screen, laid out by forces and moving live: each node its label, each link a line. Drag a node and the
 * others make room; let go and it stays where it was dropped (keepWhereDropped). A click on a node selects it and is
 * its one action (onActivate). Drag empty space to pan; zoom with navigationControls().
 * <pre>
 *     GraphView&lt;Device&gt; view = new GraphView&lt;Device&gt;(new Dimension.Simple(24, 84))
 *             .label(Device::name)
 *             .color((d) -&gt; view.drawingColor(d.rack()))        // a ColorProvider: the theme's by default
 *             .onActivate((d) -&gt; showDetails(d));
 *     view.show(network).start(eventBus);                            // laid out, ticking until it settles
 * </pre>
 * It draws and moves; what the graph means stays yours, through:
 * <pre>
 *     show(graph, nodes)       only these nodes (and the links between them): a filter, a node and its neighbours
 *     drawNode, label          how a node is drawn (a shape, an icon - NodeDrawer) and its label, or no label
 *     size                     how big a node is - from your data, from what draws it; default its label's box
 *     color, linkColor         a colour per node and link: dim what is not in your set, light up a path
 *     force(name, force)       its forces are "links", "repel", "centre", "collide" - replace, remove (null) or add
 *     bodyOf(node)             a node's ForceBody: hold it somewhere (setPinnedAt), read where it is
 *     onTick, onEnd            watch the simulation: after each tick, once settled
 *     onDraw                   draw more over the graph each time (overlays, rings round alarmed nodes)
 * </pre>
 * A node shown again keeps its place; one newly shown starts beside the shown nodes it is linked to - a graph revealed a
 * node at a time grows from where you are. Once the layout has mostly formed after a show, the view is fitted to it.
 */
public class GraphView<N> extends AbstractComponentWrappper<PlotArea> {

    /**
     * Draws a node at its place, in the plot's units, and gives back the shape a click or drag on it should find (null:
     * the node isn't clicked by its drawing - its label still is). What it looks like is the caller's: a shape by what
     * the node is, an icon, several shapes.
     * <pre>
     *     view.drawNode((pen, device, at) -&gt; {
     *         Shape&lt;?&gt; look = lookOf(device);                   // e.g. made once per device
     *         pen.save().translate(at.getX(), at.getY()).draw(look).restore();
     *         return look;
     *     });
     * </pre>
     */
    @FunctionalInterface
    public interface NodeDrawer<N> {
        Shape<?> draw(Pen pen, N node, Vec2<?> at);
    }

    private Graph<N> graph = new Graph<N>();
    private final Map<N, ForceBody.Simple<N>> bodies = new LinkedHashMap<N, ForceBody.Simple<N>>();
    private final Map<Shape<?>, N> byHandle = new IdentityHashMap<Shape<?>, N>();
    private final Map<Shape<?>, N> drawnAs = new IdentityHashMap<Shape<?>, N>();   // what drawNode gave back, this draw
    private final Map<N, Shape<?>> handles = new LinkedHashMap<N, Shape<?>>();
    private final List<SimLink<ForceBody.Simple<N>>> links = new ArrayList<SimLink<ForceBody.Simple<N>>>();
    private final Simulation<ForceBody.Simple<N>> sim = new Simulation<ForceBody.Simple<N>>();
    private final Set<N> kept = new HashSet<N>();

    private static final float FIT_AT = 0.1f;                 // the heat at which the view is fitted, after a show

    private Function<N, String> label = String::valueOf;     // null: no labels
    private NodeDrawer<N> drawNode = null;                    // null: a node is its label
    private Function<N, Dimension2D> size = null;             // null: its label's box
    private Function<N, ColorProvider> color = (n) -> drawingColor(0);
    private BiFunction<N, N, ColorProvider> linkColor = (a, b) -> drawingColor(5);
    private Consumer<N> onActivate = null;
    private Consumer<Pen> onDraw = null;
    private boolean keepWhereDropped = true;
    private float linkDistance = 12;
    private boolean fitted;
    private N selected;

    /** a graph view of this size, on a Braille grid */
    public GraphView(Dimension size) {
        this(size, RenderType.BRAILLE);
    }

    public GraphView(Dimension size, RenderType renderType) {
        super(null);
        setWrappedComponent(plotOn(renderType, size));
        sim.force("links", new LinkForce<ForceBody.Simple<N>>(links).distance(linkDistance))
           .force("repel", new ManyBodyForce().strength(-15).distanceMax(30))
           .force("centre", new CenterForce(Vec2.xy(0, 0)))
           .force("collide", new CollideForce());
        sim.onTick((te) -> {                                      // sizes for the next tick, the plot drawn
            if (!fitted && sim.getAlpha() < FIT_AT) {             // the layout mostly formed: the view fitted to it,
                fitted = true;                                    // while the last of the settling shows in it
                fit();
            }
            sizeLabels();
            getWrappedComponent().redraw();
        });
    }

    // ---- what is shown ------------------------------------------------------------------------------------------

    /** every node of the graph */
    public GraphView<N> show(Graph<N> graph) {
        return show(graph, graph.nodes());
    }

    /**
     * These nodes of the graph and the links between them: a filter, a node and its neighbours. A node already shown
     * keeps its place (and stays where it was dropped); a new one starts beside the shown nodes it is linked to.
     */
    public GraphView<N> show(Graph<N> graph, Collection<N> nodes) {
        this.graph = graph;
        Map<N, ForceBody.Simple<N>> was = new LinkedHashMap<N, ForceBody.Simple<N>>(bodies);
        bodies.clear();
        List<N> fresh = new ArrayList<N>();
        for (N node : nodes) {
            if (!graph.contains(node)) {
                continue;
            }
            ForceBody.Simple<N> body = was.get(node);
            if (body == null) {
                fresh.add(node);
            } else {
                bodies.put(node, body);
            }
        }
        for (N node : fresh) {
            bodies.put(node, new ForceBody.Simple<N>(node, startingPlace(node)));
        }
        kept.retainAll(bodies.keySet());
        if (selected != null && !bodies.containsKey(selected)) {
            selected = null;
        }
        handlesAndLinks();
        sizeLabels();
        sim.bodies(new ArrayList<ForceBody.Simple<N>>(bodies.values()));
        LinkForce<ForceBody.Simple<N>> linkForce = sim.getForce("links");
        if (linkForce != null) {
            linkForce.links(links);
        }
        fitted = false;
        sim.reheat(was.isEmpty() ? 1 : 0.5f);
        getWrappedComponent().redraw();
        return this;
    }

    /** the same nodes again, from the graph as it is now (after nodes or links were added or removed) */
    public GraphView<N> refresh() {
        return show(graph, new ArrayList<N>(bodies.keySet()));
    }

    public Graph<N> getGraph() {
        return graph;
    }

    /** the nodes on show */
    public Set<N> shown() {
        return Collections.unmodifiableSet(bodies.keySet());
    }

    /** a node's body: where it is, and to hold it somewhere (setPinnedAt); null if it isn't shown */
    public ForceBody.Simple<N> bodyOf(N node) {
        return bodies.get(node);
    }

    // a new node starts beside the shown nodes it is linked to (a little apart, the same way each run); none: on a
    // spiral round the middle of what is shown
    private Vec2<?> startingPlace(N node) {
        Vec2<?> sum = Vec2.xy(0, 0);
        int linked = 0;
        for (N n : graph.neighbours(node)) {
            ForceBody.Simple<N> body = bodies.get(n);
            if (body != null) {
                sum = sum.offsetAdd(body.where());
                linked++;
            }
        }
        Random random = new Random(node.hashCode());
        double angle = random.nextDouble() * 2 * Math.PI;
        if (linked > 0) {
            return sum.mul(1f / linked).add((float) (Math.cos(angle) * linkDistance / 2), (float) (Math.sin(angle) * linkDistance / 2));
        }
        double radius = linkDistance * Math.sqrt(0.5 + bodies.size());
        return Vec2.xy((float) (radius * Math.cos(angle)), (float) (radius * Math.sin(angle)));
    }

    private void handlesAndLinks() {
        byHandle.clear();
        handles.clear();
        for (N node : bodies.keySet()) {
            Shape<?> handle = new RectangleShape(new Rectangle.Simple(0, 0, 1, 1));   // what a click on its label finds
            byHandle.put(handle, node);
            handles.put(node, handle);
        }
        links.clear();
        List<N> on = new ArrayList<N>(bodies.keySet());
        for (int i = 0; i < on.size(); i++) {
            for (int j = i + 1; j < on.size(); j++) {
                if (graph.isLinked(on.get(i), on.get(j))) {
                    links.add(new SimLink<ForceBody.Simple<N>>(bodies.get(on.get(i)), bodies.get(on.get(j))));
                }
            }
        }
    }

    // each node's size, in the plot's units - what CollideForce keeps apart: size(..)'s, else its label's box
    private void sizeLabels() {
        for (Map.Entry<N, ForceBody.Simple<N>> e : bodies.entrySet()) {
            e.getValue().size(size != null ? size.apply(e.getKey()) : labelBox(e.getKey()));
        }
    }

    /** a node's label as a box in the plot's units, a space each side: the default size; ZERO without labels */
    public Dimension2D labelBox(N node) {
        if (label == null) {
            return Dimension2D.ZERO;
        }
        PlotArea plot = getWrappedComponent();
        return new Dimension2D.Simple((label.apply(node).length() + 2) * (float) plot.characterWidth(), (float) plot.characterHeight());
    }

    /** a character's width and height in the plot's units now (they change with the zoom): for sizes that hold text */
    public float characterWidth() {
        return (float) getWrappedComponent().characterWidth();
    }

    public float characterHeight() {
        return (float) getWrappedComponent().characterHeight();
    }

    // ---- how it looks ----------------------------------------------------------------------------------------------

    /** what each node's label says (default: toString); null: no labels - the nodes are what drawNode draws */
    public GraphView<N> label(Function<N, String> label) {
        this.label = label;
        return this;
    }

    /** draws each node (see NodeDrawer); its label, if any, goes under it. null: a node is its label */
    public GraphView<N> drawNode(NodeDrawer<N> drawNode) {
        this.drawNode = drawNode;
        getWrappedComponent().redraw();
        return this;
    }

    /**
     * How big each node is, in the plot's units: what keeps nodes apart (CollideForce). Asked as the layout runs - a
     * size holding text changes with the zoom (characterWidth). Default: its label's box (labelBox).
     */
    public GraphView<N> size(Function<N, Dimension2D> size) {
        this.size = size;
        return this;
    }

    /** each node's colour: a ColorProvider, e.g. drawingColor(i) or themeColor(Theme::dimColor) - asked at each draw */
    public GraphView<N> color(Function<N, ColorProvider> color) {
        this.color = color;
        return this;
    }

    /** each link's colour, given its two nodes */
    public GraphView<N> linkColor(BiFunction<N, N, ColorProvider> linkColor) {
        this.linkColor = linkColor;
        return this;
    }

    /** its theme's drawing colour i, asked for each time it is used: the same kind of colour in every theme */
    public ColorProvider drawingColor(int i) {
        return () -> getTheme().drawingColor(i);
    }

    /** any colour of its theme, asked for each time it is used: e.g. themeColor(Theme::dimColor) */
    public ColorProvider themeColor(Function<Theme, Color> themeColor) {
        return () -> themeColor.apply(getTheme());
    }

    /** more to draw over the graph, each time it is drawn, in the plot's units: overlays */
    public GraphView<N> onDraw(Consumer<Pen> onDraw) {
        this.onDraw = onDraw;
        return this;
    }

    /** a different grid: a new plot showing the same part of the numbers */
    public GraphView<N> renderType(RenderType renderType) {
        PlotArea was = getWrappedComponent();
        PlotArea now = plotOn(renderType, new Dimension.Simple(was.getHeight(), was.getWidth()));
        now.setVisibleRange(was.getXMin(), was.getXMax(), was.getYMin(), was.getYMax());
        setWrappedComponent(now);
        now.redraw();
        return this;
    }

    /**
     * The view fitted to every node's box, with room round it (a sixth of the graph's size each side): a graph that
     * shifts a little later - a node dragged, the rest making room - stays in view.
     */
    public GraphView<N> fit() {
        if (bodies.isEmpty()) {
            return this;
        }
        float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (ForceBody.Simple<N> body : bodies.values()) {
            float w = body.getSize().getWidth() / 2;
            float h = body.getSize().getHeight();
            x0 = Math.min(x0, body.where().getX() - w);
            x1 = Math.max(x1, body.where().getX() + w);
            y0 = Math.min(y0, body.where().getY() - h);
            y1 = Math.max(y1, body.where().getY() + h);
        }
        float mx = (x1 - x0) / 6;
        float my = (y1 - y0) / 6;
        List<Vec2<?>> corners = new ArrayList<Vec2<?>>();
        corners.add(Vec2.xy(x0 - mx, y0 - my));
        corners.add(Vec2.xy(x1 + mx, y1 + my));
        getWrappedComponent().fitTo(corners);
        getWrappedComponent().redraw();
        return this;
    }

    /** zoom, pan and scaling controls for its plot - e.g. a window's footer (made again after renderType) */
    public PlotNavigation navigationControls() {
        return getWrappedComponent().navigationControls();
    }

    public PlotArea getPlot() {
        return getWrappedComponent();
    }

    // ---- what the user does --------------------------------------------------------------------------------------

    /** a click on a node: it is selected, and this runs - its one action */
    public GraphView<N> onActivate(Consumer<N> onActivate) {
        this.onActivate = onActivate;
        return this;
    }

    /** the node clicked last; null: none */
    public N getSelected() {
        return selected;
    }

    public GraphView<N> select(N node) {
        this.selected = node;
        getWrappedComponent().redraw();
        return this;
    }

    /** true (the default): a node let go after a drag stays there - the layout is the user's; false: it settles */
    public GraphView<N> keepWhereDropped(boolean keep) {
        this.keepWhereDropped = keep;
        return this;
    }

    public boolean isKept(N node) {
        return kept.contains(node);
    }

    /** a node dropped by the user, let go: the forces take it again */
    public GraphView<N> release(N node) {
        if (kept.remove(node)) {
            bodies.get(node).setPinnedAt(null);
            sim.reheat(0.3f);
        }
        return this;
    }

    public GraphView<N> releaseAll() {
        for (N node : new ArrayList<N>(kept)) {
            release(node);
        }
        return this;
    }

    // ---- the simulation ------------------------------------------------------------------------------------------

    /** ticking on the event bus until it settles (and again whenever it is reheated) */
    public GraphView<N> start(EventBus eventBus) {
        sim.start(eventBus);
        return this;
    }

    public GraphView<N> stop() {
        sim.stop();
        return this;
    }

    /** a force by name - its own are "links", "repel", "centre", "collide" - replaced, removed (null) or added */
    public GraphView<N> force(String name, Force<? super ForceBody.Simple<N>> force) {
        sim.force(name, force);
        return this;
    }

    /** the distance its link force keeps linked nodes apart, in the plot's units (default 12) */
    public GraphView<N> linkDistance(float distance) {
        this.linkDistance = distance;
        LinkForce<ForceBody.Simple<N>> linkForce = sim.getForce("links");
        if (linkForce != null) {
            linkForce.distance(distance);
        }
        return this;
    }

    public Simulation<ForceBody.Simple<N>> getSimulation() {
        return sim;
    }

    /** warm again: moves to what changed (start must have been called for it to tick) */
    public GraphView<N> reheat() {
        sim.reheat(0.5f);
        return this;
    }

    /** after each tick on the event bus. Any number of watchers */
    public Registration onTick(EventHandler watcher) {
        return sim.onTick(watcher);
    }

    /** once the layout has settled */
    public Registration onEnd(EventHandler watcher) {
        return sim.onEnd(watcher);
    }

    // ---- the plot ----------------------------------------------------------------------------------------------------

    private PlotArea plotOn(RenderType renderType, Dimension size) {
        PlotArea plot = new PlotArea(size, renderType).scaling(PlotArea.Scaling.EQUAL)   // a circle looks round
                .setVisibleRange(-30, 30, -20, 20);
        plot.panByDrag(true);
        plot.onDraw((pen) -> draw(plot, pen));                   // drawn at once: before it is wrapped
        plot.onClick((click) -> {
            selected = nodeOf(click.shape());
            plot.redraw();
            if (selected != null && onActivate != null) {
                onActivate.accept(selected);
            }
        });
        plot.onDrag((drag) -> {
            N node = nodeOf(drag.shape());
            if (node == null) {
                return;
            }
            ForceBody.Simple<N> body = bodies.get(node);
            if (drag.phase() == PlotArea.Drag.Phase.STOP) {
                sim.alphaTarget(0);
                if (keepWhereDropped) {
                    kept.add(node);                               // held where it was put: the user's layout
                } else if (!kept.contains(node)) {
                    body.setPinnedAt(null);
                }
            } else {
                body.setPinnedAt(drag.at());
                sim.alphaTarget(0.3f).reheat(Math.max(sim.getAlpha(), 0.3f));
            }
        });
        return plot;
    }

    // the node a click or drag found: by its label, or by what drawNode drew
    private N nodeOf(Shape<?> shape) {
        if (shape == null) {
            return null;
        }
        N node = byHandle.get(shape);
        return node != null ? node : drawnAs.get(shape);
    }

    // the links, then every node (drawNode), then every label ([selected], kept*), then whatever onDraw adds
    private void draw(PlotArea plot, Pen pen) {
        double characterWidth = plot.characterWidth();
        for (SimLink<ForceBody.Simple<N>> link : links) {
            Vec2<?> a = link.getSource().where();
            Vec2<?> b = link.getTarget().where();
            pen.color(linkColor.apply(link.getSource().getData(), link.getTarget().getData()).getColor())
               .line(a.getX(), a.getY(), b.getX(), b.getY());
        }
        drawnAs.clear();
        if (drawNode != null) {                                   // every node, then every label: none drawn over a label
            for (Map.Entry<N, ForceBody.Simple<N>> e : bodies.entrySet()) {
                pen.color(color.apply(e.getKey()).getColor());
                Shape<?> drawn = drawNode.draw(pen, e.getKey(), e.getValue().where());
                if (drawn != null) {
                    drawnAs.put(drawn, e.getKey());
                }
            }
        }
        if (label != null) {
            for (Map.Entry<N, ForceBody.Simple<N>> e : bodies.entrySet()) {
                N node = e.getKey();
                Vec2<?> at = e.getValue().where();
                float labelY = drawNode == null ? at.getY()                          // the node is its label
                                                : at.getY() - e.getValue().getSize().getHeight() / 2;   // under it
                String text = (node.equals(selected) ? "[" + label.apply(node) + "]" : label.apply(node)) + (kept.contains(node) ? "*" : "");
                pen.color(color.apply(node).getColor())
                   .text(at.getX() - text.length() * characterWidth / 2, labelY, text, handles.get(node));
            }
        }
        if (onDraw != null) {
            onDraw.accept(pen);
        }
    }
}

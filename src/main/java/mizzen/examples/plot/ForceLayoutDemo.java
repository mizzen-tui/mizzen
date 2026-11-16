package mizzen.examples.plot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

import mizzen.app.TUIApp;
import mizzen.components.TextComponent;
import mizzen.components.WindowFrame;
import mizzen.components.composite.HorizontalPanel;
import mizzen.components.composite.VerticalPanel;
import mizzen.components.input.Button;
import mizzen.components.input.CheckBoxInput;
import mizzen.components.input.DisplayableValue;
import mizzen.components.input.DisplayableValue.SimpleDisplayValue;
import mizzen.components.input.DropdownListBox;
import mizzen.components.plot.Pen;
import mizzen.components.plot.PlotArea;
import mizzen.components.plot.RenderType;
import mizzen.components.plot.graph.force.AngleForce;
import mizzen.components.plot.graph.force.CenterForce;
import mizzen.components.plot.graph.force.CollideForce;
import mizzen.components.plot.graph.force.ForceBody;
import mizzen.components.plot.graph.force.LinkForce;
import mizzen.components.plot.graph.force.ManyBodyForce;
import mizzen.components.plot.graph.force.RadialForce;
import mizzen.components.plot.graph.force.SimLink;
import mizzen.components.plot.graph.force.Simulation;
import mizzen.components.plot.image.ImageViewerFactory;
import mizzen.components.plot.shape.RectangleShape;
import mizzen.components.plot.shape.Shape;
import mizzen.components.theme.Theme;
import mizzen.controlcodes.color.Color;
import mizzen.events.EventBus;
import mizzen.geom.Dimension;
import mizzen.geom.Dimension2D;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Vec2;

/**
 * Force layouts, ticking live, on a small data centre: two core routers, four spines, a pair of leaf switches in each
 * of four racks, hosts linked to both leaves of their rack, and a border router with a firewall. Three scenarios:
 * <pre>
 *     Star     one switch and twelve neighbours, a sector for each rack
 *     Fabric   the whole network, laid out freely: links pull, every node pushes every other - a hairball
 *     Walk     one device (the focus) and its neighbours, dimmed; click a dimmed one and it becomes the focus, its
 *              own neighbours dimmed round it - a big network seen a device at a time, the way a terminal can show it
 * </pre>
 * Drag a device and the others make room. With "Keep where dropped" on, it stays where it is let go (a * after its
 * name): held there, the simulation never moves it back. Release lets go of the device clicked, Release all of every
 * one. Click a device for its details. Drag empty space to pan; zoom with the controls under the plot.
 * <p/>
 * Each device is a ForceBody (ForceBody.Simple, holding the device); the simulation moves the bodies and ticks on the
 * app's event bus by itself, and the plot - a PlotArea, in its own units - is drawn again after each tick (onTick):
 * links as lines, each device's name centred on its body. A name's box is its size in those units, so names don't
 * overlap.
 */
public class ForceLayoutDemo {

    enum Kind { CORE, BORDER, FIREWALL, SPINE, LEAF, HOST }

    /** a device: its name, what it is, and its rack (switches above the racks have none) */
    static class Device {
        final String name;
        final Kind kind;
        final String rack;

        Device(String name, Kind kind, String rack) {
            this.name = name;
            this.kind = kind;
            this.rack = rack;
        }

        /** the sector it goes in round another device: its rack (a leaf), or what it is */
        String group() {
            return rack != null && kind == Kind.LEAF ? "rack " + rack : kind.name().toLowerCase();
        }
    }

    /** a device as the force layout moves it */
    static class Node extends ForceBody.Simple<Device> {
        Node(Device device, Vec2<?> at) {
            super(device, at);
        }
    }

    /** devices and the links between them (each link both ways) */
    static class Topology {
        final Map<Device, Set<Device>> links = new LinkedHashMap<Device, Set<Device>>();

        Device add(String name, Kind kind, String rack) {
            Device device = new Device(name, kind, rack);
            links.put(device, new LinkedHashSet<Device>());
            return device;
        }

        void link(Device a, Device b) {
            links.get(a).add(b);
            links.get(b).add(a);
        }

        void remove(Device device) {
            for (Device other : links.remove(device)) {
                links.get(other).remove(device);
            }
        }

        Set<Device> neighbours(Device device) {
            return links.get(device);
        }

        Device named(String name) {
            for (Device device : links.keySet()) {
                if (device.name.equals(name)) {
                    return device;
                }
            }
            return null;
        }
    }

    /** cores over spines over leaves; each host on both leaves of its rack; a border router and firewall on the cores */
    static Topology dataCentre() {
        Topology t = new Topology();
        Device[] cores = { t.add("core-1", Kind.CORE, null), t.add("core-2", Kind.CORE, null) };
        Device border = t.add("border-1", Kind.BORDER, null);
        t.link(border, t.add("fw-1", Kind.FIREWALL, null));
        List<Device> spines = new ArrayList<Device>();
        for (int i = 1; i <= 4; i++) {
            Device spine = t.add("spine-" + i, Kind.SPINE, null);
            spines.add(spine);
            for (Device core : cores) {
                t.link(core, spine);
            }
        }
        for (Device core : cores) {
            t.link(core, border);
        }
        for (String rack : new String[] { "A", "B", "C", "D" }) {
            Device[] leaves = { t.add("leaf-" + rack + "1", Kind.LEAF, rack), t.add("leaf-" + rack + "2", Kind.LEAF, rack) };
            for (Device leaf : leaves) {
                for (Device spine : spines) {
                    t.link(spine, leaf);
                }
            }
            for (int h = 1; h <= 3; h++) {
                Device host = t.add("host-" + rack + h, Kind.HOST, rack);
                for (Device leaf : leaves) {
                    t.link(leaf, host);
                }
            }
        }
        return t;
    }

    static Topology star() {
        Topology t = new Topology();
        Device hub = t.add("spine-1", Kind.SPINE, null);
        String[] racks = { "A", "B", "C" };
        for (int i = 0; i < 12; i++) {
            String rack = racks[i % 3];
            t.link(hub, t.add(String.format("leaf-%02d%s", i + 1, rack), Kind.LEAF, rack));
        }
        return t;
    }

    enum Scenario { STAR, FABRIC, WALK }

    // ---- the graph on show ---------------------------------------------------------------------------------------

    /** the devices on show, their bodies in the simulation, and how the plot finds a body from a click */
    static class Shown {
        final Topology topology;
        final Scenario scenario;
        Device centre;                                           // Star and Walk: the device in the middle
        final List<Device> trail = new ArrayList<Device>();     // Walk: the devices walked from, for Back
        final Map<Device, Node> nodes = new LinkedHashMap<Device, Node>();
        final Map<Shape<?>, Node> byHandle = new IdentityHashMap<Shape<?>, Node>();
        final Map<Node, Shape<?>> handles = new IdentityHashMap<Node, Shape<?>>();
        final List<SimLink<Node>> links = new ArrayList<SimLink<Node>>();
        final Set<Device> kept = new HashSet<Device>();          // dropped by the user: held where they were put
        final Simulation<Node> sim = new Simulation<Node>();
        Node selected;
        boolean fitted;                                          // the view fitted to it since it was last laid out

        Shown(Scenario scenario, Topology topology, Device centre) {
            this.scenario = scenario;
            this.topology = topology;
            this.centre = centre;
        }

        boolean ego() {
            return centre != null;
        }

        boolean isCentre(Node node) {
            return ego() && node.getData() == centre;
        }

        boolean isKept(Node node) {
            return kept.contains(node.getData());
        }

        /** let go of a body the user put somewhere: the forces take it again (a centre stays in the middle) */
        void release(Node node) {
            kept.remove(node.getData());
            node.setPinnedAt(isCentre(node) ? Vec2.xy(0, 0) : null);
        }
    }

    static final float RING = 18;                                // the neighbours' ring, in the plot's units
    static final Vec2<?> MIDDLE = Vec2.xy(0, 0);

    public static void main(String[] args) throws IOException {

        new TUIApp(args)
                .setEmptyChar(' ')
                .setDefaultMainApplicationPanel()
                .confirmOnExit()
                .setOnReadyStart((tApp) -> {

                    Shown[] shown = { null };
                    TextComponent status = new TextComponent(" ");
                    status.setThemeColor(Theme::dialogColor);
                    TextComponent details = new TextComponent(" Click a device ");
                    CheckBoxInput keep = new CheckBoxInput();
                    keep.setValue(true);

                    Runnable refresh = () -> {
                        details.setTextAndResize(detailsOf(shown[0]));
                        status.setTextAndResize(statusOf(shown[0]));
                    };

                    PlotArea[] plot = { null };                           // made again when the render type changes
                    Function<RenderType, PlotArea> makePlot = (renderType) -> {
                        Dimension size = plot[0] == null ? new Dimension.Simple(24, 84)          // a new grid: the same size
                                       : new Dimension.Simple(plot[0].getHeight(), plot[0].getWidth());
                        PlotArea p = new PlotArea(size, renderType).scaling(PlotArea.Scaling.EQUAL);   // a ring looks round
                        p.onDraw((pen) -> draw(shown[0], pen, p.getTheme().dimColor(), p.characterWidth()));
                        p.panByDrag(true);                                // drag empty space: move the view

                        // a click: in the walk, a dimmed device becomes the focus; anything else, its details
                        p.onClick((click) -> {
                            Shown s = shown[0];
                            Node node = click.shape() == null ? null : s.byHandle.get(click.shape());
                            if (s.scenario == Scenario.WALK && node != null && !s.isCentre(node)) {
                                s.trail.add(s.centre);
                                walkTo(s, node.getData());
                                s.selected = s.nodes.get(s.centre);
                            } else {
                                s.selected = node;
                            }
                            refresh.run();
                            p.redraw();
                        });

                        // a drag: held where the mouse is, the others make room; let go and it stays (kept) or settles
                        p.onDrag((drag) -> {
                            Shown s = shown[0];
                            Node node = s.byHandle.get(drag.shape());
                            if (node == null) {
                                return;
                            }
                            if (drag.phase() == PlotArea.Drag.Phase.STOP) {
                                s.sim.alphaTarget(0);
                                if (Boolean.TRUE.equals(keep.getValue())) {
                                    s.kept.add(node.getData());           // the user's layout: held where it was put
                                } else if (!s.isKept(node)) {
                                    s.release(node);
                                }
                                refresh.run();
                            } else {
                                node.setPinnedAt(drag.at());
                                s.sim.alphaTarget(0.3f).reheat(Math.max(s.sim.getAlpha(), 0.3f));
                            }
                        });
                        return p;
                    };
                    plot[0] = makePlot.apply(RenderType.BRAILLE);
                    EventBus bus = tApp.getEventBus();

                    // each name's box, in the plot's units: what CollideForce keeps apart
                    Runnable sizeNames = () -> {
                        for (Node node : shown[0].nodes.values()) {
                            node.size(new Dimension2D.Simple((node.getData().name.length() + 2) * (float) plot[0].characterWidth(),
                                                             (float) plot[0].characterHeight()));
                        }
                    };

                    // the scenarios
                    @SuppressWarnings("unchecked")
                    DisplayableValue<Scenario>[] scenarios = new DisplayableValue[] {
                            new SimpleDisplayValue<Scenario>("Star", Scenario.STAR),
                            new SimpleDisplayValue<Scenario>("Fabric", Scenario.FABRIC),
                            new SimpleDisplayValue<Scenario>("Walk", Scenario.WALK) };
                    DropdownListBox<Scenario> scenario = new DropdownListBox<Scenario>(scenarios);
                    scenario.setSelectedValue(Scenario.STAR);
                    Runnable start = () -> {
                        if (shown[0] != null) {
                            shown[0].sim.stop();                          // the last scenario's simulation off the bus
                        }
                        Scenario chosen = scenario.getValue() == null ? Scenario.STAR : scenario.getValue();
                        Shown s;
                        if (chosen == Scenario.FABRIC) {
                            s = new Shown(chosen, dataCentre(), null);
                            plot[0].showing(-45, 45, -28, 28);
                        } else {
                            Topology t = chosen == Scenario.STAR ? star() : dataCentre();
                            s = new Shown(chosen, t, t.named("spine-1"));
                            plot[0].showing(-32, 32, -22, 22);
                        }
                        shown[0] = s;
                        // after each tick: names sized, the plot drawn again, the status; settled: the view fitted
                        s.sim.onTick((te) -> {
                            sizeNames.run();
                            plot[0].redraw();
                            status.setTextAndResize(statusOf(s));
                        });
                        s.sim.onEnd((te) -> {
                            if (!s.fitted) {                              // the view fitted to every name ...
                                s.fitted = true;
                                plot[0].fitTo(corners(s));
                                s.sim.reheat(0.2f);                       // ... a new zoom: names a new size - room for them
                            }
                            status.setTextAndResize(statusOf(s));
                        });
                        lay(s);
                        sizeNames.run();
                        s.sim.start(bus);
                        refresh.run();
                        plot[0].redraw();
                    };
                    scenario.onChange((te) -> start.run());

                    Button back = new Button("Back");
                    back.onChange((te) -> {
                        Shown s = shown[0];
                        if (s.scenario == Scenario.WALK && !s.trail.isEmpty()) {
                            walkTo(s, s.trail.remove(s.trail.size() - 1));
                            s.selected = s.nodes.get(s.centre);
                            refresh.run();
                        }
                    });
                    Button release = new Button("Release");
                    release.onChange((te) -> {
                        Shown s = shown[0];
                        if (s.selected != null && s.isKept(s.selected)) {
                            s.release(s.selected);
                            s.sim.reheat(0.3f);
                            refresh.run();
                        }
                    });
                    Button releaseAll = new Button("Release all");
                    releaseAll.onChange((te) -> {
                        Shown s = shown[0];
                        for (Node node : s.nodes.values()) {
                            if (s.isKept(node)) {
                                s.release(node);
                            }
                        }
                        s.sim.reheat(0.5f);
                        refresh.run();
                    });
                    Button delete = new Button("Delete");
                    delete.onChange((te) -> {
                        Shown s = shown[0];
                        if (s.selected != null && !s.isCentre(s.selected)) {
                            s.topology.remove(s.selected.getData());
                            s.selected = null;
                            lay(s);
                            refresh.run();
                        }
                    });
                    Button shake = new Button("Shake");
                    shake.onChange((te) -> {
                        Shown s = shown[0];
                        Random random = new Random();
                        for (Node node : s.nodes.values()) {
                            if (!node.isPinned()) {                       // held ones stay where they are
                                node.putAt(node.where().add((float) random.nextGaussian() * 3, (float) random.nextGaussian() * 3));
                            }
                        }
                        s.sim.reheat();
                    });

                    WindowFrame graph = new WindowFrame("Click a device; drag it; drag empty space to pan", plot[0]);
                    graph.setFooterPanel(plot[0].navigationControls());
                    graph.setFooterOnBorder(status);                  // the status on the window's bottom line

                    // the render type: a new plot on that grid, showing the same part of the numbers
                    DropdownListBox<RenderType> render = new DropdownListBox<RenderType>(ImageViewerFactory.imageRenderTypeOptions());
                    render.setSelectedValue(RenderType.BRAILLE);
                    render.onChange((te) -> {
                        PlotArea was = plot[0];
                        PlotArea now = makePlot.apply(render.getValue());
                        now.showing(was.getXMin(), was.getXMax(), was.getYMin(), was.getYMax());
                        plot[0] = now;
                        graph.setChild(now);
                        graph.setFooterPanel(now.navigationControls());
                        now.redraw();
                    });

                    VerticalPanel side = new VerticalPanel().setVerticalSpacer(1);
                    side.add(details);
                    side.add(new HorizontalPanel().setHorizontalSpacer(1).add(back).add(release).add(delete));
                    WindowFrame device = new WindowFrame("Device", side);

                    // Shake first: focus starts on it - a dropdown opens its list when focus arrives
                    HorizontalPanel top = new HorizontalPanel().setHorizontalSpacer(2).add(shake)
                            .add(new TextComponent("Scenario")).add(scenario).add(new TextComponent("Render")).add(render)
                            .add(new HorizontalPanel().setHorizontalSpacer(1).add(keep).add(new TextComponent("Keep where dropped")))
                            .add(releaseAll);

                    // the windows straight on the main panel: drag them by their titles, resize them by their corners (a
                    // panel around them would place them itself)
                    tApp.getMainApplicationPanel().add(0, 0, top);
                    tApp.getMainApplicationPanel().add(1, 0, graph);
                    tApp.getMainApplicationPanel().add(1, graph.getWidth() + 1, device);
                    start.run();
                })
                .start();
    }

    /**
     * The links first, then each device's name over them, centred on its body (characterWidth: a character's width in
     * the plot's units): [selected], kept*. In the walk, all but the focus are dimmed - the ones to click next.
     */
    static void draw(Shown s, Pen pen, Color dim, double characterWidth) {
        if (s == null) {
            return;
        }
        boolean walk = s.scenario == Scenario.WALK;
        for (SimLink<Node> link : s.links) {
            Vec2<?> a = link.getSource().where();
            Vec2<?> b = link.getTarget().where();
            (walk ? pen.color(dim) : pen.drawingColor(5)).line(a.getX(), a.getY(), b.getX(), b.getY());
        }
        for (Node node : s.nodes.values()) {
            Device device = node.getData();
            String name = (node == s.selected ? "[" + device.name + "]" : device.name) + (s.isKept(node) ? "*" : "");
            Vec2<?> at = node.where();
            (walk && !s.isCentre(node) ? pen.color(dim) : pen.drawingColor(colourOf(device)))
               .text(at.getX() - name.length() * characterWidth / 2, at.getY(), name, s.handles.get(node));
        }
    }

    static int colourOf(Device device) {
        if (device.rack == null) {
            return 4;
        }
        return "A".equals(device.rack) ? 0 : "B".equals(device.rack) ? 1 : "C".equals(device.rack) ? 2 : 3;
    }

    // ---- laying out ----------------------------------------------------------------------------------------------

    /** everything, or the centre and its neighbours: bodies, links and forces for what is shown */
    static void lay(Shown s) {
        if (s.ego()) {
            walkTo(s, s.centre);
            return;
        }
        Map<Device, Node> was = new LinkedHashMap<Device, Node>(s.nodes);
        s.nodes.clear();
        int[] across = new int[Kind.values().length];
        for (Device device : s.topology.links.keySet()) {         // a first place by what it is: cores up, hosts down
            Node node = was.get(device);
            if (node == null) {
                int layer = device.kind.ordinal();
                node = new Node(device, Vec2.xy((across[layer]++ % 9 - 4) * 9, 20 - layer * 8));
            }
            s.nodes.put(device, node);
        }
        linkAndHandle(s, false);
        for (SimLink<Node> link : s.links) {                     // a host close to its leaf; switches further apart
            boolean host = link.getSource().getData().kind == Kind.HOST || link.getTarget().getData().kind == Kind.HOST;
            link.distance(host ? 7 : 14);
        }
        s.fitted = false;
        s.sim.bodies(new ArrayList<Node>(s.nodes.values()))
             .force("links", new LinkForce<Node>(s.links))
             .force("repel", new ManyBodyForce().strength(-15).distanceMax(30))
             .force("centre", new CenterForce(MIDDLE))
             .force("collide", new CollideForce())
             .force("ring", null)
             .force("sectors", null)
             .reheat();
    }

    /**
     * The centre and its neighbours: the centre held in the middle, the neighbours on a ring, a sector for each group
     * (rack, or what it is). A device already on show keeps its place - and stays kept - if that place is in its
     * sector; a new one starts in its own: names can't pass each other round the ring (CollideForce), so one started
     * elsewhere would stay.
     */
    static void walkTo(Shown s, Device centre) {
        Map<Device, Node> was = new LinkedHashMap<Device, Node>(s.nodes);
        Node oldCentreNode = was.get(centre);
        Vec2<?> shift = oldCentreNode == null ? MIDDLE : oldCentreNode.where();     // the new centre goes to the middle
        s.centre = centre;
        s.nodes.clear();

        List<String> groups = new ArrayList<String>(new TreeSet<String>(groupsOf(s, centre)));
        Node hub = new Node(centre, MIDDLE);
        hub.setPinnedAt(MIDDLE);
        s.kept.remove(centre);
        s.nodes.put(centre, hub);
        Random random = new Random(centre.name.hashCode());
        Set<Device> stillKept = new HashSet<Device>();
        for (Device device : s.topology.neighbours(centre)) {
            double sector = sector(groups, device.group());
            Node before = was.get(device);
            Node node;
            Vec2<?> recentred = before == null ? null : before.where().sub(shift);
            if (recentred != null && near(Math.atan2(recentred.getY(), recentred.getX()), sector, Math.PI / groups.size())) {
                node = new Node(device, recentred);                                 // where it was, re-centred
                if (s.kept.contains(device)) {
                    node.setPinnedAt(recentred);
                    stillKept.add(device);
                }
            } else {
                double at = sector + (random.nextDouble() - 0.5) * 0.8;
                node = new Node(device, Vec2.xy((float) (RING * Math.cos(at)), (float) (RING * Math.sin(at))));
            }
            s.nodes.put(device, node);
        }
        s.kept.retainAll(stillKept);
        if (s.selected != null) {
            s.selected = s.nodes.get(s.selected.getData());
        }
        linkAndHandle(s, true);
        s.fitted = false;
        s.sim.bodies(new ArrayList<Node>(s.nodes.values()))
             .force("links", new LinkForce<Node>(s.links).distance(RING))
             .force("ring", new RadialForce<Node>(MIDDLE, (n) -> n == hub ? Double.NaN : RING).strength(0.3f))
             .force("sectors", new AngleForce<Node>(MIDDLE, (n) -> n == hub ? Double.NaN : sector(groups, n.getData().group())).strength(0.05f))
             .force("repel", new ManyBodyForce().strength(-10))
             .force("centre", null)
             .force("collide", new CollideForce())
             .reheat();
    }

    /** the corners of every name's box: what the view is fitted to, so no name is cut off */
    static List<Vec2<?>> corners(Shown s) {
        List<Vec2<?>> corners = new ArrayList<Vec2<?>>();
        for (Node node : s.nodes.values()) {
            float w = node.getSize().getWidth() / 2;
            float h = node.getSize().getHeight();
            corners.add(node.where().add(-w, -h));
            corners.add(node.where().add(w, h));
        }
        return corners;
    }

    static Set<String> groupsOf(Shown s, Device centre) {
        Set<String> groups = new LinkedHashSet<String>();
        for (Device device : s.topology.neighbours(centre)) {
            groups.add(device.group());
        }
        return groups;
    }

    /** a group's angle: the groups evenly round the ring, the first at the top */
    static double sector(List<String> groups, String group) {
        return Math.PI / 2 + groups.indexOf(group) * 2 * Math.PI / Math.max(1, groups.size());
    }

    static boolean near(double angle, double to, double within) {
        double off = Math.atan2(Math.sin(angle - to), Math.cos(angle - to));
        return Math.abs(off) < within;
    }

    /** a link for each pair on show (once each), and a handle for each body: what a click or drag finds it by */
    static void linkAndHandle(Shown s, boolean fromCentreOnly) {
        s.links.clear();
        s.byHandle.clear();
        s.handles.clear();
        for (Node node : s.nodes.values()) {
            Shape<?> handle = new RectangleShape(new Rectangle.Simple(0, 0, 1, 1));
            s.byHandle.put(handle, node);
            s.handles.put(node, handle);
        }
        List<Device> on = new ArrayList<Device>(s.nodes.keySet());
        for (int i = 0; i < on.size(); i++) {
            for (int j = i + 1; j < on.size(); j++) {
                Device a = on.get(i);
                Device b = on.get(j);
                if (s.topology.neighbours(a).contains(b)) {
                    SimLink<Node> link = new SimLink<Node>(s.nodes.get(a), s.nodes.get(b));
                    if (fromCentreOnly && a != s.centre && b != s.centre) {
                        link.strength(0);                        // between two neighbours: drawn, but doesn't pull
                    }
                    s.links.add(link);
                }
            }
        }
    }

    // ---- what the text says --------------------------------------------------------------------------------------

    static String detailsOf(Shown s) {
        if (s == null || s.selected == null) {
            return s != null && s.scenario == Scenario.WALK ? " Click a dimmed device \n to walk to it " : " Click a device \n for its details ";
        }
        Device device = s.selected.getData();
        List<String> names = new ArrayList<String>();
        for (Device n : s.topology.neighbours(device)) {
            names.add(n.name);
        }
        Collections.sort(names);
        StringBuilder sb = new StringBuilder();
        sb.append(' ').append(device.name).append(" \n");
        sb.append(' ').append(device.kind.name().toLowerCase()).append(device.rack == null ? "" : ", rack " + device.rack).append(" \n");
        sb.append(' ').append(names.size()).append(" links").append(s.isKept(s.selected) ? ", kept where dropped" : "").append(" \n");
        for (int i = 0; i < names.size() && i < 8; i++) {
            sb.append("   ").append(names.get(i)).append(" \n");
        }
        if (names.size() > 8) {
            sb.append("   ... ").append(names.size() - 8).append(" more \n");
        }
        return sb.toString();
    }

    static String statusOf(Shown s) {
        StringBuilder sb = new StringBuilder(" ");
        if (s.scenario == Scenario.WALK) {                      // the last steps: a status too wide isn't drawn
            int from = Math.max(0, s.trail.size() - 3);
            sb.append(from > 0 ? "... > " : "");
            for (Device d : s.trail.subList(from, s.trail.size())) {
                sb.append(d.name).append(" > ");
            }
            sb.append(s.centre.name).append("  ");
        }
        sb.append(s.nodes.size()).append(" of ").append(s.topology.links.size()).append(" devices  ");
        if (!s.kept.isEmpty()) {
            sb.append(s.kept.size()).append(" kept  ");
        }
        sb.append(s.sim.isSettled() ? "settled" : String.format("alpha %.2f", s.sim.getAlpha())).append(' ');
        return sb.toString();
    }
}

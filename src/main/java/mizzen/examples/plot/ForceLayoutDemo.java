package mizzen.examples.plot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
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
import mizzen.components.plot.graph.force.LinkForce;
import mizzen.components.plot.graph.force.ManyBodyForce;
import mizzen.components.plot.graph.force.RadialForce;
import mizzen.components.plot.graph.force.SimLink;
import mizzen.components.plot.graph.force.SimNode;
import mizzen.components.plot.graph.force.Simulation;
import mizzen.components.plot.image.ImageViewerFactory;
import mizzen.components.plot.shape.RectangleShape;
import mizzen.components.plot.shape.Shape;
import mizzen.components.theme.Theme;
import mizzen.controlcodes.color.Color;
import mizzen.events.OnIdleEventEventHandler;
import mizzen.geom.Dimension;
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
 * Drag a device and the others make room. With "Keep where dropped" on, it stays where it is let go (sticky, a *
 * after its name): the simulation never moves it back. Release frees the device clicked, Release all every one.
 * Click a device for its details. Drag empty space to pan; zoom with the controls under the plot.
 * <p/>
 * The forces (mizzen.components.plot.graph.force) are plain numbers, drawn here in a PlotArea's own units: links as
 * lines, each device's name centred on its node. A name's box is its size in those units, so names don't overlap.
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

        /** the sector it goes in around another device: its rack (a leaf), or what it is */
        String group() {
            return rack != null && kind == Kind.LEAF ? "rack " + rack : kind.name().toLowerCase();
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

    /** the devices on show, their nodes in the simulation, and how the plot finds a node from a click */
    static class Shown {
        final Topology topology;
        final Scenario scenario;
        Device centre;                                           // Star and Walk: the device in the middle
        final List<Device> trail = new ArrayList<Device>();     // Walk: the devices walked from, for Back
        final Map<Device, SimNode> nodes = new LinkedHashMap<Device, SimNode>();
        final Map<Shape<?>, SimNode> byHandle = new IdentityHashMap<Shape<?>, SimNode>();
        final Map<SimNode, Shape<?>> handles = new IdentityHashMap<SimNode, Shape<?>>();
        final List<SimLink> links = new ArrayList<SimLink>();
        final Simulation sim = new Simulation();
        SimNode selected;
        boolean fitted;                                          // the view fitted to it since it was last laid out

        Shown(Scenario scenario, Topology topology, Device centre) {
            this.scenario = scenario;
            this.topology = topology;
            this.centre = centre;
        }

        boolean ego() {
            return centre != null;
        }

        Device deviceOf(SimNode node) {
            return node.getData();
        }

        boolean isCentre(SimNode node) {
            return ego() && deviceOf(node) == centre;
        }
    }

    static final double RING = 18;                               // the neighbours' ring, in the plot's units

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
                            SimNode node = click.shape() == null ? null : s.byHandle.get(click.shape());
                            if (s.scenario == Scenario.WALK && node != null && !s.isCentre(node)) {
                                s.trail.add(s.centre);
                                walkTo(s, s.deviceOf(node));
                                s.selected = s.nodes.get(s.centre);
                            } else {
                                s.selected = node;
                            }
                            refresh.run();
                            p.redraw();
                        });

                        // a drag: held where the mouse is, the others make room; let go and it stays (sticky) or settles
                        p.onDrag((drag) -> {
                            Shown s = shown[0];
                            SimNode node = s.byHandle.get(drag.shape());
                            if (node == null) {
                                return;
                            }
                            if (drag.phase() == PlotArea.Drag.Phase.STOP) {
                                s.sim.alphaTarget(0);
                                if (Boolean.TRUE.equals(keep.getValue())) {
                                    node.stick();                         // the user's layout: the simulation leaves it
                                } else if (!node.isSticky() && !s.isCentre(node)) {
                                    node.unpin();
                                }
                                refresh.run();
                            } else {
                                node.pin(drag.at().getX(), drag.at().getY());
                                s.sim.alphaTarget(0.3).reheat(Math.max(s.sim.getAlpha(), 0.3));
                            }
                        });
                        return p;
                    };
                    plot[0] = makePlot.apply(RenderType.BRAILLE);

                    // a tick each 40 ms while it is warm: the simulation, then the plot drawn again
                    tApp.getEventBus().appendIdleEventHandler(new OnIdleEventEventHandler.RepeatingInterval(40, (te) -> {
                        Shown s = shown[0];
                        if (s == null || s.sim.isSettled()) {
                            return;
                        }
                        for (SimNode node : s.nodes.values()) {          // each name's box, in the plot's units
                            node.size((s.deviceOf(node).name.length() + 2) * plot[0].characterWidth(), plot[0].characterHeight());
                        }
                        s.sim.tick();
                        if (s.sim.isSettled() && !s.fitted) {             // settled: the view fitted to every name
                            s.fitted = true;
                            plot[0].fitTo(corners(s));
                            s.sim.reheat(0.2);                            // a new zoom: names a new size - room for them
                        }
                        plot[0].redraw();
                        status.setTextAndResize(statusOf(s));
                    }));

                    // the scenarios
                    @SuppressWarnings("unchecked")
                    DisplayableValue<Scenario>[] scenarios = new DisplayableValue[] {
                            new SimpleDisplayValue<Scenario>("Star", Scenario.STAR),
                            new SimpleDisplayValue<Scenario>("Fabric", Scenario.FABRIC),
                            new SimpleDisplayValue<Scenario>("Walk", Scenario.WALK) };
                    DropdownListBox<Scenario> scenario = new DropdownListBox<Scenario>(scenarios);
                    scenario.setSelectedValue(Scenario.STAR);
                    Runnable start = () -> {
                        Scenario chosen = scenario.getValue() == null ? Scenario.STAR : scenario.getValue();
                        if (chosen == Scenario.FABRIC) {
                            shown[0] = new Shown(chosen, dataCentre(), null);
                            plot[0].showing(-45, 45, -28, 28);
                        } else {
                            Topology t = chosen == Scenario.STAR ? star() : dataCentre();
                            shown[0] = new Shown(chosen, t, t.named("spine-1"));
                            plot[0].showing(-32, 32, -22, 22);
                        }
                        lay(shown[0]);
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
                        if (s.selected != null && s.selected.isSticky()) {
                            s.selected.release();
                            if (s.isCentre(s.selected)) {
                                s.selected.pin(0, 0);                     // the centre stays in the middle
                            }
                            s.sim.reheat(0.3);
                            refresh.run();
                        }
                    });
                    Button releaseAll = new Button("Release all");
                    releaseAll.onChange((te) -> {
                        Shown s = shown[0];
                        for (SimNode node : s.nodes.values()) {
                            if (node.isSticky()) {
                                node.release();
                                if (s.isCentre(node)) {
                                    node.pin(0, 0);
                                }
                            }
                        }
                        s.sim.reheat(0.5);
                        refresh.run();
                    });
                    Button delete = new Button("Delete");
                    delete.onChange((te) -> {
                        Shown s = shown[0];
                        if (s.selected != null && !s.isCentre(s.selected)) {
                            s.topology.remove(s.deviceOf(s.selected));
                            s.selected = null;
                            lay(s);
                            refresh.run();
                        }
                    });
                    Button shake = new Button("Shake");
                    shake.onChange((te) -> {
                        Shown s = shown[0];
                        Random random = new Random();
                        for (SimNode node : s.nodes.values()) {
                            if (!node.isPinned()) {                       // sticky ones stay where they were put
                                node.moveTo(node.getX() + random.nextGaussian() * 3, node.getY() + random.nextGaussian() * 3);
                            }
                        }
                        s.sim.reheat();
                    });

                    WindowFrame graph = new WindowFrame("Click a device; drag it; drag empty space to pan", plot[0]);
                    graph.setFooterPanel(plot[0].navigationControls());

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
                    tApp.getMainApplicationPanel().add(1, 0, status);                 // the walk's trail can grow long
                    tApp.getMainApplicationPanel().add(2, 0, graph);
                    tApp.getMainApplicationPanel().add(2, graph.getWidth() + 1, device);
                    start.run();
                })
                .start();
    }

    /**
     * The links first, then each device's name over them, centred on its node (characterWidth: a character's width
     * in the plot's units): [selected], sticky*. In the walk, all but the focus are dimmed - the ones to click next.
     */
    static void draw(Shown s, Pen pen, Color dim, double characterWidth) {
        if (s == null) {
            return;
        }
        boolean walk = s.scenario == Scenario.WALK;
        for (SimLink link : s.links) {
            (walk ? pen.color(dim) : pen.drawingColor(5)).line(link.getSource().getX(), link.getSource().getY(),
                                                                link.getTarget().getX(), link.getTarget().getY());
        }
        for (SimNode node : s.nodes.values()) {
            Device device = s.deviceOf(node);
            String name = (node == s.selected ? "[" + device.name + "]" : device.name) + (node.isSticky() ? "*" : "");
            (walk && !s.isCentre(node) ? pen.color(dim) : pen.drawingColor(colourOf(device)))
               .text(node.getX() - name.length() * characterWidth / 2, node.getY(), name, s.handles.get(node));
        }
    }

    static int colourOf(Device device) {
        if (device.rack == null) {
            return 4;
        }
        return "A".equals(device.rack) ? 0 : "B".equals(device.rack) ? 1 : "C".equals(device.rack) ? 2 : 3;
    }

    // ---- laying out ----------------------------------------------------------------------------------------------

    /** everything, or the centre and its neighbours: nodes, links and forces for what is shown */
    static void lay(Shown s) {
        if (s.ego()) {
            walkTo(s, s.centre);
            return;
        }
        Map<Device, SimNode> was = new LinkedHashMap<Device, SimNode>(s.nodes);
        s.nodes.clear();
        int[] across = new int[Kind.values().length];
        for (Device device : s.topology.links.keySet()) {         // a first place by what it is: cores up, hosts down
            SimNode node = was.get(device);
            if (node == null) {
                int layer = device.kind.ordinal();
                node = new SimNode((across[layer]++ % 9 - 4) * 9, 20 - layer * 8).setData(device);
            }
            s.nodes.put(device, node);
        }
        linkAndHandle(s, false);
        for (SimLink link : s.links) {                           // a host close to its leaf; switches further apart
            boolean host = ((Device) link.getSource().getData()).kind == Kind.HOST || ((Device) link.getTarget().getData()).kind == Kind.HOST;
            link.distance(host ? 7 : 14);
        }
        s.fitted = false;
        s.sim.nodes(new ArrayList<SimNode>(s.nodes.values()))
             .force("links", new LinkForce(s.links))
             .force("repel", new ManyBodyForce().strength(-15).distanceMax(30))
             .force("centre", new CenterForce(0, 0))
             .force("collide", new CollideForce())
             .force("ring", null)
             .force("sectors", null)
             .reheat();
    }

    /**
     * The centre and its neighbours: the centre pinned in the middle, the neighbours on a ring, a sector for each
     * group (rack, or what it is). A device already on show keeps its place - and stays sticky - if that place is in
     * its sector; a new one starts in its own: names can't pass each other round the ring (CollideForce), so one
     * started elsewhere would stay.
     */
    static void walkTo(Shown s, Device centre) {
        Map<Device, SimNode> was = new LinkedHashMap<Device, SimNode>(s.nodes);
        SimNode oldCentreNode = was.get(centre);
        double dx = oldCentreNode == null ? 0 : oldCentreNode.getX();
        double dy = oldCentreNode == null ? 0 : oldCentreNode.getY();
        s.centre = centre;
        s.nodes.clear();

        List<String> groups = new ArrayList<String>(new TreeSet<String>(groupsOf(s, centre)));
        SimNode hub = new SimNode(0, 0).pin(0, 0).setData(centre);
        s.nodes.put(centre, hub);
        Random random = new Random(centre.name.hashCode());
        for (Device device : s.topology.neighbours(centre)) {
            double sector = sector(groups, device.group());
            SimNode before = was.get(device);
            SimNode node;
            if (before != null && near(Math.atan2(before.getY() - dy, before.getX() - dx), sector, Math.PI / groups.size())) {
                node = new SimNode(before.getX() - dx, before.getY() - dy).setData(device);   // where it was, re-centred
                if (before.isSticky()) {
                    node.stick();
                }
            } else {
                double at = sector + (random.nextDouble() - 0.5) * 0.8;
                node = new SimNode(RING * Math.cos(at), RING * Math.sin(at)).setData(device);
            }
            s.nodes.put(device, node);
        }
        if (s.selected != null) {
            s.selected = s.nodes.get(s.deviceOf(s.selected));
        }
        linkAndHandle(s, true);
        s.fitted = false;
        s.sim.nodes(new ArrayList<SimNode>(s.nodes.values()))
             .force("links", new LinkForce(s.links).distance(RING))
             .force("ring", new RadialForce(0, 0, (n) -> n == hub ? Double.NaN : RING).strength(0.3))
             .force("sectors", new AngleForce(0, 0, (n) -> n == hub ? Double.NaN : sector(groups, ((Device) n.getData()).group())).strength(0.05))
             .force("repel", new ManyBodyForce().strength(-10))
             .force("centre", null)
             .force("collide", new CollideForce())
             .reheat();
    }

    /** the corners of every name's box: what the view is fitted to, so no name is cut off */
    static List<Vec2<?>> corners(Shown s) {
        List<Vec2<?>> corners = new ArrayList<Vec2<?>>();
        for (SimNode node : s.nodes.values()) {
            double w = node.getWidth() / 2;
            double h = node.getHeight();
            corners.add(new Vec2.BaseVec2((float) (node.getX() - w), (float) (node.getY() - h)));
            corners.add(new Vec2.BaseVec2((float) (node.getX() + w), (float) (node.getY() + h)));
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

    /** a link for each pair on show (once each), and a handle for each node: what a click or drag finds it by */
    static void linkAndHandle(Shown s, boolean fromCentreOnly) {
        s.links.clear();
        s.byHandle.clear();
        s.handles.clear();
        for (SimNode node : s.nodes.values()) {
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
                    SimLink link = new SimLink(s.nodes.get(a), s.nodes.get(b));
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
        Device device = s.deviceOf(s.selected);
        List<String> names = new ArrayList<String>();
        for (Device n : s.topology.neighbours(device)) {
            names.add(n.name);
        }
        Collections.sort(names);
        StringBuilder sb = new StringBuilder();
        sb.append(' ').append(device.name).append(" \n");
        sb.append(' ').append(device.kind.name().toLowerCase()).append(device.rack == null ? "" : ", rack " + device.rack).append(" \n");
        sb.append(' ').append(names.size()).append(" links").append(s.selected.isSticky() ? ", kept where dropped" : "").append(" \n");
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
        if (s.scenario == Scenario.WALK) {
            for (Device d : s.trail) {
                sb.append(d.name).append(" > ");
            }
            sb.append(s.centre.name).append("  ");
        }
        sb.append(s.nodes.size()).append(" of ").append(s.topology.links.size()).append(" devices  ");
        int sticky = 0;
        for (SimNode node : s.nodes.values()) {
            sticky += node.isSticky() ? 1 : 0;
        }
        if (sticky > 0) {
            sb.append(sticky).append(" kept  ");
        }
        sb.append(s.sim.isSettled() ? "settled" : String.format("alpha %.2f", s.sim.getAlpha())).append(' ');
        return sb.toString();
    }
}

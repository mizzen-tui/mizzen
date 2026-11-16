package mizzen.examples.plot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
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
import mizzen.components.plot.RenderType;
import mizzen.components.plot.graph.Graph;
import mizzen.components.plot.graph.GraphView;
import mizzen.components.plot.graph.force.AngleForce;
import mizzen.components.plot.graph.force.CenterForce;
import mizzen.components.plot.graph.force.ForceBody;
import mizzen.components.plot.graph.force.RadialForce;
import mizzen.components.plot.image.ImageViewerFactory;
import mizzen.components.plot.shape.Circle;
import mizzen.components.plot.shape.Shape;
import mizzen.components.plot.shape.catalog.RegularPolygon;
import mizzen.components.theme.Theme;
import mizzen.controlcodes.color.ColorProvider;
import mizzen.geom.Dimension;
import mizzen.geom.Dimension2D;
import mizzen.geom.Rectangle2D;
import mizzen.geom.position.Vec2;

/**
 * A GraphView on a small data centre: two core routers, four spines, a pair of leaf switches in each of four racks,
 * hosts linked to both leaves of their rack, and a border router with a firewall. Three scenarios, each a few lines on
 * top of the view - what a graph means stays the application's:
 * <pre>
 *     Star     one switch and twelve neighbours: the switch held in the middle, a ring with a sector for each rack
 *              (RadialForce, AngleForce added to the view's forces)
 *     Fabric   the whole network, laid out freely by the view's own forces - a hairball
 *     Walk     one device (the focus) and its neighbours, dimmed (show(graph, some nodes), a colour per node); click a
 *              dimmed one and it becomes the focus - a big network seen a device at a time
 * </pre>
 * Drag a device and the others make room; with "Keep where dropped" on it stays where it is let go (a * after its
 * name). Release lets go of the device clicked, Release all of every one. Drag empty space to pan; zoom with the
 * controls under the plot.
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

        @Override
        public String toString() {
            return name;
        }
    }

    /** cores over spines over leaves; each host on both leaves of its rack; a border router and firewall on the cores */
    static Graph<Device> dataCentre() {
        Graph<Device> g = new Graph<Device>();
        Device[] cores = { new Device("core-1", Kind.CORE, null), new Device("core-2", Kind.CORE, null) };
        Device border = new Device("border-1", Kind.BORDER, null);
        g.link(border, new Device("fw-1", Kind.FIREWALL, null));
        List<Device> spines = new ArrayList<Device>();
        for (int i = 1; i <= 4; i++) {
            Device spine = new Device("spine-" + i, Kind.SPINE, null);
            spines.add(spine);
            for (Device core : cores) {
                g.link(core, spine);
            }
        }
        for (Device core : cores) {
            g.link(core, border);
        }
        for (String rack : new String[] { "A", "B", "C", "D" }) {
            Device[] leaves = { new Device("leaf-" + rack + "1", Kind.LEAF, rack), new Device("leaf-" + rack + "2", Kind.LEAF, rack) };
            for (Device leaf : leaves) {
                for (Device spine : spines) {
                    g.link(spine, leaf);
                }
            }
            for (int h = 1; h <= 3; h++) {
                Device host = new Device("host-" + rack + h, Kind.HOST, rack);
                for (Device leaf : leaves) {
                    g.link(leaf, host);
                }
            }
        }
        return g;
    }

    static Graph<Device> star() {
        Graph<Device> g = new Graph<Device>();
        Device hub = new Device("spine-1", Kind.SPINE, null);
        String[] racks = { "A", "B", "C" };
        for (int i = 0; i < 12; i++) {
            String rack = racks[i % 3];
            g.link(hub, new Device(String.format("leaf-%02d%s", i + 1, rack), Kind.LEAF, rack));
        }
        return g;
    }

    static Device named(Graph<Device> g, String name) {
        for (Device d : g.nodes()) {
            if (d.name.equals(name)) {
                return d;
            }
        }
        return null;
    }

    enum Scenario { STAR, FABRIC, WALK }

    static final float RING = 18;                                // the neighbours' ring, in the plot's units
    static final Vec2<?> MIDDLE = Vec2.xy(0, 0);

    /** what this run shows: its graph, and - in the walk - the focus and the devices walked from */
    static class Shown {
        Scenario scenario = Scenario.STAR;
        Graph<Device> graph;
        Device centre;
        final List<Device> trail = new ArrayList<Device>();
    }

    public static void main(String[] args) throws IOException {

        new TUIApp(args)
                .setEmptyChar(' ')
                .setDefaultMainApplicationPanel()
                .confirmOnExit()
                .setOnReadyStart((tApp) -> {

                    Shown shown = new Shown();
                    GraphView<Device> view = new GraphView<Device>(new Dimension.Simple(24, 84)).label((d) -> d.name);
                    // in the walk, all but the focus dimmed - the ones to click next; else a colour per rack
                    view.color((d) -> shown.scenario == Scenario.WALK && d != shown.centre ? view.themeColor(Theme::dimColor) : colourOf(view, d))
                        .linkColor((a, b) -> shown.scenario == Scenario.WALK ? view.themeColor(Theme::dimColor) : view.drawingColor(5));

                    TextComponent status = new TextComponent(" ");
                    status.setThemeColor(Theme::dialogColor);
                    TextComponent details = new TextComponent(" Click a device ");
                    Runnable refresh = () -> {
                        details.setTextAndResize(detailsOf(view));
                        status.setTextAndResize(statusOf(shown, view));
                    };
                    view.onTick((te) -> status.setTextAndResize(statusOf(shown, view)));
                    view.onEnd((te) -> status.setTextAndResize(statusOf(shown, view)));

                    // shapes by what a device is (the demo's own factory: made once per device), its name under it;
                    // what keeps devices apart is then the shape's size with a row for the name
                    Map<Device, Shape<?>> looks = new HashMap<Device, Shape<?>>();
                    Function<Device, Shape<?>> lookOf = (d) -> looks.computeIfAbsent(d, ForceLayoutDemo::shapeFor);
                    CheckBoxInput shapes = new CheckBoxInput();
                    shapes.setValue(true);
                    Runnable showShapes = () -> {
                        if (Boolean.TRUE.equals(shapes.getValue())) {
                            view.drawNode((pen, d, at) -> {
                                Shape<?> look = lookOf.apply(d);
                                pen.save().translate(at.getX(), at.getY()).draw(look).restore();
                                return look;                              // a click or drag on the shape finds the device
                            }).size((d) -> {
                                Rectangle2D shape = lookOf.apply(d).bounds();
                                Dimension2D name = view.labelBox(d);
                                return new Dimension2D.Simple(Math.max(shape.getWidth(), name.getWidth()),
                                                              shape.getHeight() + view.characterHeight());
                            });
                        } else {
                            view.drawNode(null).size(null);               // a device is its name
                        }
                        view.reheat();
                    };
                    shapes.onChange((te) -> showShapes.run());
                    showShapes.run();

                    // a click: in the walk, a dimmed device becomes the focus; anything else, its details
                    view.onActivate((d) -> {
                        if (shown.scenario == Scenario.WALK && d != shown.centre) {
                            shown.trail.add(shown.centre);
                            walkTo(view, shown, d);
                        }
                        refresh.run();
                    });

                    DisplayableValue<Scenario>[] scenarios = scenarioChoices();
                    DropdownListBox<Scenario> scenario = new DropdownListBox<Scenario>(scenarios);
                    scenario.setSelectedValue(Scenario.STAR);
                    Runnable start = () -> {
                        shown.scenario = scenario.getValue() == null ? Scenario.STAR : scenario.getValue();
                        shown.trail.clear();
                        if (shown.scenario == Scenario.FABRIC) {
                            shown.graph = dataCentre();
                            shown.centre = null;
                            view.force("ring", null).force("sectors", null).force("centre", new CenterForce(MIDDLE)).linkDistance(10);
                            view.show(shown.graph);
                        } else {
                            shown.graph = shown.scenario == Scenario.STAR ? star() : dataCentre();
                            walkTo(view, shown, named(shown.graph, "spine-1"));
                        }
                        view.select(null);
                        refresh.run();
                    };
                    scenario.onChange((te) -> start.run());

                    CheckBoxInput keep = new CheckBoxInput();
                    keep.setValue(true);
                    keep.onChange((te) -> view.keepWhereDropped(Boolean.TRUE.equals(keep.getValue())));
                    Button back = new Button("Back");
                    back.onChange((te) -> {
                        if (shown.scenario == Scenario.WALK && !shown.trail.isEmpty()) {
                            walkTo(view, shown, shown.trail.remove(shown.trail.size() - 1));
                            refresh.run();
                        }
                    });
                    Button release = new Button("Release");
                    release.onChange((te) -> {
                        if (view.getSelected() != null) {
                            view.release(view.getSelected());
                            refresh.run();
                        }
                    });
                    Button releaseAll = new Button("Release all");
                    releaseAll.onChange((te) -> {
                        view.releaseAll();
                        refresh.run();
                    });
                    Button delete = new Button("Delete");
                    delete.onChange((te) -> {
                        Device d = view.getSelected();
                        if (d != null && d != shown.centre) {
                            shown.graph.remove(d);
                            view.refresh();
                            refresh.run();
                        }
                    });
                    Button shake = new Button("Shake");
                    shake.onChange((te) -> {
                        Random random = new Random();
                        for (Device d : view.shown()) {
                            ForceBody body = view.bodyOf(d);
                            if (!body.isPinned()) {                      // held ones stay where they are
                                body.putAt(body.where().add((float) random.nextGaussian() * 3, (float) random.nextGaussian() * 3));
                            }
                        }
                        view.reheat();
                    });

                    WindowFrame graph = new WindowFrame("Click a device; drag it; drag empty space to pan", view);
                    graph.setFooterPanel(view.navigationControls());
                    graph.setFooterOnBorder(status);                  // the status on the window's bottom line

                    DropdownListBox<RenderType> render = new DropdownListBox<RenderType>(ImageViewerFactory.imageRenderTypeOptions());
                    render.setSelectedValue(RenderType.BRAILLE);
                    render.onChange((te) -> {
                        view.renderType(render.getValue());
                        graph.setFooterPanel(view.navigationControls());
                    });

                    VerticalPanel side = new VerticalPanel().setVerticalSpacer(1);
                    side.add(details);
                    side.add(new HorizontalPanel().setHorizontalSpacer(1).add(back).add(release).add(delete));
                    WindowFrame device = new WindowFrame("Device", side);

                    // Shake first: focus starts on it - a dropdown opens its list when focus arrives
                    HorizontalPanel top = new HorizontalPanel().setHorizontalSpacer(2).add(shake)
                            .add(new TextComponent("Scenario")).add(scenario).add(new TextComponent("Render")).add(render)
                            .add(new HorizontalPanel().setHorizontalSpacer(1).add(shapes).add(new TextComponent("Shapes")))
                            .add(new HorizontalPanel().setHorizontalSpacer(1).add(keep).add(new TextComponent("Keep where dropped")))
                            .add(releaseAll);

                    // the windows straight on the main panel: drag them by their titles, resize them by their corners
                    tApp.getMainApplicationPanel().add(0, 0, top);
                    tApp.getMainApplicationPanel().add(1, 0, graph);
                    tApp.getMainApplicationPanel().add(1, graph.getWidth() + 1, device);
                    start.run();
                    view.start(tApp.getEventBus());
                })
                .start();
    }

    /** a shape by what the device is - core and border a square, spine a triangle, leaf a circle, host a dot, firewall a hexagon */
    static Shape<?> shapeFor(Device device) {
        switch (device.kind) {
        case CORE:
        case BORDER:
            return new RegularPolygon(0, 0, 1.6f, 4).setFilled(true);
        case SPINE:
            return new RegularPolygon(0, 0, 1.6f, 3).setFilled(true);
        case FIREWALL:
            return new RegularPolygon(0, 0, 1.4f, 6).setFilled(true);
        case LEAF:
            return new Circle(0, 0, 1.2f).setFilled(true);
        default:
            return new Circle(0, 0, 0.6f).setFilled(true);
        }
    }

    @SuppressWarnings("unchecked")
    static DisplayableValue<Scenario>[] scenarioChoices() {
        return new DisplayableValue[] {
                new SimpleDisplayValue<Scenario>("Star", Scenario.STAR),
                new SimpleDisplayValue<Scenario>("Fabric", Scenario.FABRIC),
                new SimpleDisplayValue<Scenario>("Walk", Scenario.WALK) };
    }

    /** a colour per rack: the theme's drawing colours; the switches above the racks in its red */
    static ColorProvider colourOf(GraphView<Device> view, Device device) {
        if (device.rack == null) {
            return view.drawingColor(4);
        }
        return view.drawingColor("ABCD".indexOf(device.rack.charAt(0)));
    }

    /**
     * The centre and its neighbours: the centre held in the middle, the neighbours on a ring with a sector for each
     * group (rack, or what it is). A device already on show keeps its place; one shown for the first time starts in
     * its own sector - names can't pass each other round the ring (CollideForce), so one started elsewhere would stay.
     */
    static void walkTo(GraphView<Device> view, Shown shown, Device centre) {
        Device was = shown.centre;
        shown.centre = centre;
        List<Device> nodes = new ArrayList<Device>();
        nodes.add(centre);
        nodes.addAll(shown.graph.neighbours(centre));
        Set<Device> before = new HashSet<Device>(view.shown());
        view.show(shown.graph, nodes);

        List<String> groups = new ArrayList<String>(new TreeSet<String>(groupsOf(shown.graph, centre)));
        if (was != null && view.bodyOf(was) != null && !view.isKept(was)) {
            view.bodyOf(was).setPinnedAt(null);                  // the old centre: free to move to its sector
        }
        view.bodyOf(centre).setPinnedAt(MIDDLE);
        Random random = new Random(centre.name.hashCode());
        for (Device d : shown.graph.neighbours(centre)) {
            if (!before.contains(d)) {
                double at = sector(groups, d.group()) + (random.nextDouble() - 0.5) * 0.8;
                view.bodyOf(d).putAt(Vec2.xy((float) (RING * Math.cos(at)), (float) (RING * Math.sin(at))));
            }
        }
        view.force("centre", null)
            .force("ring", new RadialForce<ForceBody.Simple<Device>>(MIDDLE, (b) -> b.getData() == centre ? Double.NaN : RING).strength(0.3f))
            .force("sectors", new AngleForce<ForceBody.Simple<Device>>(MIDDLE,
                    (b) -> b.getData() == centre ? Double.NaN : sector(groups, b.getData().group())).strength(0.05f))
            .linkDistance(RING)
            .reheat();
        view.select(shown.scenario == Scenario.WALK ? centre : null);
    }

    static Set<String> groupsOf(Graph<Device> g, Device centre) {
        Set<String> groups = new HashSet<String>();
        for (Device d : g.neighbours(centre)) {
            groups.add(d.group());
        }
        return groups;
    }

    /** a group's angle: the groups evenly round the ring, the first at the top */
    static double sector(List<String> groups, String group) {
        return Math.PI / 2 + groups.indexOf(group) * 2 * Math.PI / Math.max(1, groups.size());
    }

    static String detailsOf(GraphView<Device> view) {
        Device d = view.getSelected();
        if (d == null) {
            return " Click a device \n for its details ";
        }
        List<String> names = new ArrayList<String>();
        for (Device n : view.getGraph().neighbours(d)) {
            names.add(n.name);
        }
        Collections.sort(names);
        StringBuilder sb = new StringBuilder();
        sb.append(' ').append(d.name).append(" \n");
        sb.append(' ').append(d.kind.name().toLowerCase()).append(d.rack == null ? "" : ", rack " + d.rack).append(" \n");
        sb.append(' ').append(names.size()).append(" links").append(view.isKept(d) ? ", kept where dropped" : "").append(" \n");
        for (int i = 0; i < names.size() && i < 8; i++) {
            sb.append("   ").append(names.get(i)).append(" \n");
        }
        if (names.size() > 8) {
            sb.append("   ... ").append(names.size() - 8).append(" more \n");
        }
        return sb.toString();
    }

    static String statusOf(Shown shown, GraphView<Device> view) {
        StringBuilder sb = new StringBuilder(" ");
        if (shown.scenario == Scenario.WALK) {                    // the last steps: a status too wide isn't drawn
            int from = Math.max(0, shown.trail.size() - 3);
            sb.append(from > 0 ? "... > " : "");
            for (Device d : shown.trail.subList(from, shown.trail.size())) {
                sb.append(d.name).append(" > ");
            }
            sb.append(shown.centre.name).append("  ");
        }
        sb.append(view.shown().size()).append(" of ").append(shown.graph.size()).append(" devices  ");
        int kept = 0;
        for (Device d : view.shown()) {
            kept += view.isKept(d) ? 1 : 0;
        }
        if (kept > 0) {
            sb.append(kept).append(" kept  ");
        }
        sb.append(view.getSimulation().isSettled() ? "settled" : String.format("alpha %.2f", view.getSimulation().getAlpha())).append(' ');
        return sb.toString();
    }
}

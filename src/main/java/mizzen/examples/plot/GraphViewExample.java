package mizzen.examples.plot;

import java.io.IOException;

import mizzen.app.TUIApp;
import mizzen.components.TextComponent;
import mizzen.components.WindowFrame;
import mizzen.components.plot.graph.Graph;
import mizzen.components.plot.graph.GraphView;
import mizzen.geom.Dimension;

/**
 * A graph in a few lines: a small network - two spines, each linked to four leaves, hosts on two of them - laid out by
 * forces and moving live. Drag a node and the others make room; it stays where you drop it. Click one to see what it
 * is linked to. ForceLayoutDemo goes further: shapes by device, a walk through a bigger network a device at a time.
 */
public class GraphViewExample {

    public static void main(String[] args) throws IOException {
        new TUIApp(args)
                .setDefaultMainApplicationPanel()
                .setEmptyChar(' ')
                .confirmOnExit()
                .setOnReadyStart((tApp) -> {
                    TextComponent status = new TextComponent(" Drag a node, or click one");

                    Graph<String> network = new Graph<String>();
                    for (String spine : new String[] { "spine-1", "spine-2" }) {
                        for (String leaf : new String[] { "leaf-1", "leaf-2", "leaf-3", "leaf-4" }) {
                            network.link(spine, leaf);
                        }
                    }
                    network.link("leaf-1", "host-a").link("leaf-1", "host-b").link("leaf-4", "host-c");

                    GraphView<String> view = new GraphView<String>(new Dimension.Simple(21, 70))
                            .onActivate((node) -> status.setTextAndResize(" " + node + " - linked to " + network.neighbours(node)));
                    view.color((node) -> view.drawingColor(node.startsWith("spine") ? 4 : node.startsWith("leaf") ? 0 : 1));
                    view.show(network).start(tApp.getEventBus());

                    tApp.getMainApplicationPanel().add(0, 0, status);
                    tApp.getMainApplicationPanel().add(1, 0, new WindowFrame("A network, laid out by forces", view));
                })
                .start();
    }
}

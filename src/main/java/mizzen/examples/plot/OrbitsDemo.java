package mizzen.examples.plot;

import java.io.IOException;

import mizzen.app.TUIApp;
import mizzen.components.ButtonBar;
import mizzen.components.TextComponent;
import mizzen.components.WindowFrame;
import mizzen.components.composite.HorizontalPanel;
import mizzen.components.composite.VerticalPanel;
import mizzen.components.plot.Pen;
import mizzen.components.plot.PlotArea;
import mizzen.components.plot.shape.Circle;
import mizzen.events.OnIdleEventEventHandler;
import mizzen.geom.Dimension;

/**
 * A PlotArea that is not a chart: planets going round the sun, redrawn ten times a second. Equal
 * scaling keeps the orbits round at any window size (drag the window's corner). Click a planet, or
 * its name, to read about it; the buttons change the speed or pause.
 * <p/>
 * Everything is drawn in the plot's own units (the sun at 0, 0; orbits up to 5) with ordinary
 * library shapes - a filled Circle per planet, an outline Circle per orbit - and labels that click as
 * their planet (pen.text(x, y, name, planet)).
 */
public class OrbitsDemo {

    // which of the theme's drawing colours (Theme.drawingColors) - the same kind of colour in every theme
    private static final int YELLOW = 1, RED = 4, BLUE = 5, ORANGE = 6, GREY = 7;

    /** a planet: its orbit's radius, its year (in Earth years), its size and colour */
    static class Planet {
        final String name;
        final double orbit;
        final double year;
        final float size;
        final int drawingColor;                            // which of the theme's drawing colours
        final String about;

        Planet(String name, double orbit, double year, float size, int drawingColor, String about) {
            this.name = name;
            this.orbit = orbit;
            this.year = year;
            this.size = size;
            this.drawingColor = drawingColor;
            this.about = about;
        }
    }

    static final Planet[] PLANETS = {
        new Planet("Mercury", 0.9, 0.24, 0.10f, GREY,   "the smallest, a year of 88 days"),
        new Planet("Venus",   1.5, 0.62, 0.16f, YELLOW, "the hottest, under thick clouds"),
        new Planet("Earth",   2.2, 1.00, 0.17f, BLUE,   "home - the moon goes round it every 27 days"),
        new Planet("Mars",    3.0, 1.88, 0.13f, RED,    "red with iron rust, two small moons"),
        new Planet("Jupiter", 4.3, 11.9, 0.32f, ORANGE, "the biggest - more than all the others together"),
    };

    public static void main(String[] args) throws IOException {
        new TUIApp(args)
                .setEmptyChar(' ')
                .setDefaultMainApplicationPanel()
                .confirmOnExit()
                .setOnReadyStart((tApp) -> {

                    double[] time = { 0 };                       // in Earth years
                    double[] speed = { 0.02 };                   // years per tick
                    boolean[] paused = { false };
                    boolean[] displayName = { true };

                    TextComponent status = new TextComponent(" Click a planet (or its name)");

                    PlotArea plot = new PlotArea(new Dimension.Simple(24, 80))
                            .setVisibleRange(-5, 5, -5, 5)
                            .scaling(PlotArea.Scaling.EQUAL)
                            .onDraw((pen) -> drawSystem(pen, time[0], displayName[0]));
                    plot.onClick((click) -> {
                        for (Planet p : PLANETS) {
                            if (click.shape() != null && p.name.equals(click.shape().getName())) {
                                status.setTextAndResize(" " + p.name + ": " + p.about + String.format("  (year: %.2f Earth years)", p.year));
                            }
                        }
                        if (click.shape() == null) {
                            status.setTextAndResize(String.format(" Empty space at %.1f, %.1f", click.at().getX(), click.at().getY()));
                        }
                    });

                    ButtonBar controls = new ButtonBar()
                                               .setLeftMostBorderChar((char)0)
                                               .setRightMostBorderChar((char)0);
                    controls.addButton("slower", null, (te) -> speed[0] /= 2);
                    controls.addButton("faster", null, (te) -> speed[0] *= 2);
                    controls.addButton("pause / go", null, (te) -> paused[0] = !paused[0])
                             .setToggleButton(true);

                    controls.addButton("names", null, (te) -> displayName[0] = !displayName[0])
                             .setToggleButton(true)
                             .setValue(true);

                    tApp.getEventBus().appendEventHandler(new OnIdleEventEventHandler.RepeatingInterval(100, (te) -> {
                        if (paused[0]) {
                            return;
                        }
                        time[0] += speed[0];
                        plot.redraw();
                    }));

                    HorizontalPanel controlsPanel = new HorizontalPanel();
                    controlsPanel.add(new TextComponent(" Orbits: "));
                    controlsPanel.add(controls);
                    VerticalPanel windowFooter = new VerticalPanel();
                    windowFooter.add(controlsPanel);
                    windowFooter.add(status);
                    windowFooter.setTitle("Controls:");

                    WindowFrame window = new WindowFrame("The inner planets and Jupiter (not to scale) - drag the corner to resize", plot);
                    window.setFooterPanel(windowFooter);
                    tApp.getMainApplicationPanel().add(2, 0, window);
                })
                .start();
    }

    /** the sun, each orbit, each planet where it is at this time (and Earth's moon), each labelled */
    static void drawSystem(Pen pen, double time, boolean displayName) {
        pen.drawingColor(YELLOW).draw(new Circle(0f, 0f, 0.35f).setFilled(true));
        for (Planet p : PLANETS) {
            pen.drawingColor(GREY).draw(new Circle(0f, 0f, (float) p.orbit));
        }
        for (Planet p : PLANETS) {
            double angle = 2 * Math.PI * time / p.year;
            double x = Math.cos(angle) * p.orbit;
            double y = Math.sin(angle) * p.orbit;
            Circle planet = new Circle((float) x, (float) y, p.size).setFilled(true);
            planet.setName(p.name);
            pen.drawingColor(p.drawingColor).draw(planet);
            if (displayName) {
                pen.text(x + p.size + 0.15, y, p.name, planet);
            }
            if ("Earth".equals(p.name)) {
                double moonAngle = 2 * Math.PI * time / 0.075;
                pen.drawingColor(GREY).point(x + Math.cos(moonAngle) * 0.35, y + Math.sin(moonAngle) * 0.35);
            }
        }
    }
}

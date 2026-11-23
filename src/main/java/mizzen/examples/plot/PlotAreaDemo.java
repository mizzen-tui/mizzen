package mizzen.examples.plot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import mizzen.app.TUIApp;
import mizzen.components.TextComponent;
import mizzen.components.WindowFrame;
import mizzen.components.composite.HorizontalPanel;
import mizzen.components.input.RadioGroup;
import mizzen.components.plot.PlotArea;
import mizzen.components.plot.image.ImageViewerFactory;
import mizzen.components.plot.RenderType;
import mizzen.components.plot.shape.catalog.Star;
import mizzen.components.theme.Theme;
import mizzen.geom.Dimension;
import mizzen.geom.position.Vec2;

/**
 * A PlotArea: sine and cosine, the area under the sine, sample points, a label, and a star you can
 * drag - all in the plot's own numbers (x 0..2 pi, y up); drag empty space to move the view. Click anything: the status line says what
 * and where. The window's footer holds the controls: < > ^ v pan, + / - zoom, and the scaling.
 * Drag the window's corner and the plot redraws at the new size. The Grid choice draws the same plot in
 * braille (2 x 4 dots a character), blocks (1 x 2) or one character a point (Ascii): a PlotArea's
 * numbers, clicks and drags don't depend on its grid.
 */
public class PlotAreaDemo {

    public static void main(String[] args) throws IOException {

        new TUIApp(args)
                .setEmptyChar(' ')
                .setDefaultMainApplicationPanel()
                .confirmOnExit()
                .setOnReadyStart((tApp) -> {

                    TextComponent status = new TextComponent(" Click the plot - drag the star ");
                    // what happened, set apart from the controls: a bar in the colour of the theme's raised surfaces
                    status.setThemeColor(Theme::dialogColor);

                    List<Vec2<?>> samples = new ArrayList<Vec2<?>>();
                    for (int i = 0; i <= 12; i++) {
                        double x = i * Math.PI / 6;
                        samples.add(new Vec2.BaseVec2((float) x, (float) (Math.sin(x) * 0.8)));
                    }

                    Star star = new Star(4.5f, 0.9f, 0.35f, 0.15f)
                            .setYUp(true)                              // a plot's y goes up
                            .setFilled(true);
                    star.setName("star");

                    PlotArea plot = plotOn(RenderType.BRAILLE, null, samples, star, status);

                    // the window's border and title, and its corner to resize it: the plot redraws at the new size
                    WindowFrame window = new WindowFrame("PlotArea: your numbers, y up - drag the corner to resize", plot);
                    window.setFooterPanel(plot.navigationControls());    // scaling, zoom and pan along the window's bottom

                    // the grid is chosen when a PlotArea is made: another grid is a new PlotArea, showing the same part
                    RadioGroup<RenderType> grid = RadioGroup.horizontal(ImageViewerFactory.imageRenderTypeOptions())
                            .setLabel(" Grid");
                    grid.setValue(RenderType.BRAILLE);
                    PlotArea[] shown = { plot };
                    grid.onChange((te) -> {
                        PlotArea now = plotOn(grid.getValue(), shown[0], samples, star, status);
                        shown[0] = now;
                        window.setChild(now);
                        window.setFooterPanel(now.navigationControls());
                    });

                    // the grid choice, then the status: first, so it stays put as the status text changes length
                    HorizontalPanel top = new HorizontalPanel().setHorizontalSpacer(2);
                    top.add(grid);
                    top.add(status);

                    // straight on the main panel (the terminal's size): a panel around the window would cut it off as it grows
                    tApp.getMainApplicationPanel().add(0, 0, top);
                    tApp.getMainApplicationPanel().add(1, 0, window);
                })
                .start();
    }

    /** the plot on a grid: braille, blocks or one character a point; the same size and the same part of the numbers as was */
    static PlotArea plotOn(RenderType gridType, PlotArea was, List<Vec2<?>> samples, Star star, TextComponent status) {
        Dimension size = was == null ? new Dimension.Simple(22, 90) : new Dimension.Simple(was.getHeight(), was.getWidth());
        PlotArea plot = new PlotArea(size, gridType)
                .axes(true)
                .onDraw((pen) -> pen
                        .drawingColor(5).fillUnder(Math::sin, 0, Math.PI)     // the theme's drawing colours:
                        .drawingColor(0).function(Math::sin)                  // 0 cyan 1 yellow 2 purple
                        .drawingColor(1).function((x) -> Math.cos(x) / 2)     // 3 green 4 red 5 blue
                        .drawingColor(4).points(samples)
                        .drawingColor(2).draw(star)
                        .drawingColor(0).text(Math.PI / 2 - 0.2, 1.2, "peak"));
        if (was == null) {
            plot.setVisibleRange(0, 2 * Math.PI, -1.5, 1.5);
        } else {
            plot.setVisibleRange(was.getXMin(), was.getXMax(), was.getYMin(), was.getYMax()).scaling(was.getScaling());
        }
        plot.draggable(star);
        plot.panByDrag(true);                              // drag empty space: move the view
        plot.onClick((click) -> {
            status.setTextAndResize(String.format(" clicked %s at x=%.2f  y=%.2f ",
                    click.shape() == null ? "nothing" : click.shape().getName(), click.at().getX(), click.at().getY()));
        });
        return plot;
    }

}

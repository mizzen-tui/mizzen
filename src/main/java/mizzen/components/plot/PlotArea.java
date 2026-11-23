package mizzen.components.plot;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;

import mizzen.components.AbstractComponentWrappper;
import mizzen.components.Component;
import mizzen.components.HasTitleAndBorder;
import mizzen.components.input.LeafFocusBehaviour;
import mizzen.components.plot.blocks.BlocksGrid;
import mizzen.components.plot.braille.BrailleGrid;
import mizzen.components.plot.grid.GridContext;
import mizzen.components.plot.shape.Shape;
import mizzen.components.theme.Theme;
import mizzen.controlcodes.color.Color;
import mizzen.events.EventBus;
import mizzen.events.RequestUpdateCanvasEvent;
import mizzen.events.focus.Focusable;
import mizzen.events.focus.ToFocusable;
import mizzen.events.keyboard.AsKeyboardHandler;
import mizzen.events.keyboard.KeyboardHandler;
import mizzen.events.mouse.ApplicationMouseEvent;
import mizzen.events.mouse.Clickable;
import mizzen.events.mouse.Draggable;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;
import mizzen.geom.position.PositionTransform;
import mizzen.geom.position.Vec2;
import mizzen.textsegments.IScreenLineSegmentsBuffer;

/**
 * A plot in your own numbers: you say which range of your data to show (setVisibleRange), and draw in it
 * with x to the right and y UP - the plot area works out where that falls on its grid of dots.
 * <pre>
 *     PlotArea plot = new PlotArea(color, new Dimension.Simple(20, 60))
 *             .setVisibleRange(0, 2 * Math.PI, -1.5, 1.5) // x from..to, y from..to
 *             .axes(true)
 *             .onDraw((pen) -> {                            // run again on every redraw
 *                 pen.color(Colors.BCya).function(Math::sin);
 *                 pen.draw(new Circle(3, 0, 0.3f));           // any library shape, in your numbers
 *                 pen.text(Math.PI, 1.2, "peak");
 *             });
 * </pre>
 * Three spaces, each with its own owner (so the same call never means two things):
 * <pre>
 *   cells   terminal characters       components, layout, the mouse
 *   dots    grid dots, y down         grids (BrailleGrid, BlocksGrid, Plotter), shapes drawn on them
 *   data    your numbers, y up        a PlotArea (and its Pen); toGrid / toData convert
 * </pre>
 * Scaling: STRETCH fills the area (a circle may come out oval), EQUAL keeps proportions (centred),
 * NONE draws one data unit per dot from the window's top-left (the rest is cut off).
 * <p/>
 * The mouse: onClick tells you which shape you clicked (the last drawn one under the mouse - tested
 * against the dots it drew, so what you see is what you click) and where, in your numbers;
 * draggable(shape) lets the user drag a shape - it moves in your numbers, so it stays put when the
 * window changes; onDrag reports a drag on any other shape, for you to move what it stands for (a
 * node of a force layout); panByDrag(true) makes a drag on empty space move the view. A press on a
 * draggable shape is also a click.
 * <p/>
 * After changing what onDraw draws (new data), call redraw() and request a canvas update.
 */
public class PlotArea extends AbstractComponentWrappper<Component<?>> implements ToFocusable, AsKeyboardHandler, Clickable, Draggable {

    /** how the data window is fitted to the area */
    public enum Scaling {
        /** fill the area: x and y scaled separately */
        STRETCH,
        /** keep proportions: the same scale for x and y, centred */
        EQUAL,
        /** one data unit per dot, from the window's top-left; what doesn't fit is cut off */
        NONE
    }

    private static final int GRAB_MARGIN = 1;                  // dots around the clicked cell that still count as on a shape

    private final GridContext grid;
    private final Plotter textLayer;                          // the grid's plotter: labels, legends and axis numbers, one character per cell
    private final int dotsPerCellRow;
    private final int dotsPerCellCol;

    private double xMin = -1, xMax = 1, yMin = -1, yMax = 1;
    private Scaling scaling = Scaling.STRETCH;
    private boolean axes = false;
    private Color axesColor;
    private Consumer<Pen> onDraw = (pen) -> { };
    private Theme drawnIn;                                         // the theme it was last plotted in
    private boolean plotOutOfDate = true;                          // redraw asked for a new plot: made when drawn (draw)
    private Consumer<Click> onClick = null;
    private Consumer<Drag> onDrag = null;
    private Shape<?> reporting;                                // the shape whose drag onDrag is told of; null: none
    private Rectangle pressed;                                 // the dots under the last press: where a drag starts
    private Vec2<?> reportedAt;
    private boolean xTickLabels = true;
    private boolean axisOverhang = true;
    private boolean xLabelAtCrossing = false;
    private DoubleFunction<String> xTickLabel = null;
    private double yAxisX = Double.NaN;                        // NaN: automatic (x 0, else the left edge)
    private double xAxisY = Double.NaN;                        // NaN: automatic (y 0, else the bottom)

    // the mapping, worked out on each redraw: dot = origin + (data - window corner) * scale
    private double scaleX = 1, scaleY = 1, left = 0, top = 0;
    private Rectangle dots;                                    // the grid's dots

    private final List<Drawn> drawn = new ArrayList<Drawn>();  // this frame's shapes, in drawing order, with their dots
    private final Map<Shape<?>, PositionTransform.Translate> draggable = new IdentityHashMap<Shape<?>, PositionTransform.Translate>();
    private DragMove dragging;                                 // null: no shape being dragged
    private boolean panByDrag = false;
    private boolean panning;
    private Vec2<?> panFrom;                                   // data: the point grabbed to pan

    private final LeafFocusBehaviour focus = LeafFocusBehaviour.of(this);

    /** a click on the plot: the shape clicked (null: none), where (in your numbers), and the event bus (to repaint, raise events) */
    public static class Click {
        private final Shape<?> shape;
        private final Vec2<?> at;
        private final EventBus eventBus;

        Click(Shape<?> shape, Vec2<?> at, EventBus eventBus) {
            this.shape = shape;
            this.at = at;
            this.eventBus = eventBus;
        }

        public Shape<?> shape() {
            return shape;
        }

        public Vec2<?> at() {
            return at;
        }

        public EventBus eventBus() {
            return eventBus;
        }
    }

    /**
     * A drag on a shape that you move yourself (onDrag): which shape, where the mouse is in your numbers, and how
     * far the drag has got - START (pressed on the shape and moved), MOVE (each move after), STOP (let go; at() is
     * where it last was).
     */
    public static class Drag {
        public enum Phase { START, MOVE, STOP }

        private final Shape<?> shape;
        private final Vec2<?> at;
        private final Phase phase;
        private final EventBus eventBus;

        Drag(Shape<?> shape, Vec2<?> at, Phase phase, EventBus eventBus) {
            this.shape = shape;
            this.at = at;
            this.phase = phase;
            this.eventBus = eventBus;
        }

        public Shape<?> shape() {
            return shape;
        }

        public Vec2<?> at() {
            return at;
        }

        public Phase phase() {
            return phase;
        }

        public EventBus eventBus() {
            return eventBus;
        }
    }

    /** a shape drawn this frame, and the dots it set (for clicks) */
    private static class Drawn {
        final Shape<?> shape;
        final BitSet dotsSet;

        Drawn(Shape<?> shape, BitSet dotsSet) {
            this.shape = shape;
            this.dotsSet = dotsSet;
        }
    }

    /** as the constructor with a colour first, in its theme's colours */
    public PlotArea() {
        this((Color) null);
    }

    /** as the constructor with a colour first, in its theme's colours */
    public PlotArea(RenderType gridType) {
        this((Color) null, gridType);
    }

    /** as the constructor with a colour first, in its theme's colours */
    public PlotArea(Dimension size) {
        this((Color) null, size);
    }

    /** as the constructor with a colour first, in its theme's colours */
    public PlotArea(Dimension size, RenderType gridType) {
        this((Color) null, size, gridType);
    }


    /** a Braille grid; sized by what holds it (a splitter's rules, a resize): it starts at no size */
    public PlotArea(Color color) {
        this(color, Dimension.ZERO);
    }

    /** as PlotArea(color, size, gridType); sized by what holds it (a splitter's rules, a resize): it starts at no size */
    public PlotArea(Color color, RenderType gridType) {
        this(color, Dimension.ZERO, gridType);
    }

    /** a Braille grid (2 x 4 dots per character) */
    public PlotArea(Color color, Dimension size) {
        this(color, size, RenderType.BRAILLE);
    }

    /** gridType: BRAILLE (2 x 4 dots a character), BLOCK (1 x 2), ASCII (one '*' a character) - as images are drawn */
    public PlotArea(Color color, Dimension size, RenderType gridType) {
        this(color, size, GridContext.getGridContextFromType(gridType, color));
    }

    private PlotArea(Color color, Dimension size, GridContext grid) {
        super(color, grid.asComponent());
        this.grid = grid;
        this.textLayer = getPlotterOf(grid.asComponent());
        Position oneCell = grid.mapCharPositionToGridPosition(new Position.Simple(1, 1));
        Position origin = grid.mapCharPositionToGridPosition(Position.ZERO);
        this.dotsPerCellRow = oneCell.getRow() - origin.getRow();
        this.dotsPerCellCol = oneCell.getCol() - origin.getCol();
        this.axesColor = color;
        resize(size);
        redraw();
    }

    /**
     * Returns the Plotter that belongs to the grid: the layer of whole characters, one per cell, where text such as
     * axis labels is written. A BrailleGrid or a BlocksGrid hands it over with getPlotter(); a grid that is itself a
     * Plotter (the ASCII grid) is returned as it is.
     */
    private static Plotter getPlotterOf(Component<?> gridComponent) {
        if (gridComponent instanceof BrailleGrid) {
            return ((BrailleGrid) gridComponent).getPlotter();
        }
        if (gridComponent instanceof BlocksGrid) {
            return ((BlocksGrid) gridComponent).getPlotter();
        }
        if (gridComponent instanceof Plotter) {
            return (Plotter) gridComponent;
        }
        throw new IllegalArgumentException("PlotArea: no Plotter in " + gridComponent.getClass().getSimpleName());
    }

    // ---- what to show ---------------------------------------------------------------------------

    /**
     * Sets the range of values drawn: x from xMin at the left edge to xMax at the right edge, y from yMin at the bottom
     * edge to yMax at the top. Points outside it are not drawn. Redraws.
     * <pre>
     *     plot.setVisibleRange(0, 10, -1, 1);    // the point (5, 0) is drawn in the middle
     * </pre>
     */
    public PlotArea setVisibleRange(double xMin, double xMax, double yMin, double yMax) {
        if (!(xMax > xMin) || !(yMax > yMin)) {
            throw new IllegalArgumentException("PlotArea.setVisibleRange: needs xMin < xMax and yMin < yMax, got x " + xMin + ".." + xMax + ", y " + yMin + ".." + yMax);
        }
        this.xMin = xMin;
        this.xMax = xMax;
        this.yMin = yMin;
        this.yMax = yMax;
        redraw();
        return this;
    }

    /** the window around these points, with a margin of a twentieth of each side */
    public PlotArea fitTo(Iterable<? extends Vec2<?>> points) {
        double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y0 = Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (Vec2<?> p : points) {
            x0 = Math.min(x0, p.getX());
            x1 = Math.max(x1, p.getX());
            y0 = Math.min(y0, p.getY());
            y1 = Math.max(y1, p.getY());
        }
        if (x0 > x1) {
            return this;                                       // no points
        }
        double mx = margin(x0, x1);
        double my = margin(y0, y1);
        return setVisibleRange(x0 - mx, x1 + mx, y0 - my, y1 + my);
    }

    /**
     * The margin fitTo leaves each side of from..to: a twentieth of it; all the same value (a flat series, one point),
     * 1, so the window has a height to draw in.
     * <pre>
     *     margin(0, 40) is 2: the window 0 - 2 to 40 + 2;  margin(0, 0) is 1: the window -1 to 1, not 0 to 0.000000001
     * </pre>
     */
    public static double margin(double from, double to) {
        return to > from ? (to - from) / 20 : 1;
    }

    public Scaling getScaling() {
        return scaling;
    }

    public PlotArea scaling(Scaling scaling) {
        this.scaling = scaling;
        redraw();
        return this;
    }

    /** x and y axes (at 0, or along the edge when 0 is out of view), with labelled ticks */
    public PlotArea axes(boolean axes) {
        this.axes = axes;
        redraw();
        return this;
    }

    /** where the y axis runs (an x in your numbers, kept within the window); NaN: automatic - at x 0, else along the left */
    public PlotArea yAxisAt(double x) {
        this.yAxisX = x;
        redraw();
        return this;
    }

    /** where the x axis runs (a y in your numbers, kept within the window); NaN: automatic - at y 0, else along the bottom */
    public PlotArea xAxisAt(double y) {
        this.xAxisY = y;
        redraw();
        return this;
    }

    /**
     * false: each axis starts where the axes cross, with nothing of it on the far side. For data on one side
     * of the crossing, where that part only runs through the window's margin - under the y axis's labels.
     * true (the default): each axis crosses the whole window, as a plot through zero wants.
     */
    public PlotArea axisOverhang(boolean axisOverhang) {
        this.axisOverhang = axisOverhang;
        redraw();
        return this;
    }

    /** the text of an x tick, from its x (null: no label there) - e.g. a date; null: the number, the default. Ticks stay at round x's */
    public PlotArea xTickLabel(DoubleFunction<String> xTickLabel) {
        this.xTickLabel = xTickLabel;
        redraw();
        return this;
    }

    /**
     * true: an x tick where the axes cross gets its label too. For x labels in a row of their own, where
     * the first point's label would otherwise go missing. false (the default): the y axis labels that corner.
     */
    public PlotArea xLabelAtCrossing(boolean xLabelAtCrossing) {
        this.xLabelAtCrossing = xLabelAtCrossing;
        redraw();
        return this;
    }

    /** the numbers under the x axis's ticks (default on; a bar chart writes its own names there) */
    public PlotArea xTickLabels(boolean xTickLabels) {
        this.xTickLabels = xTickLabels;
        redraw();
        return this;
    }

    public PlotArea axesColor(Color axesColor) {
        this.axesColor = axesColor;
        redraw();
        return this;
    }

    /** what to draw, in your numbers - run again on every redraw (resize, setVisibleRange, scaling, redraw()) */
    public PlotArea onDraw(Consumer<Pen> onDraw) {
        this.onDraw = onDraw == null ? (pen) -> { } : onDraw;
        redraw();
        return this;
    }

    /** a click: which shape (if any), where in your numbers, and the event bus */
    public PlotArea onClick(Consumer<Click> onClick) {
        this.onClick = onClick;
        return this;
    }

    /** the user can drag this shape (drawn with pen.draw); it moves in your numbers */
    public PlotArea draggable(Shape<?> shape) {
        draggable.putIfAbsent(shape, new PositionTransform.Translate(0f, 0f));
        return this;
    }

    /**
     * Drags you handle yourself: a drag that starts on a drawn shape (not one given to draggable) is reported - where
     * the mouse is, in your numbers, as it goes - and nothing is moved for you. You move what the shape stands for;
     * the plot is drawn again after each report. For things whose place is yours to keep, e.g. a node in a force
     * layout, held where the mouse is while it is dragged:
     * <pre>
     *     plot.onDrag((drag) -> {
     *         SimNode node = nodeOf.get(drag.shape());
     *         if (drag.phase() == Drag.Phase.STOP) { node.unpin(); sim.alphaTarget(0); }
     *         else { node.pin(drag.at().getX(), drag.at().getY()); sim.alphaTarget(0.3).reheat(0.3); }
     *     });
     * </pre>
     * Shapes given to draggable, and panning on empty space (panByDrag), go on as before: they come first.
     */
    public PlotArea onDrag(Consumer<Drag> onDrag) {
        this.onDrag = onDrag;
        return this;
    }

    /** a drag that starts on empty space (not on a draggable shape) moves the view - the point grabbed stays under the mouse */
    public PlotArea panByDrag(boolean panByDrag) {
        this.panByDrag = panByDrag;
        return this;
    }

    /** zoom in about the middle: factor 2 shows half as much each way, 0.5 twice as much */
    public PlotArea zoom(double factor) {
        double cx = (xMin + xMax) / 2, cy = (yMin + yMax) / 2;
        double hx = (xMax - xMin) / 2 / factor, hy = (yMax - yMin) / 2 / factor;
        return setVisibleRange(cx - hx, cx + hx, cy - hy, cy + hy);
    }

    /** move the view by dx, dy in your numbers, e.g. pan(1, 0) shows one unit further right */
    public PlotArea pan(double dx, double dy) {
        return setVisibleRange(xMin + dx, xMax + dx, yMin + dy, yMax + dy);
    }

    /** move the view by a share of what it shows, e.g. panByFraction(0.1, 0) moves it a tenth of its width right, whatever the zoom */
    public PlotArea panByFraction(double fractionX, double fractionY) {
        return pan(fractionX * (xMax - xMin), fractionY * (yMax - yMin));
    }

    /**
     * ready-made controls for this plot - scaling, zoom (+ -) and pan (< > ^ v), on one row - to
     * put wherever suits, e.g. a WindowFrame's footer; each part can be left out:
     * <pre>
     *     window.setFooterPanel(plot.navigationControls());
     *     window.setFooterPanel(plot.navigationControls().showScaling(false));    // zoom and pan only
     * </pre>
     */
    public PlotNavigation navigationControls() {
        return new PlotNavigation(this);
    }

    /** a title (and so a border: the grid's inside shrinks by a character each side - drawn again to fit) */
    public PlotArea setTitle(String title) {
        if (grid.asComponent() instanceof HasTitleAndBorder) {
            ((HasTitleAndBorder<?>) grid.asComponent()).setTitle(title);
            redraw();
        }
        return this;
    }

    /** one character's width, in your x units (e.g. to space out text) */
    public double characterWidth() {
        return dotsPerCellCol / scaleX;
    }

    /** one character's height, in your y units */
    public double characterHeight() {
        return dotsPerCellRow / scaleY;
    }

    public double getXMin() { return xMin; }
    public double getXMax() { return xMax; }
    public double getYMin() { return yMin; }
    public double getYMax() { return yMax; }

    // ---- the mapping ----------------------------------------------------------------------------

    /** the grid dot a data point falls on (row down) - rounded, as drawing rounds */
    public Position toGrid(double x, double y) {
        return new Position.Simple((int) Math.round(dotRow(y)), (int) Math.round(dotCol(x)));
    }

    /** the data point at a grid dot */
    public Vec2<?> toData(Position dot) {
        return new Vec2.BaseVec2((float) dataX(dot.getCol()), (float) dataY(dot.getRow()));
    }

    double dotCol(double x) {
        return dots.getCol() + left + (x - xMin) * scaleX;
    }

    double dotRow(double y) {
        return dots.getRow() + top + (yMax - y) * scaleY;
    }

    double dataX(double col) {
        return xMin + (col - dots.getCol() - left) / scaleX;
    }

    double dataY(double row) {
        return yMax - (row - dots.getRow() - top) / scaleY;
    }

    /** data -> dots, for shapes: applied to their corners */
    final PositionTransform view = (p) -> new Position.Simple((float) dotRow(p.getY()), (float) dotCol(p.getX()));

    private void workOutMapping() {
        dots = grid.getGridRectangle();
        double spanCols = Math.max(1, dots.getWidth() - 1);
        double spanRows = Math.max(1, dots.getHeight() - 1);
        double dx = xMax - xMin, dy = yMax - yMin;
        // a dot's height / width on screen (a character is about twice as tall as wide)
        double dotAspect = 2.0 * dotsPerCellCol / dotsPerCellRow;
        switch (scaling) {
            case EQUAL:
                double s = Math.min(spanCols / dx, spanRows / dy * dotAspect);
                scaleX = s;
                scaleY = s / dotAspect;
                left = (spanCols - dx * scaleX) / 2;
                top = (spanRows - dy * scaleY) / 2;
                break;
            case NONE:
                scaleX = 1;
                scaleY = 1;
                left = 0;
                top = 0;
                break;
            default:
                scaleX = spanCols / dx;
                scaleY = spanRows / dy;
                left = 0;
                top = 0;
        }
    }

    // ---- drawing --------------------------------------------------------------------------------

    /**
     * Draw it again - axes, then onDraw - when it is next drawn on the screen (or a click needs it), not now: onDraw
     * draws from the state it reads then, so ticks faster than the screen is redrawn (a simulation) cost no plotting
     * between frames, and the picture is the latest state's. Where your numbers fall (toGrid, toData) is worked out at
     * once.
     */
    public PlotArea redraw() {
        if (!ready()) {
            return this;
        }
        workOutMapping();
        plotOutOfDate = true;
        markAsDirty();
        return this;
    }

    /**
     * Plots again before drawing when it is needed: when redraw() was called since the last plot, or when the theme
     * changed since then (the plot's colours come from the theme, and are looked up while plotting).
     */
    @Override
    protected void draw(Color color, IScreenLineSegmentsBuffer segments) {
        if (plotOutOfDate || drawnIn != getTheme()) {
            plot();
        }
        super.draw(color, segments);
    }

    /**
     * Makes sure the plot is up to date before a click or a drag looks up which shape is under the mouse. If redraw()
     * was called and the plot hasn't been redone yet, it is plotted now.
     */
    private void ensurePlotted() {
        if (plotOutOfDate) {
            plot();
        }
    }

    /**
     * Says whether the plot can be drawn now. It can't in two cases: while the constructor is still running (the base
     * class's constructor calls resize before this class has made its grid), and when the area is less than one
     * character wide.
     */
    private boolean ready() {
        return grid != null && drawn != null && grid.getGridRectangle() != null && grid.getGridRectangle().getWidth() >= 1;
    }

    /**
     * Draws the whole plot into the grid: the axes first, then the caller's drawing (onDraw), then the axis labels on
     * top. Returns false, drawing nothing, when the plot can't be drawn yet (see ready()).
     */
    private boolean plot() {
        if (!ready()) {
            return false;
        }
        plotOutOfDate = false;
        drawnIn = getTheme();
        workOutMapping();
        grid.asPointPlotter().clearPlots();
        drawn.clear();
        Pen pen = new Pen(this);
        if (axes) {
            drawAxes(pen);                                      // lines first: your drawing goes over them
        }
        pen.color(getColor());
        onDraw.accept(pen);
        if (axes) {
            labelAxes();                                        // labels last: nothing covers them
        }
        return true;
    }

    @Override
    public void resize(Dimension d) {
        super.resize(d);
        redraw();
    }

    /** where the points go: the grid, cut at its edges, also noting the dots of the shape being drawn */
    PointPlotter dotsPlotter(BitSet recording) {
        PointPlotter target = grid.asPointPlotter();
        Rectangle r = dots;
        return new PointPlotter.Delegate(target) {
            @Override
            public void plot(float x, float y) {
                int col = Math.round(x);
                int row = Math.round(y);
                if (col < r.getCol() || row < r.getRow() || col >= r.getCol() + r.getWidth() || row >= r.getRow() + r.getHeight()) {
                    return;
                }
                if (recording != null) {
                    recording.set((row - r.getRow()) * r.getWidth() + (col - r.getCol()));
                }
                super.plot(col, row);
            }

            @Override
            public Rectangle clip() {
                return r;                                         // lines and fills are cut to the grid before stepping
            }
        };
    }

    /** a shape, in data units (its own transform, its drag offset if draggable, then the pen's), recorded for clicks */
    void drawShape(Shape<?> shape, Color color, PositionTransform penTransform) {
        PositionTransform own = shape.getPositionTransform();
        PositionTransform.Translate moved = draggable.get(shape);
        PositionTransform inData = moved == null ? own : new PositionTransform.FofG(moved, own);
        if (penTransform != PositionTransform.NOOP) {
            inData = new PositionTransform.FofG(penTransform, inData);       // where the pen says, after the shape's own
        }
        BitSet recording = new BitSet();
        PointPlotter plotter = dotsPlotter(recording);
        plotter.setNextPlotColor(onBackground(color));
        shape.setPositionTransform(new PositionTransform.FofG(view, inData));
        try {
            shape.draw(plotter);
        } finally {
            shape.setPositionTransform(own);
        }
        drawn.add(new Drawn(shape, recording));
    }

    /**
     * color as drawn on this plot: one that sets no background takes this plot's - a plot on a dialog shows the
     * dialog's grey around its dots, not the terminal's black. On a plot whose own colour sets no background (Legacy's
     * screen), color as it is. null: the plotter's own colour, as before.
     */
    Color onBackground(Color color) {
        Color own = getColor();
        if (color == null || Color.setsBackground(color) || !Color.setsBackground(own)) {
            return color;
        }
        return color.mergeWith(own);
    }

    /** text in the character cell at a grid dot (it replaces what that cell showed) */
    void text(Position dot, String text, Color color) {
        textInCell(cellRow(dot.getRow()), cellCol(dot.getCol()), text, color);
    }

    /** text that clicks as a shape: its characters count as part of shape (a legend line, a bar's name) */
    void text(Position dot, String text, Color color, Shape<?> clicksAs) {
        text(dot, text, color);
        int row = cellRow(dot.getRow());
        int col = cellCol(dot.getCol());
        BitSet cells = new BitSet();
        for (int c = Math.max(0, col); c < col + text.length(); c++) {
            for (int dr = 0; dr < dotsPerCellRow; dr++) {
                for (int dc = 0; dc < dotsPerCellCol; dc++) {
                    int r = row * dotsPerCellRow + dr;
                    int k = c * dotsPerCellCol + dc;
                    if (r >= 0 && r < dots.getHeight() && k < dots.getWidth()) {
                        cells.set(r * dots.getWidth() + k);
                    }
                }
            }
        }
        drawn.add(new Drawn(clicksAs, cells));
    }

    /** text from a character cell on (it replaces what those cells showed) */
    private void textInCell(int row, int col, String text, Color color) {
        for (int i = 0; i < text.length(); i++) {
            int c = col + i;
            if (row < 0 || c < 0 || row >= textLayer.getHeight() || c >= textLayer.getWidth()) {
                continue;
            }
            Plotter.Plot at = textLayer.getPlotAt(row, c);
            if (at != null) {
                at.setPlotChar(text.charAt(i));
                at.setPlotColor(onBackground(color));
            } else {
                textLayer.addPlot(row, c, text.charAt(i), onBackground(color));
            }
        }
    }

    Rectangle dots() {
        return dots;
    }

    // ---- axes -----------------------------------------------------------------------------------

    /** the x axis: at y 0, else along the bottom; the y axis: at x 0, else along the left */
    private double axisY() {
        if (!Double.isNaN(xAxisY)) {
            return Math.max(yMin, Math.min(yMax, xAxisY));
        }
        return (yMin <= 0 && 0 <= yMax) ? 0 : yMin;
    }

    private double axisX() {
        if (!Double.isNaN(yAxisX)) {
            return Math.max(xMin, Math.min(xMax, yAxisX));
        }
        return (xMin <= 0 && 0 <= xMax) ? 0 : xMin;
    }

    private double xStep() {
        return niceStep(xMax - xMin, Math.max(2, dots.getWidth() / dotsPerCellCol / 10));      // a label about every 10 characters
    }

    private double yStep() {
        return niceStep(yMax - yMin, Math.max(2, dots.getHeight() / dotsPerCellRow / 4));      // ... about every 4 rows
    }

    /**
     * Returns the colour to draw the axes in: the one set with axesColor(..), or else this plot's own colour. Never the
     * pen's current colour, which is whatever the caller's drawing used last.
     */
    private Color axesColor() {
        return axesColor != null ? axesColor : getColor();
    }

    /** the axis lines and their ticks */
    private void drawAxes(Pen pen) {
        double axisY = axisY(), axisX = axisX();
        pen.color(axesColor());
        pen.line(axisOverhang ? xMin : axisX, axisY, xMax, axisY);
        pen.line(axisX, axisOverhang ? yMin : axisY, axisX, yMax);
        double xStep = xStep(), yStep = yStep();
        for (double x = Math.ceil(xMin / xStep) * xStep; x <= xMax + xStep / 1e6; x += xStep) {
            if (!axisOverhang && x < axisX) {
                continue;
            }
            Position at = toGrid(x, axisY);
            pen.dot(at.getCol(), at.getRow() - 1);
            if (axisOverhang) {
                pen.dot(at.getCol(), at.getRow() + 1);             // under the axis: the far side
            }
        }
        for (double y = Math.ceil(yMin / yStep) * yStep; y <= yMax + yStep / 1e6; y += yStep) {
            if (!axisOverhang && y < axisY) {
                continue;
            }
            Position at = toGrid(axisX, y);
            if (axisOverhang) {
                pen.dot(at.getCol() - 1, at.getRow());             // left of the axis: the far side
            }
            pen.dot(at.getCol() + 1, at.getRow());
        }
    }

    /** the tick labels: x ones in the character row below the x axis (above, when it runs along the bottom), y ones right of the y axis; an x one that doesn't fit whole is left out */
    private void labelAxes() {
        double axisY = axisY(), axisX = axisX();
        double xStep = xStep(), yStep = yStep();
        int cellsHigh = dots.getHeight() / dotsPerCellRow;
        int axisCellRow = cellRow(toGrid(0, axisY).getRow());
        int xLabelRow = axisCellRow + 1 < cellsHigh ? axisCellRow + 1 : axisCellRow - 1;
        for (double x = Math.ceil(xMin / xStep) * xStep; xTickLabels && x <= xMax + xStep / 1e6; x += xStep) {
            if (!xLabelAtCrossing && Math.abs(x - axisX) < xStep / 1e6) {
                continue;                                         // the corner: the y axis labels it
            }
            if (!axisOverhang && x < axisX) {
                continue;
            }
            String text = xTickLabel != null ? xTickLabel.apply(x) : label(x, xStep);
            int col = cellCol(toGrid(x, axisY).getCol());
            if (text != null && col + text.length() <= textLayer.getWidth()) {     // cut at the right edge, it would mislead: left out
                textInCell(xLabelRow, col, text, axesColor());
            }
        }
        int yLabelCol = cellCol(toGrid(axisX, 0).getCol()) + 1;
        for (double y = Math.ceil(yMin / yStep) * yStep; y <= yMax + yStep / 1e6; y += yStep) {
            if (!axisOverhang && y < axisY) {
                continue;
            }
            textInCell(cellRow(toGrid(axisX, y).getRow()), yLabelCol, label(y, yStep), axesColor());
        }
    }

    private int cellRow(int dotRow) {
        return Math.floorDiv(dotRow - dots.getRow(), dotsPerCellRow);
    }

    private int cellCol(int dotCol) {
        return Math.floorDiv(dotCol - dots.getCol(), dotsPerCellCol);
    }

    /** a round step (1, 2 or 5 times a power of ten) giving about count steps across span */
    static double niceStep(double span, int count) {
        double raw = span / Math.max(1, count);
        double power = Math.pow(10, Math.floor(Math.log10(raw)));
        double fraction = raw / power;
        double nice = fraction < 1.5 ? 1 : fraction < 3.5 ? 2 : fraction < 7.5 ? 5 : 10;
        return nice * power;
    }

    /** a tick label with as many decimals as the step needs */
    static String label(double value, double step) {
        int decimals = Math.max(0, (int) Math.ceil(-Math.log10(step) - 1e-9));
        if (Math.abs(value) < step / 1e6) {
            value = 0;                                            // no "-0"
        }
        return String.format("%." + decimals + "f", value);
    }

    // ---- the mouse ------------------------------------------------------------------------------

    /** the grid dots of the character under the mouse; mouseOnCanvas: the mouse, relative to the screen */
    private Rectangle dotsUnder(Position mouseOnCanvas) {
        Position textLayerOnCanvas = Component.UTIL.getCanvasOffsetFor(textLayer);
        if (mouseOnCanvas == null || textLayerOnCanvas == null) {
            return null;
        }
        Position cell = mouseOnCanvas.offsetAdd(textLayerOnCanvas.negate());
        return new Rectangle.Simple(dots.getRow() + cell.getRow() * dotsPerCellRow, dots.getCol() + cell.getCol() * dotsPerCellCol,
                                    dotsPerCellRow, dotsPerCellCol);
    }

    /**
     * The last drawn shape with a dot in these dots; failing that, the last one with a dot next to
     * them (GRAB_MARGIN) - exactly under the mouse wins over nearby, so the line clicked beats the
     * one below it.
     */
    private Shape<?> shapeAt(Rectangle under, boolean draggableOnly) {
        for (int margin = 0; margin <= GRAB_MARGIN; margin++) {
            Shape<?> found = shapeAt(under, draggableOnly, margin);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private Shape<?> shapeAt(Rectangle under, boolean draggableOnly, int margin) {
        ensurePlotted();                                    // what is where now, not before the last redraw
        for (int i = drawn.size() - 1; i >= 0; i--) {
            Drawn d = drawn.get(i);
            if (draggableOnly && !draggable.containsKey(d.shape)) {
                continue;
            }
            for (int row = under.getRow() - margin; row < under.getRow() + under.getHeight() + margin; row++) {
                for (int col = under.getCol() - margin; col < under.getCol() + under.getWidth() + margin; col++) {
                    if (row < dots.getRow() || col < dots.getCol() || row >= dots.getRow() + dots.getHeight() || col >= dots.getCol() + dots.getWidth()) {
                        continue;
                    }
                    if (d.dotsSet.get((row - dots.getRow()) * dots.getWidth() + (col - dots.getCol()))) {
                        return d.shape;
                    }
                }
            }
        }
        return null;
    }

    /** the last drawn shape at (or next to) a grid dot; null: none */
    Shape<?> shapeAt(Position dot) {
        return shapeAt(new Rectangle.Simple(dot.getRow(), dot.getCol(), 1, 1), false);
    }

    private Vec2<?> middleOf(Rectangle under) {
        return toData(new Position.Simple(under.getRow() + under.getHeight() / 2, under.getCol() + under.getWidth() / 2));
    }

    @Override
    public void onClick(EventBus eventBus) {
        // a click without a position: nothing to tell
    }

    @Override
    public void onClick(ApplicationMouseEvent e) {
        // a click comes relative to this component: make it relative to the screen
        Position meOnCanvas = Component.UTIL.getCanvasOffsetFor(this);
        if (meOnCanvas == null || e.getMousePosition() == null) {
            return;
        }
        Rectangle under = dotsUnder(e.getMousePosition().offsetAdd(meOnCanvas));
        pressed = under;                                          // a drag that follows starts here (onDragStart)
        if (onClick == null || under == null) {
            return;
        }
        onClick.accept(new Click(shapeAt(under, false), middleOf(under), e.getEventBus()));
    }

    @Override
    public boolean onDragStart(ApplicationMouseEvent e) {
        dragging = null;
        panning = false;
        reporting = null;
        // where the button went down, not where the first move got to: a quick drag is a move or two off the
        // shape before it is reported as a drag (a drag comes relative to the screen)
        Rectangle under = pressed != null ? pressed : dotsUnder(e.getMousePosition());
        pressed = null;
        if (under == null) {
            return false;
        }
        Shape<?> shape = shapeAt(under, true);
        if (shape == null && onDrag != null) {
            shape = shapeAt(under, false);
            if (shape != null) {                                  // a shape you move yourself: told, not moved
                reporting = shape;
                report(Drag.Phase.START, middleOf(under), e);
                return true;
            }
        }
        if (shape == null) {
            if (!panByDrag) {
                return false;
            }
            panning = true;                                       // empty space: move the view
            panFrom = middleOf(under);
            return true;
        }
        dragging = DragMove.of(draggable.get(shape));             // its offset, in your numbers
        dragging.start(middleOf(under));
        return true;
    }

    @Override
    public boolean onDrag(ApplicationMouseEvent e) {
        Rectangle under = dotsUnder(e.getMousePosition());
        if (reporting != null) {
            if (under != null) {
                report(Drag.Phase.MOVE, middleOf(under), e);
            }
            return true;
        }
        if (panning && under != null) {
            Vec2<?> now = middleOf(under);                        // the grabbed point goes back under the mouse
            pan(panFrom.getX() - now.getX(), panFrom.getY() - now.getY());
            e.getEventBus().raiseEvent(new RequestUpdateCanvasEvent(this));
            return true;
        }
        if (dragging == null || under == null) {
            return false;
        }
        dragging.moveTo(middleOf(under));
        redraw();
        e.getEventBus().raiseEvent(new RequestUpdateCanvasEvent(this));
        return true;
    }

    @Override
    public boolean onDragStop(ApplicationMouseEvent e) {
        boolean was = dragging != null || panning || reporting != null;
        if (reporting != null) {
            report(Drag.Phase.STOP, reportedAt, e);
        }
        dragging = null;
        panning = false;
        reporting = null;
        return was;
    }

    /**
     * Tells the onDrag listener where the dragged shape is now, then redraws, so the shape is shown where the mouse put
     * it.
     */
    private void report(Drag.Phase phase, Vec2<?> at, ApplicationMouseEvent e) {
        reportedAt = at;
        onDrag.accept(new Drag(reporting, at, phase, e.getEventBus()));
        redraw();
        if (e.getEventBus() != null) {
            e.getEventBus().raiseEvent(new RequestUpdateCanvasEvent(this));
        }
    }

    // ---- focus ----------------------------------------------------------------------------------

    @Override
    public Focusable asFocusable() {
        return focus.asFocusable();
    }

    @Override
    public KeyboardHandler asKeyboardHandler() {
        return focus.asKeyboardHandler();
    }
}

package mizzen.components.inspect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import mizzen.components.Component;
import mizzen.components.TextComponent;
import mizzen.components.composite.Composite;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.Colors;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;
import mizzen.util.StringUtils;

/**
 * Draws a frame around a component, one cell outside it, so the component itself stays readable: four lines in a
 * bright colour (┏━┓ ┃ ┃ ┗━┛) laid over the screen. The component and its layout are not changed.
 * <p/>
 * The four lines are children of the panel given (usually the app's main panel), kept on top of the other children.
 * They are made once and only moved, so a window added to that panel later (an inspector's window) stays above them.
 * <pre>
 *     ComponentHighlighter highlighter = new ComponentHighlighter((Composite) tApp.getMainApplicationPanel());
 *     highlighter.highlight(nameField);     // framed
 *     highlighter.update();                 // after a resize or a move: the frame follows it
 *     highlighter.highlight(null);          // no frame
 * </pre>
 * The frame is cut at the panel's edges. A component that is not on the screen (hidden, removed, or in a tab not
 * shown) gets no frame.
 */
public class ComponentHighlighter {

    private final Composite over;
    private final TextComponent top;
    private final TextComponent left;
    private final TextComponent right;
    private final TextComponent bottom;
    private Component<?> target;               // what is framed; null: nothing
    private Rectangle placedAt;                 // where the frame was last put (on the canvas); null: not shown

    /**
     * Makes the frame's four lines in the bright purple used for highlights, hidden until something is highlighted.
     */
    public ComponentHighlighter(Composite over) {
        this(over, Colors.BPur);
    }

    /**
     * Makes the frame's four lines in color, as children of over (kept on top), hidden until something is
     * highlighted.
     */
    public ComponentHighlighter(Composite over, Color color) {
        if (over == null) {
            throw new IllegalArgumentException("ComponentHighlighter: no panel to draw the frame on");
        }
        this.over = over;
        this.top = line(color);
        this.left = line(color);
        this.right = line(color);
        this.bottom = line(color);
    }

    private TextComponent line(Color color) {
        TextComponent line = new TextComponent(color, " ");
        over.add(Position.ZERO, line);
        over.keepOnTop(line);
        line.hide();
        return line;
    }

    /**
     * Frames component; null removes the frame.
     */
    public ComponentHighlighter highlight(Component<?> component) {
        this.target = component;
        placeAt(whereOnCanvas(component));
        return this;
    }

    /**
     * Returns the component framed, or null if none.
     */
    public Component<?> getHighlighted() {
        return target;
    }

    /**
     * Returns the frame's own four lines, so a tree of the panel's components can leave them out.
     */
    public List<Component<?>> getFrameLines() {
        List<Component<?>> lines = new ArrayList<Component<?>>();
        Collections.addAll(lines, top, left, right, bottom);
        return lines;
    }

    /**
     * Puts the frame where the component is now, if it moved or changed size since the frame was placed. Returns true
     * if the frame changed (so the caller knows the screen needs drawing again).
     */
    public boolean update() {
        Rectangle now = whereOnCanvas(target);
        if (sameRectangle(now, placedAt)) {
            return false;
        }
        placeAt(now);
        return true;
    }

    /**
     * Puts the frame around the rectangle (on the canvas), or hides it for null.
     */
    private void placeAt(Rectangle onCanvas) {
        placedAt = onCanvas;
        if (onCanvas == null) {
            for (TextComponent line : new TextComponent[] { top, left, right, bottom }) {
                line.hide();
            }
            return;
        }
        place(onCanvas);
    }

    private static boolean sameRectangle(Rectangle a, Rectangle b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.getRow() == b.getRow() && a.getCol() == b.getCol() && a.getHeight() == b.getHeight() && a.getWidth() == b.getWidth();
    }

    /**
     * Returns where component is on the canvas (row, column, height, width), or null if it is not on the screen or has
     * no size.
     */
    private static Rectangle whereOnCanvas(Component<?> component) {
        if (component == null || component.getHeight() < 1 || component.getWidth() < 1) {
            return null;
        }
        Position at = Component.UTIL.getCanvasOffsetFor(component);
        return at == null ? null : new Rectangle.Simple(at.getRow(), at.getCol(), component.getHeight(), component.getWidth());
    }

    /**
     * Puts the four lines one cell outside the rectangle (given on the canvas), relative to the panel's inside. A
     * line, or the part of one, that would fall outside the panel's inside is left out: the panel would otherwise grow
     * to hold it.
     */
    private void place(Rectangle onCanvas) {
        Position origin = insideOnCanvas();
        if (origin == null) {
            return;
        }
        int topRow = onCanvas.getRow() - origin.getRow() - 1;
        int leftCol = onCanvas.getCol() - origin.getCol() - 1;
        int high = onCanvas.getHeight();
        int wide = onCanvas.getWidth();
        String across = StringUtils.repeat("━", wide);
        horizontal(top, topRow, leftCol, "┏" + across + "┓");
        horizontal(bottom, topRow + high + 1, leftCol, "┗" + across + "┛");
        vertical(left, topRow + 1, leftCol, high);
        vertical(right, topRow + 1, leftCol + wide + 1, high);
    }

    /**
     * Shows a one-row line at (row, col) of the panel, cut to the panel's width; hidden if it falls outside the panel.
     */
    private void horizontal(TextComponent line, int row, int col, String text) {
        int from = Math.max(0, -col);
        int to = Math.min(text.length(), insideWidth() - col);
        if (row < 0 || row >= insideHeight() || from >= to) {
            line.hide();
            return;
        }
        show(line, row, col + from, text.substring(from, to));
    }

    /**
     * Shows a one-column line of high rows from (row, col) of the panel, cut to the panel's height; hidden if it falls
     * outside the panel.
     */
    private void vertical(TextComponent line, int row, int col, int high) {
        int from = Math.max(0, -row);
        int to = Math.min(high, insideHeight() - row);
        if (col < 0 || col >= insideWidth() || from >= to) {
            line.hide();
            return;
        }
        String side = StringUtils.repeat("┃\n", to - from);
        show(line, row + from, col, side.substring(0, side.length() - 1));
    }

    /**
     * Returns where the panel's inside starts on the canvas: where a child added at (0, 0) goes. A panel with a
     * border places its children inside it, one row down and one column in.
     */
    private Position insideOnCanvas() {
        Position at = Component.UTIL.getCanvasOffsetFor(over);
        return at == null || !over.hasBorder() ? at : at.offsetAdd(1, 1);
    }

    private int insideHeight() {
        return over.hasBorder() ? over.getHeight() - 2 : over.getHeight();
    }

    private int insideWidth() {
        return over.hasBorder() ? over.getWidth() - 2 : over.getWidth();
    }

    private void show(TextComponent line, int row, int col, String text) {
        line.setTextAndResize(text);
        over.moveChildTo(row, col, line);
        line.show();
    }
}

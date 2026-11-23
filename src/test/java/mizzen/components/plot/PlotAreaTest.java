package mizzen.components.plot;

import mizzen.components.plot.shape.Line;
import mizzen.components.plot.shape.RectangleShape;
import mizzen.components.plot.shape.Shape;
import mizzen.controlcodes.color.Colors;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;
import mizzen.geom.position.Vec2;
import junit.framework.TestCase;

/**
 * PlotArea: your numbers (y up) mapped onto its grid. These use the plain-character grid - one dot
 * per character - so what was plotted can be read back character by character.
 */
public class PlotAreaTest extends TestCase {

    /** an 11 x 11 plot showing x 0..10, y 0..10: one data unit per dot */
    private PlotArea area(int size) {
        return new PlotArea(Colors.Gre, new Dimension.Simple(size, size), RenderType.ASCII)
                .setVisibleRange(0, 10, 0, 10);
    }

    // its grid, drawn - a PlotArea plots when it is drawn (redraw only asks for it), as the screen would draw it
    private static Plotter characters(PlotArea area) {
        area.getSegmentsBuffer();
        return (Plotter) area.getWrappedComponent();
    }

    public void testToGridAndBackAgain() {
        PlotArea area = area(11);
        Vec2<?> back = area.toData(area.toGrid(3, 7));
        assertEquals(3f, back.getX(), 1e-4);
        assertEquals(7f, back.getY(), 1e-4);
    }

    public void testYIsUp() {
        PlotArea area = area(11);
        assertEquals("y 10 is the top row", 0, area.toGrid(0, 10).getRow());
        assertEquals("y 0 is the bottom row", 10, area.toGrid(0, 0).getRow());
        assertEquals("x 0 is the left column", 0, area.toGrid(0, 0).getCol());
    }

    public void testEqualScalingKeepsProportionsAndCentres() {
        PlotArea area = new PlotArea(Colors.Gre, new Dimension.Simple(20, 20), RenderType.BRAILLE)   // 40 x 80 dots
                .setVisibleRange(0, 10, 0, 10)
                .scaling(PlotArea.Scaling.EQUAL);
        Position origin = area.toGrid(0, 0);
        int tenAcross = area.toGrid(10, 0).getCol() - origin.getCol();
        int tenUp = origin.getRow() - area.toGrid(0, 10).getRow();
        assertEquals("ten units as wide as they are tall (Braille dots are square)", tenAcross, tenUp, 1);
        // 40 dots wide, 80 tall: the width is filled, the height centred
        assertEquals("fills the width", 0, origin.getCol());
        assertTrue("a margin above", area.toGrid(0, 10).getRow() > 0);
        assertEquals("as much below", area.toGrid(0, 10).getRow(), 79 - origin.getRow(), 1);
    }

    public void testAShapeIsDrawnInDataUnits() {
        PlotArea area = area(11).onDraw((pen) -> pen.draw(new Line(0, 0, 10, 10)));
        for (int y = 0; y <= 10; y++) {
            Position at = area.toGrid(y, y);
            assertNotNull("the diagonal at " + y, characters(area).getCharAt(at.getRow(), at.getCol()));
        }
        assertNull("off the line", characters(area).getCharAt(area.toGrid(2, 8).getRow(), area.toGrid(2, 8).getCol()));
    }

    /** a zoomed shape is scaled at its corners - so it has no gaps (moving each plotted dot would leave them) */
    public void testAZoomedShapeHasNoGaps() {
        PlotArea area = new PlotArea(Colors.Gre, new Dimension.Simple(21, 21), RenderType.ASCII)
                .setVisibleRange(0, 2, 0, 2)                                       // ten dots per data unit
                .onDraw((pen) -> pen.draw(new Line(0f, 0f, 2f, 2f, null)));
        for (int row = 0; row <= 20; row++) {
            boolean found = false;
            for (int col = 0; col <= 20; col++) {
                found |= characters(area).getCharAt(row, col) != null;
            }
            assertTrue("row " + row + " has the line", found);
        }
    }

    public void testAClickFindsTheLastDrawnShapeUnderIt() {
        Shape<?> back = new RectangleShape(new Rectangle.Simple(2, 2, 5, 5)).setFilled(true);
        Shape<?> front = new Line(0, 5, 10, 5);
        PlotArea area = area(11).onDraw((pen) -> pen.draw(back).draw(front));
        assertSame("on the line, drawn last", front, area.shapeAt(area.toGrid(5, 5)));
        assertSame("on the rectangle only", back, area.shapeAt(area.toGrid(4, 3)));
        assertNull("on nothing", area.shapeAt(area.toGrid(9, 9)));
    }

    public void testTextReplacesWhatTheCharacterShowed() {
        PlotArea area = area(11).onDraw((pen) -> pen.line(0, 5, 10, 5).text(2, 5, "hi"));
        Position at = area.toGrid(2, 5);
        assertEquals("h", characters(area).getCharAt(at.getRow(), at.getCol()));
        assertEquals("i", characters(area).getCharAt(at.getRow(), at.getCol() + 1));
    }

    public void testFunctionAndFillUnder() {
        PlotArea area = area(11).onDraw((pen) -> pen.fillUnder((x) -> 4, 2, 6));
        assertNotNull("under the curve", characters(area).getCharAt(area.toGrid(4, 2).getRow(), area.toGrid(4, 2).getCol()));
        assertNull("above the curve", characters(area).getCharAt(area.toGrid(4, 6).getRow(), area.toGrid(4, 6).getCol()));
        assertNull("outside from..to", characters(area).getCharAt(area.toGrid(8, 2).getRow(), area.toGrid(8, 2).getCol()));
    }

    private boolean plotted(PlotArea area, double x, double y) {
        Position at = area.toGrid(x, y);
        return characters(area).getCharAt(at.getRow(), at.getCol()) != null;
    }

    public void testPenTranslateMovesWhatFollowsAndRestoreComesBack() {
        PlotArea area = area(11).onDraw((pen) -> pen
                .save().translate(5, 5).line(0, 0, 2, 0).restore()
                .line(0, 0, 2, 0));
        assertTrue("moved", plotted(area, 6, 5));
        assertTrue("and back after restore", plotted(area, 1, 0));
        assertFalse(plotted(area, 6, 0));
    }

    public void testPenRotateTurnsCounterClockwiseWithYUp() {
        PlotArea area = area(11).onDraw((pen) -> pen.rotate(90).line(0, 0, 4, 0));
        assertTrue("now pointing up", plotted(area, 0, 3));
        assertFalse("not along x any more", plotted(area, 3, 0));
    }

    public void testPenScaleAppliesToAShapeAtItsCorners() {
        PlotArea area = area(11).onDraw((pen) -> pen.scale(2).draw(new Line(0, 0, 2, 0)));
        assertTrue("twice as long", plotted(area, 4, 0));
        assertTrue("no gaps", plotted(area, 3, 0));
    }

    public void testRestoreWithoutSaveFailsClearly() {
        try {
            area(11).onDraw((pen) -> pen.restore()).getSegmentsBuffer();      // the error comes when it is drawn
            fail("expected an error");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("save"));
        }
    }

    public void testNiceSteps() {
        assertEquals(1.0, PlotArea.niceStep(10, 10), 1e-9);
        assertEquals(0.5, PlotArea.niceStep(2 * Math.PI, 12), 1e-9);
        assertEquals(20.0, PlotArea.niceStep(100, 5), 1e-9);
        assertEquals("0.5", PlotArea.label(0.5, 0.5));
        assertEquals("no minus zero", "0.0", PlotArea.label(-1e-12, 0.5));
        assertEquals("3", PlotArea.label(3, 1));
    }

    /** a drag on a shape you move yourself (onDrag) is reported in your numbers - start, each move, stop - not done */
    public void testADragOnAShapeIsReported() {
        Shape<?> label = new RectangleShape(new Rectangle.Simple(0, 0, 1, 1));
        java.util.List<String> heard = new java.util.ArrayList<String>();
        double[] x = { 5 };
        PlotArea area = new PlotArea(Colors.Gre, new Dimension.Simple(21, 21), RenderType.ASCII)
                .setVisibleRange(0, 20, 0, 20)
                .onDraw((pen) -> pen.text(x[0], 10, "node", label));
        area.onDrag((drag) -> {
            heard.add(drag.phase() + " " + (drag.shape() == label) + String.format(" %.0f,%.0f", drag.at().getX(), drag.at().getY()));
            x[0] = drag.at().getX();                                        // moved by its owner
        });
        area.redraw();
        area.setCanvasOffset(Position.ZERO);                                 // on the canvas's top left: the mouse is in its cells
        Position on = area.toGrid(5, 10);                                    // one dot a character: the cell
        mizzen.supportfortesting.SyncEventLoop bus = new mizzen.supportfortesting.SyncEventLoop();
        assertTrue(area.onDragStart(mizzen.events.mouse.MouseEventsForTesting.drag(on.getRow(), on.getCol(), bus)));
        assertTrue(area.onDrag(mizzen.events.mouse.MouseEventsForTesting.drag(on.getRow(), on.getCol() + 4, bus)));
        assertTrue(area.onDragStop(mizzen.events.mouse.MouseEventsForTesting.up(on.getRow(), on.getCol() + 4, bus)));
        assertEquals("[START true 5,10, MOVE true 9,10, STOP true 9,10]", heard.toString());
        assertSame("drawn where its owner put it", label, area.shapeAt(area.toGrid(9, 10)));
    }

    /** a quick drag: the press on the shape, the first move already off it - the drag still starts on the shape */
    public void testADragStartsWhereTheButtonWentDown() {
        Shape<?> label = new RectangleShape(new Rectangle.Simple(0, 0, 1, 1));
        java.util.List<String> heard = new java.util.ArrayList<String>();
        PlotArea area = new PlotArea(Colors.Gre, new Dimension.Simple(21, 21), RenderType.ASCII)
                .setVisibleRange(0, 20, 0, 20)
                .onDraw((pen) -> pen.text(5, 10, "node", label));
        area.onDrag((drag) -> heard.add(drag.phase() + " " + (drag.shape() == label)));
        area.redraw();
        area.setCanvasOffset(Position.ZERO);
        Position on = area.toGrid(5, 10);
        mizzen.supportfortesting.SyncEventLoop bus = new mizzen.supportfortesting.SyncEventLoop();
        area.onClick(mizzen.events.mouse.MouseEventsForTesting.click(on.getRow(), on.getCol(), bus));
        assertTrue(area.onDragStart(mizzen.events.mouse.MouseEventsForTesting.drag(on.getRow() + 3, on.getCol() - 2, bus)));
        assertEquals("[START true]", heard.toString());
    }

    /** a drag on empty space is not reported: it pans, or does nothing */
    public void testADragOnNothingIsNotReported() {
        java.util.List<String> heard = new java.util.ArrayList<String>();
        PlotArea area = area(21).onDraw((pen) -> pen.point(1, 1));
        area.onDrag((drag) -> heard.add(drag.phase().toString()));
        area.redraw();
        area.setCanvasOffset(Position.ZERO);
        mizzen.supportfortesting.SyncEventLoop bus = new mizzen.supportfortesting.SyncEventLoop();
        assertFalse(area.onDragStart(mizzen.events.mouse.MouseEventsForTesting.drag(10, 15, bus)));
        assertTrue(heard.isEmpty());
    }
    /** redraw only asks: many redraws between two frames (simulation ticks) run onDraw once, when it is drawn, with the latest state */
    public void testRedrawsBetweenFramesPlotOnceWithTheLatestState() {
        int[] runs = { 0 };
        double[] x = { 1 };
        PlotArea area = area(11).onDraw((pen) -> {
            runs[0]++;
            pen.point(x[0], 5);
        });
        area.getSegmentsBuffer();
        runs[0] = 0;
        for (int tick = 2; tick <= 9; tick++) {
            x[0] = tick;
            area.redraw();
        }
        assertEquals("nothing plotted between frames", 0, runs[0]);
        area.getSegmentsBuffer();
        assertEquals("once, at the frame", 1, runs[0]);
        Position at = area.toGrid(9, 5);
        assertNotNull("the latest state's point", characters(area).getPlotAt(at.getRow(), at.getCol()));
    }
}

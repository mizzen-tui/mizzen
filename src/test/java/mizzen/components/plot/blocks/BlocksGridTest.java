package mizzen.components.plot.blocks;

import junit.framework.TestCase;
import mizzen.components.plot.Plotter;
import mizzen.components.plot.grid.BlocksGridContext;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.Colors;
import mizzen.geom.Dimension;
import mizzen.geom.position.Position;

/** a character of a blocks grid shows the 2 x 2 dots plotted in it, in at most two colours */
public class BlocksGridTest extends TestCase {

    private final BlocksGrid grid = new BlocksGrid(Colors.Gre, new Dimension.Simple(4, 4));

    private Plotter.Plot at(int row, int col) {
        return grid.getPlotter().getPlotAt(row, col);
    }

    // compared by their codes: the same colour may be two objects
    private static void assertSameColour(String what, Color expected, Color actual) {
        assertEquals(what, 0, new Color.ColorComparator().compare(expected, actual));
    }

    private static Color codes(int... codes) {
        return Colors.ColorFromCodes.instance(codes);
    }

    public void testTwoByTwoDotsACharacter() {
        assertEquals(8, grid.getGridRectangle().getHeight());
        assertEquals(8, grid.getGridRectangle().getWidth());
        assertEquals("the mouse: a character to its top left dot", new Position.Simple(2, 6),
                new BlocksGridContext(grid).mapCharPositionToGridPosition(new Position.Simple(1, 3)));
    }

    /** one colour: the dots' shape, the cell's own background elsewhere */
    public void testOneColourTakesTheShapeOfItsDots() {
        grid.plotPosition(0, 0, Colors.Pur);
        assertEquals('▘', at(0, 0).getPlotChar());
        grid.plotPosition(1, 1, Colors.Pur);
        assertEquals('▚', at(0, 0).getPlotChar());
        grid.plotPosition(0, 3, Colors.Pur);
        assertEquals("the next character", '▝', at(0, 1).getPlotChar());
        grid.plotPosition(3, 2, Colors.Pur);
        grid.plotPosition(3, 3, Colors.Pur);
        assertEquals("a bottom: low, on any character row", '▄', at(1, 1).getPlotChar());
        assertSame(Colors.Pur, at(0, 0).getPlotColor());
    }

    /** every dot in one colour: '▀' on that colour as background - the whole cell, in any terminal */
    public void testAFullCharacter() {
        for (int dot = 0; dot < 4; dot++) {
            grid.plotPosition(2 + dot / 2, 2 + dot % 2, Colors.Pur);
        }
        assertEquals('▀', at(1, 1).getPlotChar());
        assertSameColour("purple on purple", Color.textOn(Colors.Pur, Colors.On_Pur), at(1, 1).getPlotColor());
    }

    /** two colours: the top left's shape, on the other as background - not the other's inverse */
    public void testTwoColoursShareACharacter() {
        grid.plotPosition(0, 0, Colors.Pur);
        grid.plotPosition(0, 1, Colors.Pur);
        grid.plotPosition(1, 0, Colors.Pur);
        grid.plotPosition(1, 1, Colors.Cya);
        assertEquals('▛', at(0, 0).getPlotChar());
        assertSameColour("purple on cyan", Color.textOn(Colors.Pur, Colors.On_Cya), at(0, 0).getPlotColor());
    }

    /** the theme colours are 24-bit colours made from codes: the other colour shows too */
    public void testTwoColoursMadeFromCodes() {
        grid.plotPosition(0, 0, codes(38, 2, 200, 100, 50));
        grid.plotPosition(0, 1, codes(38, 2, 200, 100, 50));
        grid.plotPosition(1, 0, codes(38, 2, 10, 20, 30));
        grid.plotPosition(1, 1, codes(38, 2, 10, 20, 30));
        assertEquals('▀', at(0, 0).getPlotChar());
        assertSameColour("both", codes(38, 2, 200, 100, 50, 48, 2, 10, 20, 30), at(0, 0).getPlotColor());
    }

    /** three named colours: the two with most dots stay; a tie goes to the one drawn last; the rest join the last */
    public void testThreeNamedColoursBecomeTwo() {
        grid.plotPosition(0, 0, Colors.Pur);
        grid.plotPosition(0, 1, Colors.Pur);
        grid.plotPosition(1, 0, Colors.Cya);
        grid.plotPosition(1, 1, Colors.Yel);                 // a tie with cyan, drawn last: yellow stays, cyan joins it
        assertEquals('▀', at(0, 0).getPlotChar());
        assertSameColour("purple on yellow", Color.textOn(Colors.Pur, Colors.On_Yel), at(0, 0).getPlotColor());
    }

    /** four 24-bit colours (an image): split into the two groups nearest their averages */
    public void testFourPixelsSplitIntoTwoAverages() {
        grid.plotPosition(0, 0, Colors.fromRGBFG(10, 10, 10));
        grid.plotPosition(0, 1, Colors.fromRGBFG(250, 250, 250));
        grid.plotPosition(1, 0, Colors.fromRGBFG(20, 20, 20));
        grid.plotPosition(1, 1, Colors.fromRGBFG(240, 240, 240));
        assertEquals("dark on the left", '▌', at(0, 0).getPlotChar());
        assertSameColour("their averages", codes(38, 2, 15, 15, 15, 48, 2, 245, 245, 245), at(0, 0).getPlotColor());
    }

    /** a dot plotted again takes the new colour */
    public void testPlottedAgain() {
        grid.plotPosition(0, 0, Colors.Pur);
        grid.plotPosition(0, 0, Colors.Cya);
        assertEquals('▘', at(0, 0).getPlotChar());
        assertSame(Colors.Cya, at(0, 0).getPlotColor());
    }

    public void testAsBackground() {
        assertSameColour("purple", Colors.On_Pur, Color.asBackground(Colors.Pur));
        assertSameColour("bold: the bright background", Colors.On_IPur, Color.asBackground(Colors.BPur));
        assertSame("a background stays", Colors.On_Pur, Color.asBackground(Colors.On_Pur));
        assertSameColour("24-bit", codes(48, 2, 1, 2, 3), Color.asBackground(Colors.RGBColorForeground.instance(1, 2, 3)));
        assertSameColour("256 colours: bold dropped", codes(48, 5, 200), Color.asBackground(codes(1, 38, 5, 200)));
        assertSameColour("the foreground's, of white on purple", Colors.On_IWhi, Color.asBackground(Colors.Pur.invert()));
    }
}

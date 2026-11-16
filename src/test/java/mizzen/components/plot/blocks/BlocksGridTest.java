package mizzen.components.plot.blocks;

import junit.framework.TestCase;
import mizzen.components.plot.Plotter;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.Colors;
import mizzen.geom.Dimension;

/** a character of a blocks grid shows the dots plotted in its two halves, each in its own colour */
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

    public void testTheTopHalfAlone() {
        grid.plotPosition(2, 1, Colors.Pur);                    // character row 1, top
        assertEquals('▀', at(1, 1).getPlotChar());
        assertEquals(Colors.Pur, at(1, 1).getPlotColor());
    }

    /** a bottom dot is drawn low, whichever character row it is on (even rows were drawn as tops) */
    public void testTheBottomHalfAlone() {
        grid.plotPosition(1, 1, Colors.Pur);                    // character row 0, bottom
        grid.plotPosition(3, 2, Colors.Pur);                    // character row 1, bottom
        assertEquals('▄', at(0, 1).getPlotChar());
        assertEquals('▄', at(1, 2).getPlotChar());
        assertEquals(Colors.Pur, at(0, 1).getPlotColor());
    }

    /** one colour in both halves: '▀' on that colour as background - the whole cell, in any terminal */
    public void testBothHalvesInOneColourFillTheCharacter() {
        grid.plotPosition(2, 1, Colors.Pur);
        grid.plotPosition(3, 1, Colors.Pur);
        assertEquals('▀', at(1, 1).getPlotChar());
        assertSameColour("purple on purple", Color.textOn(Colors.Pur, Colors.On_Pur), at(1, 1).getPlotColor());
    }

    /** two colours: the top's as text on '▀', the bottom's as the background - not the bottom's inverse */
    public void testTwoColoursShareTheCharacter() {
        grid.plotPosition(2, 1, Colors.Pur);
        grid.plotPosition(3, 1, Colors.Cya);
        assertEquals('▀', at(1, 1).getPlotChar());
        assertSameColour("purple on cyan", Color.textOn(Colors.Pur, Colors.On_Cya), at(1, 1).getPlotColor());
    }

    /** the theme colours are 24-bit colours made from codes: their bottom half shows too */
    public void testTwoColoursMadeFromCodes() {
        Color top = codes(38, 2, 200, 100, 50);
        Color bottom = codes(38, 2, 10, 20, 30);
        grid.plotPosition(0, 0, top);
        grid.plotPosition(1, 0, bottom);
        assertEquals('▀', at(0, 0).getPlotChar());
        assertSameColour("both", codes(38, 2, 200, 100, 50, 48, 2, 10, 20, 30), at(0, 0).getPlotColor());
    }

    /** a dot plotted again takes the new colour */
    public void testPlottedAgain() {
        grid.plotPosition(2, 1, Colors.Pur);
        grid.plotPosition(3, 1, Colors.Pur);
        grid.plotPosition(3, 1, Colors.Cya);
        assertSameColour("purple on cyan", Color.textOn(Colors.Pur, Colors.On_Cya), at(1, 1).getPlotColor());
        grid.plotPosition(2, 1, Colors.Cya);
        assertSameColour("cyan on cyan", Color.textOn(Colors.Cya, Colors.On_Cya), at(1, 1).getPlotColor());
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

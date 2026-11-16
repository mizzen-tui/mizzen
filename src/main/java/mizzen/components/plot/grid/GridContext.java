package mizzen.components.plot.grid;

import mizzen.components.Component;
import mizzen.components.plot.Plotter;
import mizzen.components.plot.PointPlotter;
import mizzen.components.plot.blocks.BlocksGrid;
import mizzen.components.plot.braille.BrailleGrid;
import mizzen.components.plot.RenderType;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.Colors;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;

/**
 * Abstraction of a grid.   
 * 
 * <p/>
 * 
 * We do this extra layer of abstraction so that when we plot shapes using PlotShapeController objects,
 * these controllers do not have to know exactly the type of grid implementation (Braille/Blocks/Simple)that is being invoked.
 * 
 * <p/>
 * 
 * It just needs to interact with this Grid context object.
 * 
 * @author dbalme
 *
 */
public interface GridContext {
    PointPlotter asPointPlotter();
    Rectangle getGridRectangle();
    Component<?> asComponent();
    boolean isDirty();
    Position mapCharPositionToGridPosition(Position mousePosition);

    /**
     * A grid by name, as games and settings give it: "braille", "block", or "simple" (also "ascii": one character a
     * point); anything else is braille.
     */
    public static GridContext getGridContextFromType(String gridContextType) {
        if ("block".equalsIgnoreCase(gridContextType)) {
            return getGridContextFromType(RenderType.BLOCK);
        }
        if ("simple".equalsIgnoreCase(gridContextType) || "ascii".equalsIgnoreCase(gridContextType)) {
            return getGridContextFromType(RenderType.ASCII);
        }
        return getGridContextFromType(RenderType.BRAILLE);
    }

    public static GridContext getGridContextFromType(RenderType renderType) {
        return getGridContextFromType(renderType, Colors.Gre);
    }

    /** BRAILLE: 2 x 4 dots a character; BLOCK: 1 x 2 (half blocks); ASCII: one character a point. Null is braille */
    public static GridContext getGridContextFromType(RenderType renderType, Color color) {
        if (RenderType.BLOCK.equals(renderType)) {
            return new BlocksGridContext(new BlocksGrid(color, Dimension.ZERO));
        }
        if (RenderType.ASCII.equals(renderType)) {
            return new PlotterGridContext(new Plotter(color, Dimension.ZERO));
        }
        return new BrailleGridContext(new BrailleGrid(color, Dimension.ZERO));
    }

}

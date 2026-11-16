package mizzen.components.plot.blocks;

import mizzen.components.plot.Plotter;
import mizzen.controlcodes.color.Color;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;

public class BlocksUtils {

    static char BLOCK_PLOT_CHAR_TOP    = '▀';
    static char BLOCK_PLOT_CHAR_BOTTOM = '▄';
    static char BLOCK_PLOT_CHAR_FULL   = '█';

    public static boolean isBlockChar(char theChar) {
        return theChar == BLOCK_PLOT_CHAR_TOP || theChar == BLOCK_PLOT_CHAR_BOTTOM || theChar == BLOCK_PLOT_CHAR_FULL;
    }

    public static Position gridPosToComponentPosition(Position gridPosition) {
        return new Position.Simple(gridPosition.getRow() / 2, gridPosition.getCol());
    }

    public static Dimension componentDimensionToGridDimension(Dimension componentDimension) {
        return new Dimension.Simple(componentDimension.getHeight() * 2, componentDimension.getWidth());
    }

    /**
     * A grid rectangle in relation to a component rectangle is 1 * (times) wider
     * and 2 * taller.
     */
    public static Rectangle componentRectangleToGridRectangle(final Rectangle componentRectangle) {
        return new Rectangle.Delegate(componentRectangle) {
            @Override
            public int getCol() {
                return super.getCol();
            }

            @Override
            public int getRow() {
                return super.getRow() * 2;
            }

            @Override
            public int getWidth() {
                return super.getWidth();
            }

            @Override
            public int getHeight() {
                return super.getHeight() * 2;
            }
        };
    }

    /**
     * Plots one dot of a character: grid rows 2n and 2n+1 are the top and bottom halves of character row n. Each half
     * keeps its own colour, and the character shows them:
     * <pre>
     *     top only           '▀' in the top's colour (the cell's own background below it)
     *     bottom only        '▄' in the bottom's colour
     *     both               '▀' in the top's colour, on the bottom's colour as background
     * </pre>
     * Both halves in one colour are drawn that way too, not as '█': a background fills the whole cell in every
     * terminal, where some fonts draw '█' short of the line spacing, leaving seams between rows. ('█' only when the
     * colour has no background form.)
     * A dot plotted again takes the new colour, as on any grid.
     */
    public static BlocksPlot setBlockPixel(BlocksPlot plot, Position gridPosition, Color plotColor) {
        if (gridPosition.getRow() % 2 == 0) {
            plot.top = plotColor;
        } else {
            plot.bottom = plotColor;
        }
        plot.show();
        return plot;
    }

    /** a character of a blocks grid: the colours of its top and bottom halves (null: not plotted) */
    public static class BlocksPlot extends Plotter.Plot {
        private Color top;
        private Color bottom;

        public BlocksPlot(int row, int col, Color plotColor) {
            super(row, col, ' ', plotColor);
        }

        public Color getTop() {
            return top;
        }

        public Color getBottom() {
            return bottom;
        }

        private void show() {
            if (bottom == null) {
                plotChar = BLOCK_PLOT_CHAR_TOP;
                plotColor = top;
            } else if (top == null) {
                plotChar = BLOCK_PLOT_CHAR_BOTTOM;
                plotColor = bottom;
            } else {                                    // one colour or two: '▀' on the bottom's colour as background
                Color under = Color.asBackground(sameColor(top, bottom) ? top : bottom);
                plotChar = under == null ? BLOCK_PLOT_CHAR_FULL : BLOCK_PLOT_CHAR_TOP;
                plotColor = under == null ? top : Color.textOn(top, under);
            }
        }

        private static final Color.ColorComparator BY_CODES = new Color.ColorComparator();

        private static boolean sameColor(Color a, Color b) {
            return BY_CODES.compare(a, b) == 0;
        }
    }

}

package mizzen.components.plot.blocks;

import mizzen.components.plot.Plotter;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.Colors;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;

public class BlocksUtils {

    static char BLOCK_PLOT_CHAR_TOP    = '▀';

    /** a character a blocks grid draws: halves or quadrants, not a space */
    public static boolean isBlockChar(char theChar) {
        return theChar != ' ' && new String(QUADRANTS).indexOf(theChar) >= 0;
    }

    /** the character a dot is in: 2 x 2 dots a character */
    public static Position gridPosToComponentPosition(Position gridPosition) {
        return new Position.Simple(gridPosition.getRow() / 2, gridPosition.getCol() / 2);
    }

    public static Dimension componentDimensionToGridDimension(Dimension componentDimension) {
        return new Dimension.Simple(componentDimension.getHeight() * 2, componentDimension.getWidth() * 2);
    }

    /** the dots of a component's characters: 2 x 2 each */
    public static Rectangle componentRectangleToGridRectangle(final Rectangle componentRectangle) {
        return new Rectangle.Delegate(componentRectangle) {
            @Override
            public int getCol() {
                return super.getCol() * 2;
            }

            @Override
            public int getRow() {
                return super.getRow() * 2;
            }

            @Override
            public int getWidth() {
                return super.getWidth() * 2;
            }

            @Override
            public int getHeight() {
                return super.getHeight() * 2;
            }
        };
    }

    /**
     * Plots one dot of a character: 2 x 2 dots a character ('▘' '▞' '▙' ...). A dot plotted again takes the new
     * colour, as on any grid; BlocksPlot says how the character shows its dots.
     */
    public static BlocksPlot setBlockPixel(BlocksPlot plot, Position gridPosition, Color plotColor) {
        plot.set((gridPosition.getRow() % 2) * 2 + gridPosition.getCol() % 2, plotColor);
        plot.show();
        return plot;
    }

    // a character for each set of quadrants: bit 0 top left, 1 top right, 2 bottom left, 3 bottom right
    private static final char[] QUADRANTS = { ' ', '▘', '▝', '▀', '▖', '▌', '▞', '▛', '▗', '▚', '▐', '▜', '▄', '▙', '▟', '█' };

    /**
     * A character of a blocks grid: the colours of its four dots (null: not plotted), top left, top right, bottom
     * left, bottom right. A character shows at most two colours - its text and its background - so the dots are
     * brought to two, and the character drawn is the shape of the first:
     * <pre>
     *     one colour, some dots       those dots in it ('▀' '▄' '▙' ...), the cell's own background elsewhere
     *     one colour, every dot       '▀' on that colour as background (a background fills the whole cell in every
     *                                 terminal, where some fonts draw '█' short of the line spacing: seams)
     *     two colours                 the top left's shape in its colour, on the other as background
     *     three or four colours       24-bit colours (an image's pixels): split into the two groups that fit them
     *                                 best, each shown as its average. Others (a plot's named colours): the two with
     *                                 the most dots stay (a tie: the one drawn last), the rest join the last drawn
     * </pre>
     * So inside a shape a character is full, and only at its edges does it take the shape's outline.
     */
    public static class BlocksPlot extends Plotter.Plot {
        private static final Color.ColorComparator BY_CODES = new Color.ColorComparator();
        private static long clock = 0;

        private final Color[] dots = new Color[4];
        private final long[] drawn = new long[4];

        public BlocksPlot(int row, int col, Color plotColor) {
            super(row, col, ' ', plotColor);
        }

        /** the colour of dot i (0 top left, 1 top right, 2 bottom left, 3 bottom right); null: not plotted */
        public Color getDot(int i) {
            return dots[i];
        }

        void set(int i, Color color) {
            dots[i] = color;
            drawn[i] = ++clock;
        }

        private void show() {
            Color[] two = dots.clone();
            if (colours(two) > 2) {
                if (!averaged(two)) {
                    keepTheMost(two);
                }
            }
            Color first = two[0] != null ? two[0] : two[1] != null ? two[1] : two[2] != null ? two[2] : two[3];
            Color other = null;
            int shape = 0;
            for (int i = 0; i < 4; i++) {
                if (same(two[i], first)) {
                    shape |= 1 << i;
                } else if (two[i] != null) {
                    other = two[i];
                }
            }
            Color under = Color.asBackground(shape == 15 ? first : other);
            if (under == null) {                        // nothing under it, or no background form: the cell's own
                plotChar = QUADRANTS[shape];
                plotColor = first;
            } else {
                plotChar = shape == 15 ? BLOCK_PLOT_CHAR_TOP : QUADRANTS[shape];
                plotColor = Color.textOn(first, under);
            }
        }

        private static boolean same(Color a, Color b) {
            return a == b || (a != null && b != null && BY_CODES.compare(a, b) == 0);
        }

        // how many colours, not plotted counted as one
        private static int colours(Color[] d) {
            int n = 0;
            for (int i = 0; i < 4; i++) {
                boolean seen = false;
                for (int j = 0; j < i; j++) {
                    seen |= same(d[i], d[j]);
                }
                n += seen ? 0 : 1;
            }
            return n;
        }

        // four 24-bit colours: the split into two groups nearest their averages, each dot given its group's average
        private static boolean averaged(Color[] d) {
            int[][] rgb = new int[4][];
            for (int i = 0; i < 4; i++) {
                if (!(d[i] instanceof Colors.RGBColorForeground)) {
                    return false;
                }
                Colors.RGBColorForeground c = (Colors.RGBColorForeground) d[i];
                rgb[i] = new int[] { c.get_r(), c.get_g(), c.get_b() };
            }
            int best = 0;
            long bestCost = Long.MAX_VALUE;
            for (int split = 1; split < 8; split++) {   // bit i: dot i (of 0..2) with the first group; dot 3 never
                long cost = cost(rgb, split) + cost(rgb, ~split & 15);
                if (cost < bestCost) {
                    bestCost = cost;
                    best = split;
                }
            }
            Color a = average(rgb, best);
            Color b = average(rgb, ~best & 15);
            for (int i = 0; i < 4; i++) {
                d[i] = (best & (1 << i)) != 0 ? a : b;
            }
            return true;
        }

        private static long cost(int[][] rgb, int group) {
            int[] mean = mean(rgb, group);
            long cost = 0;
            for (int i = 0; i < 4; i++) {
                if ((group & (1 << i)) != 0) {
                    for (int k = 0; k < 3; k++) {
                        long d = rgb[i][k] - mean[k];
                        cost += d * d;
                    }
                }
            }
            return cost;
        }

        private static int[] mean(int[][] rgb, int group) {
            int[] sum = new int[3];
            int n = 0;
            for (int i = 0; i < 4; i++) {
                if ((group & (1 << i)) != 0) {
                    for (int k = 0; k < 3; k++) {
                        sum[k] += rgb[i][k];
                    }
                    n++;
                }
            }
            return n == 0 ? sum : new int[] { sum[0] / n, sum[1] / n, sum[2] / n };
        }

        private static Color average(int[][] rgb, int group) {
            int[] m = mean(rgb, group);
            return Colors.fromRGBFG(m[0], m[1], m[2]);
        }

        // named colours: the two with the most dots stay (a tie: the one drawn last); the rest take the last drawn
        private void keepTheMost(Color[] d) {
            int[] count = new int[4];
            long[] last = new long[4];
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 4; j++) {
                    if (same(d[i], d[j])) {
                        count[i]++;
                        last[i] = Math.max(last[i], drawn[j]);
                    }
                }
            }
            int a = -1;
            int b = -1;
            for (int i = 0; i < 4; i++) {
                if (a < 0 || better(count, last, i, a)) {
                    a = i;
                }
            }
            for (int i = 0; i < 4; i++) {
                if (!same(d[i], d[a]) && (b < 0 || better(count, last, i, b))) {
                    b = i;
                }
            }
            Color keepA = d[a];
            Color keepB = d[b];
            Color latest = keepA == null ? keepB : keepB == null ? keepA : last[a] >= last[b] ? keepA : keepB;
            for (int i = 0; i < 4; i++) {
                if (!same(d[i], keepA) && !same(d[i], keepB)) {
                    d[i] = latest;
                }
            }
        }

        private static boolean better(int[] count, long[] last, int i, int than) {
            return count[i] > count[than] || (count[i] == count[than] && last[i] > last[than]);
        }
    }

}

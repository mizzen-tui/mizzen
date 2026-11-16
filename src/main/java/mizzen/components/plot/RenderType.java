package mizzen.components.plot;

/**
 * How dots become characters on a grid, for plots and images alike.
 * <p/>
 * BRAILLE puts 2 x 4 dots in a character (the finest, one colour a character); BLOCK uses half blocks, 1 x 2 a
 * character (two colours a character, so images look best); ASCII uses one character a point (works on any
 * terminal).
 * <pre>
 *     new PlotArea(size, RenderType.BLOCK)
 *     imageRequest.setImageRenderType(RenderType.BRAILLE)
 * </pre>
 * An image in ASCII is shaded with characters by brightness; a plot in ASCII puts one '*' a point.
 */
public enum RenderType {
    ASCII,
    BRAILLE,
    BLOCK
}

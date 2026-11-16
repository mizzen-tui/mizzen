package mizzen.components.plot.blocks;

import java.util.function.Function;
import mizzen.components.theme.Theme;
import mizzen.controlcodes.color.ColorProvider;
import java.util.Collection;
import java.util.Collections;

import mizzen.components.BoundedComponent;
import mizzen.components.Component;
import mizzen.components.ParentContainer;
import mizzen.components.plot.Plotter;
import mizzen.components.plot.PointPlotter;
import mizzen.components.plot.blocks.BlocksUtils.BlocksPlot;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.Colors.FgColor;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;
import mizzen.textsegments.CleanString;
import mizzen.textsegments.IScreenLineSegmentsBuffer;
import mizzen.textsegments.ScreenLineSegment;
import mizzen.util.RecursionGuard;

public class BlocksGrid extends BoundedComponent<BlocksGrid>  implements ParentContainer {

    Plotter plotter;
    Rectangle gridRectangle;
    /**
     * A grid of quarter blocks: each character 2 x 2 dots ('▘' '▞' '▙' ...), each dot half a character wide and half
     * tall - so twice as tall as wide. A character shows two colours at most (BlocksUtils.BlocksPlot says which).
     */
    public BlocksGrid(Color color, Dimension d) {
        super(color, d);
        this.plotter = new Plotter(color, new Dimension.Simple(d.getHeight(), d.getWidth()));
        this.plotter.setName("grid-plotter");
        this.plotter.setParentContainer(this);
        this.plotter.setFillOnClear( this.getFillOnClearPolicy().isFillOnClear() );
        gridRectangle = BlocksUtils.componentRectangleToGridRectangle(plotter);
    }

    public BlocksGrid(Color color, int height, int width) {
        this(color, new Dimension.Simple(height, width));
    }

    /** its colour from its theme - and its plotter's, which draws the points: on a picture, the theme's image backing */
    @Override
    public BlocksGrid setThemeColor(Function<Theme, Color> colorFromTheme) {
        super.setThemeColor(colorFromTheme);
        if (this.plotter != null) {
            this.plotter.setThemeColor(colorFromTheme);
        }
        return this;
    }

    public Plotter getPlotter() {
        return plotter;
    }


    public void resize(Dimension d) {
        if (d != null && d.isSameDimension(this)) {
            return;
        }
        super.resize(d);
        this.plotter.resize(sizeAfterSuperResize());                // not d: the parent's rules may have resized this again
        gridRectangle = BlocksUtils.componentRectangleToGridRectangle(plotter);
    }


    public BlocksGrid setEmptyChar(char emptyChar) {
        super.setEmptyChar(emptyChar);
        this.plotter.setEmptyChar(emptyChar);
        return this;
    }

    public BlocksGrid setFillOnClear(boolean fillOnClear) {
        super.setFillOnClear(fillOnClear);
        if (this.plotter != null) {
           this.plotter.setFillOnClear(fillOnClear);
        }
        return  this;
    }

    public Rectangle getGridRectangle() {
        return this.gridRectangle;
    }

    
    public void markAsDirty() {
        super.markAsDirty();
        if (this.plotter != null) {
           this.plotter.markAsDirty();
        }
    }


    Position gridPosToComponentPosition(Position gridPosition) {
        return new Position.Simple(gridPosition.getRow() / 4, gridPosition.getCol() / 2);
    }

    public void plotPosition(Position gridPosition, Color plotColor, CleanString text) {
        if (!this.gridRectangle.containsPosition(gridPosition)) {
            return;
        }
        Position plotterCharacterPosition = BlocksUtils.gridPosToComponentPosition(gridPosition);
        this.plotter.addText(plotterCharacterPosition.getRow(), plotterCharacterPosition.getCol(), text, plotColor);
    }

    public void plotPosition(Position gridPosition, CleanString text) {
        plotPosition(gridPosition, this.plotter.getColor(), text);
    }

//    public void plotPositionX(Position gridPosition, Color plotColor, char theCHAR) {
//        if (!this.gridRectangle.containsPosition(gridPosition)) {
//            return;
//        }
//        Position plotterCharacterPosition = BlocksUtils.gridPosToComponentPosition(gridPosition);
//
//        Plot plotAtPos = plotter.getPlotAt(plotterCharacterPosition.getRow(), plotterCharacterPosition.getCol());
//        if (plotAtPos != null) {
//            plotAtPos.setPlotChar(theCHAR);
//            plotAtPos.setPlotColor(plotColor);
//        } else {
//            this.plotter.addPlot(plotterCharacterPosition.getRow(), 
//                                 plotterCharacterPosition.getCol(), 
//                                 theCHAR,
//                                 plotColor);
//        }
//    }
    /**
     * 
     *      
     * 
     * 
     * 
     * 
     */
    public void plotPosition(Position gridPosition, Color plotColor) {
        if (!this.gridRectangle.containsPosition(gridPosition)) {
            return;
        }
        Position plotterCharacterPosition = BlocksUtils.gridPosToComponentPosition(gridPosition);

        boolean adding = false;
        BlocksPlot plotAtPos = (BlocksPlot)plotter.getPlotAt(plotterCharacterPosition.getRow(), plotterCharacterPosition.getCol());
        if (plotAtPos == null) {
            adding = true;
            plotAtPos = new BlocksPlot(plotterCharacterPosition.getRow(), plotterCharacterPosition.getCol(), plotColor);
        }

        BlocksPlot newPlotAtPos = BlocksUtils.setBlockPixel(plotAtPos, gridPosition, plotColor);
        if (adding) {
            this.plotter.addPlot(newPlotAtPos);
        }
    }

    public void plotPosition(Position gridPosition) {
        plotPosition(gridPosition, this.plotter.getColor());
    }

    public void plotPosition(int row, int col) {
        plotPosition(new Position.Simple(row, col));
    }

    public void plotPosition(float row, float col) {
        plotPosition(new Position.Simple(row, col));
    }

    public void plotPosition(float row, float col, Color plotColor) {
        plotPosition(new Position.Simple(row, col), plotColor);
    }

//    public void plotPosition(int row, int col, Color plotColor, char theCHAR) {
//        plotPosition(new Position.Simple(row, col), plotColor, theCHAR);
//    }

//    public void unplotPosition(Position gridPosition) {
//        Position pos = BlocksUtils.gridPosToComponentPosition(gridPosition);
//        Plot plotAtPos = plotter.getPlotAt(pos.getRow(), pos.getCol());
//        char theCHAR = plotAtPos == null ? 0 : plotAtPos.getPlotChar();
//        theCHAR = BlocksUtils.unsetBlockPixel(theCHAR, gridPosition);
//        if (plotAtPos != null) {
//            plotAtPos.setPlotChar(theCHAR);
//        } else {
//            this.plotter.addPlot(pos.getRow(), pos.getCol(), theCHAR);
//        }
//    }

    public void unplotPosition(int row, int col) {
        // unplotPosition(new Position.Simple(row, col));
    }

    /**
     * Its theme's drawing colour i, asked for each time it is used - so a shape given it (setColorProvider, Cube3D...)
     * draws in this grid's theme, whichever theme that is when it draws; the shape never looks a theme up itself.
     * <pre>
     *     new Cube3D(50, at, grid.drawingColor(YELLOW), grid.drawingColor(BLUE));
     * </pre>
     */
    public ColorProvider drawingColor(int i) {
        return () -> getTheme().drawingColor(i);
    }

    /** any colour of its theme, asked for each time it is used: e.g. grid.themeColor(Theme::dimColor) - see drawingColor */
    public ColorProvider themeColor(Function<Theme, Color> themeColor) {
        return () -> themeColor.apply(getTheme());
    }

    public PointPlotter asPointPlotter() {
        PointPlotter plot = new PointPlotter() {
            @Override
            public void plot(float x, float y) {
                plotPosition(y, x);
            }

            @Override
            public Color setNextPlotColor(Color color) {
                Color prevColor = BlocksGrid.this.plotter.getOwnColor();   // its own, not resolved: put back, it still follows a theme
                BlocksGrid.this.setPlotColor(color);
                return prevColor;
            }

            @Override
            public void clearPlots() {
                BlocksGrid.this.clearPlots();
            }

        };
        return plot;
    }

    public Color getPlotColor() {
        return this.plotter.getColor();
    }

    public void setPlotColor(Color color) {
        this.plotter.setColor(color);
    }

    public void clearPlots() {
        this.plotter.clearPlots();
    }

    @Override
    public Collection<? extends Component<?>> getChildren() {
        return Collections.singleton(this.plotter);
    }

    @Override
    public Position getPositionRelativeToParent(Component<?> child) {
        return Position.ZERO;
    }

    private final RecursionGuard childResizedGuard = new RecursionGuard();

    @Override
    public void childResized(Component<?> child) {
        childResizedGuard.execute(()->{
            this.markAsDirty();
            
          
          if (this.getParentContainer() != null) {
              this.getParentContainer().childResized(this);
          }
        });
    }

    @Override
    protected void draw(Color color, IScreenLineSegmentsBuffer mySegments) {
        // this next call is basically just a fast ptr assignment - so very quick and no added memory requirements
        if (this.contains(this.plotter)) {
            segments.clearAndMerge(this.plotter.getSegmentsBuffer().getSegments());
            
        } else {
            Rectangle clippedArea = this;
            ScreenLineSegment.UTIL.addSegmentsWithOffsetBounded(Position.ZERO, 
                                                                clippedArea, 
                                                                segments.getSegments(),
                                                                this.plotter.getSegmentsBuffer().getSegments());
        }
    }

    public void setTitle(FgColor bpur, String string) {
        // TODO Auto-generated method stub
        
    }

}

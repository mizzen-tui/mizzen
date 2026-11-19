package mizzen.geom.position;

import mizzen.geom.Rectangle;

public class PositionVerticalRelative implements Position {

    Rectangle anchorComponent;
    int verticalSpacer;
    
    public PositionVerticalRelative(Rectangle anchorComponent, int verticalSpacer) {
        this.anchorComponent = anchorComponent;
        this.verticalSpacer = verticalSpacer;
    }

    public PositionVerticalRelative(Rectangle anchorComponent) {
        this(anchorComponent, 0);
    }
    
    Rectangle getAnchor() {
        if (anchorComponent == null) {
            return null;
        }
        return anchorComponent;
    }
    
    @Override
    public int getCol() {
        Rectangle anchor = getAnchor();
        if (anchor != null) {
            return anchor.getPostion_TopLeft().getCol();
        }
        return Position.ZERO.getCol();
    }

    /**
     * The row under the anchor, after the gap. An anchor 0 rows high takes no rows, so this is its own row: its
     * bottom row is clamped to its top (Rectangle.getBottomMostRow), and one under that would leave a row empty.
     * <pre>
     *     anchor at row 9, 3 rows high:  row 12
     *     anchor at row 9, 0 rows high:  row 9    (a fill squeezed to nothing, say)
     * </pre>
     */
    @Override
    public int getRow() {
        Rectangle anchor = getAnchor();
        if (anchor != null) {
            if (anchor.getHeight() == 0) {
                return anchor.getRow() + this.verticalSpacer;
            }
            return anchor.getPostion_BottomLeft().getRow() + 1 + this.verticalSpacer;
        }
        return Position.ZERO.getRow();
    }
    
}
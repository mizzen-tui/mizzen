package mizzen.geom.position;

import mizzen.geom.Rectangle;

public class PositionHorizontalRelative implements Position {

    Rectangle anchorComponent;
    int horizontalSpacer;
    
    public PositionHorizontalRelative(Rectangle anchorComponent, int horizontalSpacer) {
        this.anchorComponent = anchorComponent;
        this.horizontalSpacer = horizontalSpacer;
    }
    
    public PositionHorizontalRelative(Rectangle anchorComponent) {
        this(anchorComponent, 1);
    }
    
    public int getHorizontalSpacer() {
        return horizontalSpacer;
    }

    public void setHorizontalSpacer(int horizontalSpacer) {
        this.horizontalSpacer = horizontalSpacer;
    }

    Rectangle getAnchor() {
        if (anchorComponent == null) {
            return null;
        }
        return anchorComponent;
    }
    
    /**
     * The column right of the anchor, after the gap. An anchor 0 columns wide takes no columns, so this is its own
     * column plus the gap: its right column is clamped to its left (Rectangle.getRightMostCol).
     * <pre>
     *     anchor at column 10, 5 wide, gap 1:  column 16
     *     anchor at column 10, 0 wide, gap 1:  column 11
     * </pre>
     */
    @Override
    public int getCol() {
        Rectangle anchor = getAnchor();
        if (anchor != null) {
            if (anchor.getWidth() == 0) {
                return anchor.getCol() + this.horizontalSpacer;
            }
            return anchor.getPostion_TopRight().getCol() + 1 + this.horizontalSpacer;
        }
        return Position.ZERO.getCol();
    }

    @Override
    public int getRow() {
        Rectangle anchor = getAnchor();
        if (anchor != null) {
            return anchor.getPostion_TopRight().getRow();
        }
        return Position.ZERO.getRow();
    }
    
}
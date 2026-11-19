package mizzen.components;

import mizzen.controlcodes.color.Color;
import mizzen.geom.position.Position;

public interface HasTitleAndBorder<T extends Component<?>> extends Hiliter {

    public boolean hasBorder();

    public T setBorder(boolean hasBorder);

    public T setBorderColor(Color borderColors);

    public T setTitle(Color titleColors, String title);

    public T setTitle(String title);

    public String getTitle();

    /**
     * Puts component on the right line of the border, level with beside - one of this box's children - and only
     * while beside is shown: a scroll bar beside the view it scrolls, say. The border draws it, so it becomes the
     * border's child; null takes it off (only beside's: the one that put it there). False if this box has no border
     * or can't carry one: the caller then keeps it inside. One at a time: a new one replaces the one before.
     * <p/>
     * Most callers use UTIL.putOnRightLineBeside, which also checks that beside reaches the right line.
     */
    default boolean setRightLineComponent(Component<?> component, Component<?> beside) {
        return false;
    }

    public static class UTIL {

        /**
         * component on the right line of the box beside is in, if that box has a border and beside reaches it (its
         * right edge is the line's column); false: no such line, so the caller keeps component inside.
         * <pre>
         *     if ( ! HasTitleAndBorder.UTIL.putOnRightLineBeside(this, bar)) {
         *         // the bar in this view's own last column
         *     }
         * </pre>
         */
        public static boolean putOnRightLineBeside(Component<?> beside, Component<?> component) {
            ParentContainer parent = beside.getParentContainer();
            if ( ! (parent instanceof HasTitleAndBorder) || ! (parent instanceof Component)
                    || ! ((HasTitleAndBorder<?>) parent).hasBorder()) {
                return false;
            }
            Position at = parent.getPositionRelativeToParent(beside);                  // counts the border's left line
            boolean reaches = at != null && at.getCol() + beside.getWidth() == ((Component<?>) parent).getWidth() - 1;
            return reaches && ((HasTitleAndBorder<?>) parent).setRightLineComponent(component, beside);
        }

        /** takes beside's component off the right line of the box beside is in, if it put one there */
        public static void takeOffRightLine(Component<?> beside) {
            ParentContainer parent = beside.getParentContainer();
            if (parent instanceof HasTitleAndBorder) {
                ((HasTitleAndBorder<?>) parent).setRightLineComponent(null, beside);
            }
        }
    }
}

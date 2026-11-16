package mizzen.components.plot.graph.force;

/**
 * A node in a force simulation: where it is, how fast it is moving, and the box it takes up. Plain numbers in any
 * units the caller likes (a graph view uses its plot's data units), y in whichever direction the caller draws.
 * <pre>
 *     SimNode hub = new SimNode(0, 0).size(8, 1);       // a label 8 wide, 1 high: CollideForce keeps others off it
 *     hub.pin(0, 0);                                    // stays there whatever the forces say (a drag pins too)
 * </pre>
 * A node made without a position (new SimNode()) is placed by the simulation when it starts: on a spiral around the
 * middle, so no two start on top of each other.
 * <p/>
 * Its data is the caller's own: what the node stands for (a device, a group), for forces that pull by it
 * (RadialForce, AngleForce take a function of the node).
 */
public class SimNode {

    double x = Double.NaN;
    double y = Double.NaN;
    double vx;
    double vy;
    double fx = Double.NaN;                         // pinned: x and y held here (NaN: free)
    double fy = Double.NaN;
    boolean sticky;                                 // placed by the user: held where it was put
    double width;                                   // its box, centred on x, y (CollideForce): 0 is a point
    double height;
    private Object data;

    /** a node the simulation places when it starts */
    public SimNode() {
    }

    public SimNode(double x, double y) {
        this.x = x;
        this.y = y;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getVx() {
        return vx;
    }

    public double getVy() {
        return vy;
    }

    /** puts it there and stops it (forces carry on from there) */
    public SimNode moveTo(double x, double y) {
        this.x = x;
        this.y = y;
        this.vx = 0;
        this.vy = 0;
        return this;
    }

    /** holds it at x, y until unpinned, whatever the forces say: a dragged node, or one the user placed */
    public SimNode pin(double x, double y) {
        this.fx = x;
        this.fy = y;
        return this;
    }

    /** free again: the forces move it (a sticky node is no longer sticky) */
    public SimNode unpin() {
        this.fx = Double.NaN;
        this.fy = Double.NaN;
        this.sticky = false;
        return this;
    }

    public boolean isPinned() {
        return !Double.isNaN(fx);
    }

    /**
     * Placed by the user: held where it is now, and marked as theirs - the simulation never moves it back, however
     * hot it gets (new data, a shake, another node dragged into it). E.g. on letting go of a drag:
     * <pre>
     *     drag end:  node.stick();                     // stays where it was dropped
     *     later:     node.release();                   // the forces take it again
     * </pre>
     * A pin alone (pin) is the same hold without the mark: a dragged node while the drag lasts, a centre the view
     * keeps in the middle.
     */
    public SimNode stick() {
        pin(x, y);
        this.sticky = true;
        return this;
    }

    /** no longer sticky: the forces move it again */
    public SimNode release() {
        return unpin();
    }

    public boolean isSticky() {
        return sticky;
    }

    /** the box it takes up, centred on it, for CollideForce: e.g. its label's width and height */
    public SimNode size(double width, double height) {
        this.width = width;
        this.height = height;
        return this;
    }

    public double getWidth() {
        return width;
    }

    public double getHeight() {
        return height;
    }

    boolean isPlaced() {
        return !Double.isNaN(x) && !Double.isNaN(y);
    }

    /** what it stands for, the caller's own: a device, a group */
    @SuppressWarnings("unchecked")
    public <T> T getData() {
        return (T) data;
    }

    public SimNode setData(Object data) {
        this.data = data;
        return this;
    }

    @Override
    public String toString() {
        return String.format("(%.2f, %.2f)%s", x, y, sticky ? " sticky" : isPinned() ? " pinned" : "");
    }
}

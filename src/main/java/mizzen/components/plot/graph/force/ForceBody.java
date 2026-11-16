package mizzen.components.plot.graph.force;

import mizzen.geom.Dimension2D;
import mizzen.geom.Rectangle2D;
import mizzen.geom.position.Vec2;

/**
 * Something a force layout moves - as DragMove moves a thing: where it is and how to put it somewhere, plus how fast
 * and which way it is moving, where it is held (if it is), and the box it takes up. Positions and velocities are
 * Vec2s, in any units as long as they match the forces' (a graph view uses its plot's own numbers).
 * <pre>
 *     new ForceBody.Simple&lt;Device&gt;(device, Vec2.xy(0, 0))   // its own numbers, and what it stands for
 * </pre>
 * Held (setPinnedAt): the simulation keeps it there whatever the forces say - a node being dragged, one the user put
 * somewhere, a centre a view keeps in the middle. null lets it go.
 */
public interface ForceBody {

    /** where it is now */
    Vec2<?> where();

    /** puts it there */
    void putAt(Vec2<?> at);

    /** how fast and which way it is moving: the forces change it, each tick moves it by it */
    Vec2<?> getVelocity();

    void setVelocity(Vec2<?> velocity);

    /** where it is held whatever the forces say; null: free */
    Vec2<?> getPinnedAt();

    void setPinnedAt(Vec2<?> at);

    /** its box, centred on it - what CollideForce keeps apart, e.g. a label's size; Dimension2D.ZERO: a point */
    Dimension2D getSize();

    default boolean isPinned() {
        return getPinnedAt() != null;
    }

    /** its box where it is now: for what works on boxes (a QuadTree) */
    default Rectangle2D asRectangle2D() {
        Vec2<?> at = where();
        Dimension2D size = getSize();
        return new Rectangle2D.Float2D(at.getX() - size.getWidth() / 2, at.getY() - size.getHeight() / 2,
                                       at.getX() + size.getWidth() / 2, at.getY() + size.getHeight() / 2);
    }

    /**
     * A body that keeps its own numbers: where it is, its velocity, where it is held, its size - and what it stands
     * for (getData), e.g. the device a graph node shows.
     */
    class Simple<D> implements ForceBody {

        private Vec2<?> at;
        private Vec2<?> velocity = Vec2.xy(0, 0);
        private Vec2<?> pinnedAt;
        private Dimension2D size = Dimension2D.ZERO;
        private final D data;

        public Simple(D data, Vec2<?> at) {
            this.data = data;
            this.at = at;
        }

        public D getData() {
            return data;
        }

        /** its box, centred on it (CollideForce): e.g. its label's width and height */
        public Simple<D> size(Dimension2D size) {
            this.size = size;
            return this;
        }

        @Override
        public Vec2<?> where() {
            return at;
        }

        @Override
        public void putAt(Vec2<?> at) {
            this.at = at;
        }

        @Override
        public Vec2<?> getVelocity() {
            return velocity;
        }

        @Override
        public void setVelocity(Vec2<?> velocity) {
            this.velocity = velocity;
        }

        @Override
        public Vec2<?> getPinnedAt() {
            return pinnedAt;
        }

        @Override
        public void setPinnedAt(Vec2<?> at) {
            this.pinnedAt = at;
        }

        @Override
        public Dimension2D getSize() {
            return size;
        }

        @Override
        public String toString() {
            return String.format("(%.2f, %.2f)%s %s", at.getX(), at.getY(), pinnedAt != null ? " pinned" : "", data);
        }
    }
}

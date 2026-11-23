package mizzen.components.composite;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import mizzen.components.AbstractComponent;
import mizzen.components.AbstractComponentWrappper;
import mizzen.components.ChildComponentManager;
import mizzen.components.Component;
import mizzen.components.GetComponentAtOffset;
import mizzen.components.HasName;
import mizzen.components.HasTitleAndBorder;
import mizzen.components.MultiCharComponent;
import mizzen.components.SimpleBorder;
import mizzen.components.TextComponent;
import mizzen.components.theme.Theme;
import mizzen.controlcodes.color.Color;
import mizzen.controlcodes.color.Colors;
import mizzen.geom.CanResize;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.geom.position.Position;
import mizzen.geom.position.PositionHorizontalRelative;
import mizzen.geom.position.PositionVerticalRelative;
import mizzen.textsegments.IScreenLineSegmentsBuffer;
import mizzen.textsegments.ScreenLineSegment;
import mizzen.textsegments.SegmentsViewUtils;
import mizzen.util.ElapsedTime;
import mizzen.util.Logging;
import mizzen.util.RecursionGuard;

/**
 * A component with child components
 * 
 * This is easily the most complex of components.
 * 
 */
public class Composite extends AbstractComponent<Composite>
                       implements ChildComponentManager<Composite>, 
                                  HasTitleAndBorder<Composite>, 
                                  CanResize, 
                                  GetComponentAtOffset {

    {
        defaultThemeColor(Theme::backgroundColor);                // given no colour: the theme's - a panel: what it leaves empty is the background
    }

    private SimpleBorder border;
    private boolean collapseBorders = false;                   // shared borders: see collapseBorders(..)
    private List<SharedBorders.Move> sharedBorderMoves = Collections.emptyList();   // the edges moved, at the last draw
    private java.util.function.Supplier<List<Rectangle>> sharedLines = Collections::emptyList;   // its owner's lines: sharedLinesAt
    private java.util.function.Supplier<List<Rectangle>> sharedLineGrips = Collections::emptyList;   // ... and their grips
    private final java.util.Set<Position> carriedOntoSharedLines = new java.util.HashSet<Position>();   // at the last draw
    private final java.util.Set<Component<?>> keptWhole = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Component<?>, Boolean>());
    protected boolean boundsFixed = false;
    private Rectangle bounds = Rectangle.ZERO;
    private List<ComponentWithOffset> children = new ArrayList<ComponentWithOffset>();
    private List<ComponentWithOffset> childrenInZOrder = new ArrayList<ComponentWithOffset>();
    private CanResize onResizeService = CanResize.NOOP;
    private Map<ComponentWithOffset, CanResize> childToResizeRule;

    protected static class ComponentWithOffset implements Rectangle {
        private Position offset;
        private Component<?> component;
        private Rectangle bounds;
        private Rectangle rectangleForLayout; // used only by layout managers ( Horizontal/VerticalPanels )
        private boolean hasShadow;
        private boolean visible = true;
        private boolean keptOnTop;                      // above the others whatever is raised: keepOnTop
        ComponentWithOffset simpleComponentWithOffset;

        public ComponentWithOffset(Position offset, Component<?> component) {
            super();
            this.offset = offset;
            this.setComponent(component);
        }

        protected void calcBounds() {
            if (this.offset == null || this.component == null) {
                return;
            }

            ComponentWithOffset.this.bounds = new Rectangle.Delegate(component) {
                @Override
                public int getCol() {
                    return super.getCol() + offset.getCol();
                }

                @Override
                public int getRow() {
                    return super.getRow() + offset.getRow();
                }
            };
        }

        void clearPrecomputedOffset() {
            if (simpleComponentWithOffset != null) {
                simpleComponentWithOffset = null;
            }
        }

        ComponentWithOffset getComponentWithPrecomputedOffset() {
            if (simpleComponentWithOffset != null) {
                return simpleComponentWithOffset;
            }
            if (this.offset == null || this.offset instanceof Position.Simple) {
                return this;
            }
            ComponentWithOffset simpleMe = new ComponentWithOffset(new Position.Simple(offset), component);
            simpleMe.hasShadow = hasShadow;
            simpleMe.visible = visible;
            simpleComponentWithOffset=  simpleMe;
            return simpleComponentWithOffset;
        }

        // this function is used by Composites that want to 
        // layout components relative to other components
        // most components will return themselves as the "rectangleForLayout"
        // but others, like the DropDownListBox will return their size
        // when their dropdownlist is not visible.
        public Rectangle getRectangleForLayout() {
            if (rectangleForLayout != null) {
                return rectangleForLayout;
            }
            // normally just return yourself
            Rectangle preferredRectangle = component.getPreferredRectangleForLayout();
            if (preferredRectangle == component) {
                rectangleForLayout = this;
                return rectangleForLayout;
            }

            rectangleForLayout = new Rectangle.AbstractDelegate() {

                public Rectangle getRectangle() {
                    return component.getPreferredRectangleForLayout();
                }
                @Override
                public int getCol() {
                    return super.getCol() + (offset != null ? offset.getCol() : 0);
                }

                @Override
                public int getRow() {
                    return super.getRow() + (offset!= null ? offset.getRow() : 0);
                }
            };

            return this;
        }
        

        public void setComponent(Component<?> component) {
            this.component = component;
            calcBounds();
        }

        protected Component<?> getComponent() {
            return this.component;
        }

        public void setOffset(Position offset) {
            this.offset = offset;
            calcBounds();
        }

        @Override
        public int getCol() {
            return bounds.getCol();
        }

        @Override
        public int getRow() {
            return bounds.getRow();
        }

        @Override
        public int getWidth() {
            return component.getWidth();
        }

        @Override
        public int getHeight() {
            return component.getHeight();
        }

        @Override
        public void moveTo(int row, int col) {
            this.offset = new Position.Simple(row, col);
            calcBounds();
        }

        public String toString() {
            return "ComponentWithOffset:[row=" + getRow() + ", col=" + getCol()  + ", height=" + getHeight() + ", width=" + getWidth() + "][component="+(HasName.UTIL.getName(component))+"]";
        }

    }

    public Composite(Color color) {
        super(color);
        this.setFillOnClear(false);
    }

    public Composite(Color color, Dimension bounds) {
        this(color);
        this.setBounds(bounds);
    }

    public Composite() {
        this(Colors.FGBGColors.NO_COLOR_SPECIFIED);
    }

    public Composite(Dimension bounds) {
        this(Colors.FGBGColors.NO_COLOR_SPECIFIED, bounds);
    }

    private boolean clearComputedChildPositions_REQUEST_FLAG = false;
    
    private void clearComputedChildPositions() {
        clearComputedChildPositions_REQUEST_FLAG = true;
    }

    private void clearComputedChildPositionsIfNeeded() {
        if (!clearComputedChildPositions_REQUEST_FLAG) {
            return;
        }
        clearComputedChildPositions_REQUEST_FLAG = false;
        this.children.stream().forEach(c-> c.clearPrecomputedOffset());
    }

    
    public Composite setBounds(Dimension d) {
        if (d == null) {
            this.boundsFixed = false;
            fullrecalcDim();
            return this;
        }
        Dimension.UTIL.failIfNegative(HasName.UTIL.getName(this), d.getHeight(), d.getWidth());   // names this panel: d may be worked out lazily (a delegate)
        Dimension previousDimension = new Rectangle.Simple(this);
        this.bounds = new Rectangle.Simple(d);
        this.boundsFixed = true;
        if (this.border != null) {
            rebuildBorder(this.bounds);
        }
        markAsDirty();
        if (this.getParentContainer() != null && !previousDimension.isSameDimension(this)) {
            this.getParentContainer().childResized(this);
        }
        return this;
    }

    public Composite setBounds(int height, int width) {
        return setBounds(new Dimension.Simple(height, width));
    }

    protected List<ComponentWithOffset> getChildrenComponentsWithOffset() {
        return children;
    }

    protected List<ComponentWithOffset> getVisibleChildrenComponentsWithOffset() {
        return children.stream().filter(c->c.visible).collect(Collectors.toList());
    }

    private final RecursionGuard resizeGuard = new RecursionGuard();   // a resize that comes back here while one runs is skipped
    private boolean resizeRulesToRun = false;                  // rules added since the last draw: they run before the next one

    public void resize(Dimension size) {
        resizeGuard.execute(() -> {
            // yes - size = null is valid; see setBounds(..)
            if (size != null && size.isSameDimension(this)) {
                // the same size: nothing to lay out and no one to tell - returning here is a saving, and it keeps
                // childResized from going round the tree again (some hierarchies would be called back). But the size
                // is now given from outside, so it is fixed from here on: left elastic, a panel sized to exactly its
                // natural size (a screen whose parts add up to it) would grow when a part grows, not share its rows
                this.boundsFixed = true;
                return;
            }
            boolean isFixed = this.boundsFixed;
            setBounds(size);
            handleResizeDependants(size);
            if (size != null) {
                // why am I doing this?
                 //this.boundsFixed = isFixed;
            }
            markAsDirty();
            clearComputedChildPositions();
        });
    }
    // run resize service and tell parent that we have resized to size
    private void handleResizeDependants(Dimension size) {
        applyResizeRulesGuard.execute(()->{
            this.onResizeService.resize(size);
            if (this.getParentContainer()!=null ) {
                this.getParentContainer().childResized(this);
            }
        });
    }
    
    private RecursionGuard applyResizeRulesGuard = new RecursionGuard();

    /**
     * Run the resize rules once, at the current sizes: this Composite's, then those of each Composite
     * inside it, all the way down - whether or not a size changed. A resize skips a panel whose size
     * did not change, rules and all. Rules added run before the next draw anyway; call this to have
     * the sizes now (e.g. to read them before anything is drawn). A resize runs the rules as it goes.
     */
    public void applyResizeRules() {
        resizeRulesToRun = false;
        applyResizeRulesGuard.execute(()->{
            this.onResizeService.resize(this.getPreferredRectangleForLayout());
            for (ComponentWithOffset child : children) {
                if (child.component instanceof Composite) {
                    ((Composite) child.component).applyResizeRules();
                }
            }
        });
    }
    
    public Rectangle getInnerRectangle() {
        return new Rectangle() {

            @Override
            public int getRow() {
                return Composite.this.getRow() + (hasBorder()?1:0) ;
            }

            @Override
            public int getCol() {
                return Composite.this.getCol() + (hasBorder()?1:0) ;
            }

            @Override
            public int getWidth() {
                return Composite.this.getWidth() + (hasBorder()?-2:0) ;
            }

            @Override
            public int getHeight() {
                return Composite.this.getHeight() + (hasBorder()?-2:0) ;
            }

            @Override
            public void moveTo(int row, int col) {
                // TODO Auto-generated method stub
            }
            
        };
    }
    
    public ExpandOnResize onResizeExpandDown(Component<?> component) {
        return onResizeExpandDown(component, 0);
    }
    
    public ExpandOnResize onResizeExpandDown(Component<?> component, int percent) {
        if (component == null) {
            throw new NullPointerException("Component onResizeExpandDown failure: Null component!");
        }
        ComponentWithOffset child = findChildOrFail(component,"onResizeExpandDown");

        if ( ! (child.component instanceof CanResize)) {
            throw new IllegalArgumentException("child component ("+HasName.UTIL.getName(child.component)+") does not implement "+CanResize.class.getSimpleName());
        }
        ExpandOnResize childResizeRule = percent>0 
                ? new  ExpandDownByPercent(getInnerRectangle(), Position.ZERO,  child, (CanResize)child.component, percent)
                : new  ExpandDown(getInnerRectangle(), Position.ZERO,  child, (CanResize)child.component)
                        .squeezeWith(new ChildSqueezer(child));    // used only if squeezeToFit() is asked for

        addChildResizeRule(child, childResizeRule.leaveRoomAfter(() -> roomAfter(child)));
        return childResizeRule;
    }

    /**
     * This panel's side of a fill rule's squeezeToFit (ExpandOnResize.squeezeToFit): it finds the sibling that grew,
     * squeezes it, and gives it its rows back as they free up. The rule runs with the panel's size only, so the sibling
     * that grew is the one taller than the rule saw last time.
     * <pre>
     *     last time: title 1, steps 5, fold 3, log 10, status 1     now: fold 18     -> the fold grew
     * </pre>
     * It remembers the size the squeezed sibling wanted, rather than letting it go to measure it again: a sibling that
     * reports its own new size (a fold opening or closing, a program resizing it) has the rules run inside its resize,
     * and can't be resized back and forth in the middle of it.
     * <pre>
     *     squeezed to 13, wanted 18      still 13, rows free up        → back up to 18: then released (resize(null))
     *                                    at another size than 13       → it changed by itself: no longer squeezed
     * </pre>
     * Only a panel, or a component that wraps one, is squeezed: released with resize(null), "your own size", which they
     * take. Any other sibling that grows is clipped, as without squeezeToFit.
     */
    private class ChildSqueezer implements ExpandOnResize.Squeezer {
        private final ComponentWithOffset fill;
        private final Map<Component<?>, Integer> heightsSeen = new IdentityHashMap<>();
        private Component<?> squeezed;      // squeezed now; null: none
        private int givenHeight;            // the height it was squeezed to
        private int wantedHeight;           // the height it had before: what it gets back as rows free up

        ChildSqueezer(ComponentWithOffset fill) {
            this.fill = fill;
        }

        @Override
        public boolean share(int over, int spare) {
            boolean resized = false;
            if (squeezed != null && ( ! isVisibleChild(squeezed) || squeezed.getHeight() != givenHeight)) {
                squeezed = null;           // gone, or changed by itself (opened, closed, sized by the program): let be
            }
            if (squeezed != null && over > 0) {
                squeeze(squeezed, givenHeight - over);
                resized = true;
            } else if (squeezed != null && spare > 0) {
                int back = Math.min(wantedHeight, givenHeight + spare);
                if (back >= wantedHeight) {
                    Component<?> c = squeezed;
                    squeezed = null;
                    ((CanResize) c).resize(null);                     // all it wanted: its own size again
                } else {
                    squeeze(squeezed, back);
                }
                resized = true;
            } else if (squeezed == null && over > 0) {
                Component<?> grown = grownSinceLastTime();
                if (grown != null) {
                    wantedHeight = grown.getHeight();
                    squeeze(grown, wantedHeight - over);
                    resized = true;
                }
            }
            heightsSeen.clear();
            for (ComponentWithOffset c : getVisibleChildrenComponentsWithOffset()) {
                heightsSeen.put(c.component, c.component.getHeight());
            }
            return resized;
        }

        // child to height rows (never under 0); a child resizing itself just now takes it when that ends
        private void squeeze(Component<?> child, int height) {
            squeezed = child;
            givenHeight = Math.max(0, height);
            ((CanResize) child).resize(new Dimension.Simple(givenHeight, child.getWidth()));
        }

        // the visible sibling, not the fill, that grew the most since last time and can be squeezed; null: none
        private Component<?> grownSinceLastTime() {
            Component<?> grown = null;
            int most = 0;
            for (ComponentWithOffset c : getVisibleChildrenComponentsWithOffset()) {
                Integer seen = heightsSeen.get(c.component);
                int grewBy = seen == null ? 0 : c.component.getHeight() - seen;
                if (c != fill && grewBy > most && squeezable(c.component)) {
                    grown = c.component;
                    most = grewBy;
                }
            }
            return grown;
        }

        private boolean isVisibleChild(Component<?> component) {
            return getVisibleChildrenComponentsWithOffset().stream().anyMatch(c -> c.component == component);
        }

        private boolean squeezable(Component<?> component) {
            return component instanceof Composite
                    || (component instanceof AbstractComponentWrappper
                            && ((AbstractComponentWrappper<?>) component).getWrappedComponent() instanceof Composite);
        }
    }

    /**
     * The room the siblings after a child need, for a rule that grows it: the columns to its right
     * (siblings on its rows) and the rows below it (siblings on its columns). A sibling placed
     * relative to the ones before it (a panel's, addRight, addBelow) moves as the child grows, so it
     * needs its own width (or height) and its gap; one at a fixed position stays put, so the child
     * stops at its edge.
     * A sibling that itself fills that way needs only its gap: it takes whatever is left.
     * <pre>
     *     HorizontalPanel: [ table ...fills... ][gap][ actions: 26 ]   -> the table leaves gap + 26
     * </pre>
     */
    private Dimension roomAfter(ComponentWithOffset child) {
        Rectangle inside = getInnerRectangle();
        int childRight = child.getCol() + child.getWidth(), childBottom = child.getRow() + child.getHeight();
        int right = 0, below = 0;
        for (ComponentWithOffset sibling : getVisibleChildrenComponentsWithOffset()) {
            if (sibling == child || sibling.keptOnTop) {         // one kept on top floats over the others: it takes no room
                continue;
            }
            boolean moves = !(sibling.offset instanceof Position.Simple);
            boolean sameRows = sibling.getRow() < childBottom && child.getRow() < sibling.getRow() + sibling.getHeight();
            boolean sameCols = sibling.getCol() < childRight && child.getCol() < sibling.getCol() + sibling.getWidth();
            int grows = childToResizeRule == null || childToResizeRule.get(sibling) == null ? 0 : directions(childToResizeRule.get(sibling));
            if (sameRows && sibling.getCol() >= childRight) {
                int needs = (grows & 2) != 0 ? 0 : sibling.getWidth();        // a sibling that fills takes what is left: its gap is enough
                right = Math.max(right, moves ? sibling.getCol() + needs - childRight : inside.getWidth() - sibling.getCol());
            }
            if (sameCols && sibling.getRow() >= childBottom) {
                int needs = (grows & 1) != 0 ? 0 : sibling.getHeight();
                below = Math.max(below, moves ? sibling.getRow() + needs - childBottom : inside.getHeight() - sibling.getRow());
            }
        }
        return new Dimension.Simple(below, right);
    }

    /**
     * The child was sized by hand - a splitter's divider dragged: its percent rules (a share of this
     * panel) take the new size as their share, so the next resize keeps it instead of putting the old
     * share back. Call it before resizing the child: the resize runs the rules. Rules other than
     * percent ones, and a child with none, are left as they are.
     */
    public void keepShareForSize(Component<?> component, Dimension size) {
        ComponentWithOffset child = findChild(component);
        CanResize rule = child == null || childToResizeRule == null ? null : childToResizeRule.get(child);
        while (rule != null) {
            CanResize one = rule instanceof CanResize.Chain ? ((CanResize.Chain) rule).getDelegate() : rule;
            if (one instanceof ExpandDownByPercent) {
                ((ExpandDownByPercent) one).setShareFromSize(size.getHeight());
            } else if (one instanceof ExpandRightByPercent) {
                ((ExpandRightByPercent) one).setShareFromSize(size.getWidth());
            }
            rule = rule instanceof CanResize.Chain ? ((CanResize.Chain) rule).getNext() : null;
        }
    }

    /**
     * The child's rule: one per child, as the parent sees it. A rule for the other direction joins
     * the one there (a CanResize.Chain: a width rule and a height rule); one for the same direction
     * replaces it.
     * <pre>
     *     onResizeExpandRight(top);          // top: ExpandRight
     *     onResizeExpandDown(top, 40);       // top: Chain(ExpandRight, ExpandDownByPercent)
     *     onResizeExpandDown(top, 25);       // top: Chain(ExpandRight, ExpandDownByPercent 25)
     *     onResizeExpandDownAndRight(top);   // top: ExpandDownAndRight
     * </pre>
     */
    private void addChildResizeRule(ComponentWithOffset child, ExpandOnResize childResizeRule) {
        if (this.childToResizeRule == null) {
            this.childToResizeRule = new HashMap<ComponentWithOffset, CanResize>();
        }
        CanResize kept = null;                                  // the part of the child's rule for the other direction
        CanResize existing = this.childToResizeRule.get(child);
        if (existing instanceof CanResize.Chain) {
            CanResize.Chain chain = (CanResize.Chain) existing;
            kept = otherDirection(chain.getDelegate(), childResizeRule) != null ? chain.getDelegate() : otherDirection(chain.getNext(), childResizeRule);
        } else {
            kept = otherDirection(existing, childResizeRule);
        }
        removeChildResizeRule(child);
        CanResize rule = kept == null ? childResizeRule : new CanResize.Chain(kept, childResizeRule);
        this.childToResizeRule.put(child, rule);
        appendOnResizeRule(rule);
    }

    /** rule, if it sizes only the other direction from newRule (a height rule beside a width rule), else null */
    private static CanResize otherDirection(CanResize rule, ExpandOnResize newRule) {
        return rule != null && (directions(rule) & directions(newRule)) == 0 ? rule : null;
    }

    /** 1: the height, 2: the width, 3: both (or not known: replaced by any new rule) */
    private static int directions(CanResize rule) {
        if (rule instanceof ExpandDown || rule instanceof ExpandDownByPercent) {
            return 1;
        }
        if (rule instanceof ExpandRight || rule instanceof ExpandRightByPercent) {
            return 2;
        }
        return 3;
    }
    
    public ExpandOnResize onResizeExpandRight(Component<?> component) {
        return onResizeExpandRight(component, 0);
    }
    
    public ExpandOnResize onResizeExpandRight(Component<?> component, int percent) {
        if (component == null) {
            throw new NullPointerException("Component onResizeExpandRight failure: Null component!");
        }
        ComponentWithOffset child = findChildOrFail(component,"onResizeExpandRight");

        if ( ! (child.component instanceof CanResize)) {
            throw new IllegalArgumentException("child component ("+HasName.UTIL.getName(child.component)+") does not implement "+CanResize.class.getSimpleName());
        }

        ExpandOnResize childResizeRule = percent>0 
                                            ? new  ExpandRightByPercent(getInnerRectangle(), Position.ZERO,  child, (CanResize)child.component, percent)
                                            : new  ExpandRight(getInnerRectangle(), Position.ZERO,  child, (CanResize)child.component);

        addChildResizeRule(child, childResizeRule.leaveRoomAfter(() -> roomAfter(child)));
        return childResizeRule;
    }

    public ExpandOnResize onResizeExpandDownAndRight(Component<?> component) {
        if (component == null) {
            throw new NullPointerException("Component onResizeExpandDownAndRight failure: Null component!");
        }
        ComponentWithOffset child = findChildOrFail(component,"onResizeExpandDownAndRight");

        if ( ! (child.component instanceof CanResize)) {
            throw new IllegalArgumentException("child component ("+HasName.UTIL.getName(child.component)+") does not implement "+CanResize.class.getSimpleName());
        }

        ExpandOnResize childResizeRule = new ExpandDownAndRight(getInnerRectangle(), Position.ZERO,  child, (CanResize)child.component);
        addChildResizeRule(child, childResizeRule.leaveRoomAfter(() -> roomAfter(child)));
        return childResizeRule;
    }

    public void onResizeExpandDownAndRight(Component<?> component, int percentDown, int percentRight) {
        if (component == null) {
            throw new NullPointerException("Component onResizeExpandDownAndRight failure: Null component!");
        }
        ComponentWithOffset child = findChildOrFail(component,"onResizeExpandDownAndRight");

        if ( ! (child.component instanceof CanResize)) {
            throw new IllegalArgumentException("child component ("+HasName.UTIL.getName(child.component)+") does not implement "+CanResize.class.getSimpleName());
        }
        
        ExpandOnResize childResizeRightRule = percentRight>0 
                ? new  ExpandRightByPercent(getInnerRectangle(), Position.ZERO,  child, (CanResize)child.component, percentRight)
                : new  ExpandRight(getInnerRectangle(), Position.ZERO,  child, (CanResize)child.component);

        
        ExpandOnResize childResizeDownRule = percentDown>0 
                ? new  ExpandDownByPercent(getInnerRectangle(), Position.ZERO,  child, (CanResize)child.component, percentDown)
                : new  ExpandDown(getInnerRectangle(), Position.ZERO,  child, (CanResize)child.component);

                
        removeChildResizeRule(child);                           // replaces whatever the child had, like the one without percents
        addChildResizeRule(child, childResizeRightRule.leaveRoomAfter(() -> roomAfter(child)));
        addChildResizeRule(child, childResizeDownRule.leaveRoomAfter(() -> roomAfter(child)));

    }


    public Composite appendOnResize(Consumer<Dimension> onResize) {
        return appendOnResizeRule(CanResize.UTIL.resizableFromService(onResize));
    }

    public Composite appendOnResizeRule(CanResize resizableRule) {
        if (this.onResizeService == null) {
            setOnResizeRule(resizableRule);
            return this;
        }
        
        // THIS IS NOT GOOD..  WHEN child components removed, onResize rules point to
        //                     orphans causing memory leak and undefined behaviour
        //                     need to be able to remove rules when child removed!
        
        this.onResizeService = new CanResize.Chain(this.onResizeService, resizableRule);
        resizeRulesToRun = true;
        markAsDirty();
        return this;
    }

    public Composite setOnResizeRule(CanResize resizableRule) {
        if (resizableRule == null) {                // no rules: forget which rule belonged to which child too
            this.childToResizeRule = null;
        }
        this.onResizeService = resizableRule == null ? CanResize.NOOP : resizableRule;
        return this;
    }

    public Composite setOnResize(Consumer<Dimension> onResize) {
        return setOnResizeRule(CanResize.UTIL.resizableFromService(onResize));
    }

    // TODO: not sure what this method means -- what do i
    public Composite setPosition(int i, int j) {
        this.bounds.moveTo(i, j);
        fullrecalcDim();
        return this;
    }

    private Rectangle calcBorderSize(Rectangle inner) {
        Rectangle brdr = new Rectangle.Simple(inner.getCol(), inner.getRow(), inner.getHeight() + 2,
                inner.getWidth() + 2);
        return brdr;
    }

    boolean bulkAdd = false;
    
    /** 
     * Adding components to a composite can get expensive as the number
     * of child components grows.  
     * To alleviate this, you can call
     * <pre> 
     *   setBulkAdd(true) 
     *   -- this disables fullrecalcDim() <- this can be expensive 
     *   -- then add a lot of components
     *   -- then
     *   setBulkAdd(false)
     *   -- this re-enables fullrecalcDim()
     * </pre>  
     * @param b
     */
    public void setBulkAdd(boolean b) {
        if (b != bulkAdd) {
            
            if (b == true) {
                this.bulkAdd = b;
                return ;
            }

            this.bulkAdd = false;
            fullrecalcDim();
            markAsDirty();
        }
        
    }


    private boolean  fullrecalcDim_FLAG = false;
    
    public void fullrecalcDim() {
        if (this.bulkAdd) {
            return;
        }

        if (fullrecalcDim_FLAG) {
            return;
        }

        try {
            fullrecalcDim_FLAG = true;
            Dimension previousDimension = new Dimension.Simple(this);
            fullrecalcDim(hasBorder());
            // if we have a parent, then we better tell it our new size
            if (this.getParentContainer() != null && !previousDimension.isSameDimension(this)) {
                applyResizeRulesGuard.execute(()->{
                    this.onResizeService.resize(this.getPreferredRectangleForLayout());
                    this.getParentContainer().childResized(this);
                });
            }
        } finally {
            fullrecalcDim_FLAG = false;
        }

    }

    // calculates size of this component based on size and
    // layout (positions) of all of its children
    private void fullrecalcDim(boolean includeBorder) {

        if (boundsFixed) {  // if size is fixed (based on flag)
            return;         // then don't recalculate - because expensive
        }

        List<ComponentWithOffset> visibleChildren = getVisibleChildrenComponentsWithOffset();

        for (ComponentWithOffset child : visibleChildren) {
            if (child.component instanceof Composite) {
                ((Composite) child.component).fullrecalcDim();
            }
        }

        Rectangle calculatedBounds = Rectangle.UTIL.calcDimensionsWith(visibleChildren).mergeAndExpandDimensionsWith( Rectangle.UTIL.calcDimensionsFromPositions(this.getPostion_TopLeft()) );
        if (includeBorder) {
            rebuildBorder(calcBorderSize(calculatedBounds));
            bounds = new Rectangle.Simple(this.border);
            return;
        }
        bounds = calculatedBounds;
    }

    @Override
    public boolean hasBorder() {
        return border != null;
    }

    // made again as the size changes: it keeps the colours given to it, never resolved ones (those would be fixed in the
    // new border, deaf to a later theme); given none, it follows this panel
    protected void rebuildBorder(Rectangle borderSize) {
        SimpleBorder previousBorder = border;
        Color sbColor = previousBorder != null ? previousBorder.getOwnColor() : this.getOwnColor();
        Color bColor = previousBorder != null ? previousBorder.getOwnBorderColor() : this.getOwnColor();
        this.border = new SimpleBorder(sbColor, borderSize);
        this.border.setThemeColor((theme) -> getColor());
        this.border.setBorderColor(bColor);
        this.border.setParentContainer(this);
        if (previousBorder != null) {
            this.border.takeTitleLineFrom(previousBorder);                  // the title and the parts beside it, the same components
        }
    }

    public Composite markBorderAsDirty() {
        if (this.border != null) {
            this.border.markAsDirty();
        }
        return this;
    }

    public Composite setBorder(boolean hasBorder) {

        Rectangle prevBounds = bounds;
        if (hasBorder && boundsFixed) {
            rebuildBorder(bounds);
        } else {
            fullrecalcDim(false);
            if (hasBorder) {
                this.bounds = calcBorderSize(this.bounds);
                rebuildBorder(this.bounds);
            } else {
                if (this.border != null) {
                    this.border.setRightLineComponentAt(null, null);   // no line to be on: its owner sees false next time
                }
                this.rightLineBeside = null;
                this.border = null;
            }
        }
        if ( ! prevBounds.isSameDimension(bounds)) {
            handleResizeDependants(bounds);
        }
        markAsDirty();
        return this;
    }

    public Composite setBorderColor(Color borderColors) {
        if (!hasBorder()) {
            setBorder(true);
        }
        this.border.setBorderColor(borderColors);
        // bug in border component - so this until fixed
        //this.border.setColor(borderColors);
        this.border.markAsDirty();
        this.markAsDirty();
        // due a subtle bug in the order in hw
        // setBorder(true);
        return this;
    }

    public Composite setTitle(Color titleColors, String title) {
        setBorder(true);
        this.border.setTitle(titleColors, title);
        return this;
    }

    public Composite setTitle(String title) {
        setBorder(true);
        this.border.setTitle(title);
        return this;
    }

    public String getTitle() {
        return this.border != null ? this.border.getTitle() : null;
    }

    /** a component centred on the border's top line (see SimpleBorder); null removes it */
    public Composite setTitleMiddle(Component<?> component) {
        setBorder(true);
        this.border.setTitleMiddle(component);
        markAsDirty();
        return this;
    }

    /**
     * a component at the right of the border's top line, e.g. a control; null removes it. It keeps its width (the
     * title is cut), takes clicks, and can take focus: a TAB stop before the panel's children (see SimpleBorder).
     * <pre>
     *     panel.setTitle(" Visitor stats ");
     *     panel.setTitleRight(flipButtons);
     * </pre>
     */
    public Composite setTitleRight(Component<?> component) {
        setBorder(true);
        this.border.setTitleRight(component);
        markAsDirty();
        return this;
    }

    /** the components on the border's top line drawn at this size (none without a border): the focus tree takes them in */
    public List<Component<?>> getTitleLineParts() {
        return border != null ? border.getTitleLineParts() : Collections.<Component<?>>emptyList();
    }

    private void addChild(ComponentWithOffset componentWithOffset) {
        clearComputedChildPositions();
        children.add(componentWithOffset);
        childrenInZOrder.add(componentWithOffset);
        raiseKeptOnTop();
    }

    private void addChild(int index, ComponentWithOffset componentWithOffset) {
        clearComputedChildPositions();
        children.add(index, componentWithOffset);
        childrenInZOrder.add(componentWithOffset);
        raiseKeptOnTop();
    }

    private void removeChild(ComponentWithOffset componentWithOffset) {
        clearComputedChildPositions();
        removeChildResizeRule(componentWithOffset);
        children.remove(componentWithOffset);
        childrenInZOrder.remove(componentWithOffset);
    }
    
    private void removeChildResizeRule(ComponentWithOffset componentWithOffset) {
        if (this.childToResizeRule == null) {
            return;
        }
        CanResize resizeChildRule = this.childToResizeRule.remove(componentWithOffset);
        if (resizeChildRule == null) {
            return;
        }
        if (resizeChildRule == this.onResizeService) {
            this.onResizeService = CanResize.NOOP;
            return;
        }
        if (this.onResizeService instanceof CanResize.Chain) {
            ((CanResize.Chain)this.onResizeService).remove(resizeChildRule);
        }
    }

    protected ComponentWithOffset buildCompositeWithOffset(Position offset, Component<?> component) {
        return new ComponentWithOffset(offset, component);
    }

    protected ComponentWithOffset addComponentWithOffset(Position offset, Component<?> component) {
        ComponentWithOffset componentWithOffset = buildCompositeWithOffset(offset, component);
        addChild(componentWithOffset);
        component.setParentContainer(this);
        return componentWithOffset;
    }

    protected ComponentWithOffset addComponentWithOffset(int index, Position offset, Component<?> component) {
        ComponentWithOffset componentWithOffset = buildCompositeWithOffset(offset, component);
        addChild(index, componentWithOffset);
        component.setParentContainer(this);
        return componentWithOffset;
    }

    public boolean isChildVisible(Component<?> component) {
        if (component == null) {
            throw new NullPointerException("Component isChildVisible failure: Null component!");
        }
        ComponentWithOffset child = findChildOrFail(component,"isChildVisible");

        return child.visible;
    }

    public Rectangle childAsRectangleOffset(Component<?> component) {
        if (component == null) {
            throw new NullPointerException("Component childAsRectangleOffset failure: Null component!");
        }
        ComponentWithOffset child = findChildOrFail(component,"childAsRectangleOffset");
        
        return child;
    }

    public Composite hide(Component<?> component) {
        if (component == null) {
            throw new NullPointerException("Component hide failure: Cannot hide null component!");
        }
        ComponentWithOffset child = findChildOrFail(component,"hide");

        if ( ! child.visible) {
            return this; // no change
        }

        child.visible = false;
        fullrecalcDim();
        this.markAsDirty();
        clearComputedChildPositions();
        return this;
    }

    /** is child shown (not hidden with hide())? The border, if this has one, always is. false if it is not a child of this composite */
    @Override
    public boolean isShown(Component<?> child) {
        if (child != null && child == border) {
            return true;
        }
        for (ComponentWithOffset c : getChildrenComponentsWithOffset()) {
            if (c.component == child) {
                return c.visible;
            }
        }
        return false;
    }

    public Composite show(Component<?> component) {

        if (component == null) {
            throw new NullPointerException("Component show failure: Cannot show null component!");
        }

        ComponentWithOffset child = findChildOrFail(component,"show");

        if (child.visible) {
            return this; // no change
        }

        child.visible = true;
        fullrecalcDim();
        this.markAsDirty();
        clearComputedChildPositions();
        return this;
    }

    public Composite insert(int index, Position offset, Component<?> component) {
        if (component == null) {
            throw new NullPointerException("Component insert failure: Cannot add null component!");
        }
        ComponentWithOffset child = findChild(component);
        if (child != null) {
            throw new IllegalArgumentException("Component insert failure:  Duplicate (already a child component)!");
        }
        if (component == this) {
            throw new IllegalArgumentException("Component insert failure:  Cannot insert component as a child of itself!");
        }
        addComponentWithOffset(index, offset, component);
        fullrecalcDim();
        markAsDirty();
        clearComputedChildPositions();
        return this;
    }

    public Composite insert(int index, Component<?> component) {
        return insert(index, Position.ZERO, component);
    }

    public Composite add(Position offset, Component<?> component) {
        if (component == null) {
            throw new NullPointerException("Component add failure: Cannot add null component!");
        }
        ComponentWithOffset child = findChild(component);
        if (child != null) {
            throw new IllegalArgumentException("Component add failure:  Duplicate (already a child component) !");
        }
        if (component == this) {
            throw new IllegalArgumentException("Component add failure:  Cannot add component as a child of itself!");
        }
        addComponentWithOffset(offset, component);
        fullrecalcDim();
        markAsDirty();
        clearComputedChildPositions();
        return this;
    }

    public Composite add(Component<?> component) {
        return this.add(Position.ZERO, component);
    }

    public Composite add(int offsetRow, int offsetCol, Component<?> component) {
        return this.add(new Position.Simple(offsetRow, offsetCol), component);
    }

    public Composite addBelow(Component<?> component, Component<?> anchorComponent) {
        return addBelow(component, anchorComponent, 0);
    }

    public Composite addBelow(Component<?> component, Component<?> anchorComponent, int verticalSpacer) {
        ComponentWithOffset anchorChild = findChildOrFail(anchorComponent, "addBelow.anchorComponent["+HasName.UTIL.getName(anchorComponent)+"]");
        Position childPosition = new PositionVerticalRelative(anchorChild, verticalSpacer);
        return add(childPosition, component);
    }

    public Composite addRight(Component<?> component, Component<?> anchorComponent) {
        return addRight(component, anchorComponent, 0);
    }

    public Composite addRight(Component<?> component, Component<?> anchorComponent, int horizontalSpacer) {
        ComponentWithOffset anchorChild = findChildOrFail(anchorComponent, "addRight.anchorComponent["+HasName.UTIL.getName(anchorComponent)+"]");
        Position childPosition = new PositionHorizontalRelative(anchorChild, horizontalSpacer);
        return add(childPosition, component);
    }


    private void removeOneComponent(Component<?> component) {
        ComponentWithOffset child = findChildOrFail(component, "remove");
        removeChild(child);
        child.component.setParentContainer(null);
    }

    public Composite remove(Component<?> component) {
        if (component != null && component == rightLineBeside) {
            setRightLineComponent(null, component);               // it takes its component on the right line with it
        }
        removeOneComponent(component);
        fullrecalcDim();
        markAsDirty();
        return this;
    }

    // layering functions

    /**
     * component stays above its siblings, whatever is raised later - a child added after it, one brought
     * to the front (focus raises what it reaches, and its parents) - e.g. a bar floating on a border, over
     * a splitter that gets focus as its divider is dragged. Several kept on top: the one kept last is on top, and
     * raising one of them (focus) does not change their order. Calling this again for one already kept puts it on top
     * of the others kept, e.g. a window kept above a frame that was kept on top before it.
     * It floats: a sibling that fills (onResizeExpand..) fills under it, leaving it no room.
     * <pre>
     *     area.add(new Position.Simple(0, 40), bar);
     *     area.keepOnTop(bar);
     * </pre>
     */
    public Composite keepOnTop(Component<?> component) {
        ComponentWithOffset child = findChildOrFail(component, "keepOnTop");
        child.keptOnTop = true;
        childrenInZOrder.remove(child);                 // the one kept last goes above the others kept on top
        childrenInZOrder.add(child);
        raiseKeptOnTop();
        markAsDirty();
        return this;
    }

    // after any change to the order: the children kept on top go back to the top, in their own order
    private void raiseKeptOnTop() {
        List<ComponentWithOffset> kept = new ArrayList<ComponentWithOffset>();
        for (ComponentWithOffset child : childrenInZOrder) {
            if (child.keptOnTop) {
                kept.add(child);
            }
        }
        if (!kept.isEmpty()) {
            childrenInZOrder.removeAll(kept);
            childrenInZOrder.addAll(kept);
        }
    }

    public Composite moveUp(Component<?> component) {
        ComponentWithOffset child = findChildOrFail(component, "moveUp");
        int index = childrenInZOrder.indexOf(child);
        if (index == childrenInZOrder.size() - 1) {
            return this;
        }
        childrenInZOrder.remove(child);
        childrenInZOrder.add(index + 1, child);
        raiseKeptOnTop();
        markAsDirty();
        return this;
    }

    public Composite moveDown(Component<?> component) {
        ComponentWithOffset child = findChildOrFail(component, "moveDown");
        int index = childrenInZOrder.indexOf(child);
        if (index == 0) {
            return this;
        }
        childrenInZOrder.remove(child);
        childrenInZOrder.add(index - 1, child);
        raiseKeptOnTop();
        markAsDirty();
        return this;
    }

    public Composite bringToFront(Component<?> component) {
        if (component != null && component == this.border) {
            return this;          // its border isn't a child and has no place among them: focus on a part of its top line raises nothing here
        }
        ComponentWithOffset child = findChildOrFail(component, "bringToFront");
        int index = childrenInZOrder.indexOf(child);
        if (index == childrenInZOrder.size() - 1) {
            return this;
        }
        if (index == childrenInZOrder.size()-1) {
            // already at the top
            return this;
        }
        childrenInZOrder.remove(child);
        childrenInZOrder.add(childrenInZOrder.size(), child);
        raiseKeptOnTop();
        markAsDirty();
        return this;
    }

    public boolean isChildOnTop(Component<?> component) {
        ComponentWithOffset child = findChildOrFail(component, "isChildOnTop");
        int index = childrenInZOrder.indexOf(child);
        if (index == childrenInZOrder.size() - 1) {
            return false;
        }
        if (index == childrenInZOrder.size()-1) {
            // already at the top
            return true;
        }
        return false;
    }

    public Composite bringToBack(Component<?> component) {
        ComponentWithOffset child = findChildOrFail(component, "bringToBack");
        int index = childrenInZOrder.indexOf(child);
        if (index == 0) {
            return this;
        }
        childrenInZOrder.remove(child);
        childrenInZOrder.add(0, child);
        raiseKeptOnTop();
        markAsDirty();
        return this;
    }

    protected ComponentWithOffset findChild(Component<?> component) {
        for (ComponentWithOffset child : children) {
            if (component == child.component) {
                return child;
            }
        }
        return null;
    }

    public int indexOf(Component<?> component) {
        int index = 0;
        for (ComponentWithOffset child : children) {
            if (component == child.component) {
                return index;
            }
            index++;
        }
        return -1;
    }

    public Component<?> getChild(int index) {
        return children.get(index).component;
    }

    public int size() {
        return children.size();
    }

    protected ComponentWithOffset findChildOrFail(Component<?> component) {
        return findChildOrFail(component, null);
    }

    public boolean containsChild(Component<?> component) {
        ComponentWithOffset child = findChild(component);
        return (child != null);
    }

    protected ComponentWithOffset findChildOrFail(Component<?> component, String errorPrefix) {
        ComponentWithOffset child = findChild(component);
        if (child == null) {
            throw new IllegalArgumentException(
                    (errorPrefix == null ? "" : errorPrefix + ": ") + "Could not find component! : "  + HasName.UTIL.getName(component) );
        }
        return child;
    }

    public Composite replace(Component<?> c1, Component<?> c2) {
        ComponentWithOffset child = findChildOrFail(c1, "replace");
        if (findChild(c2) != null) {
            throw new IllegalArgumentException(
                    "Could not replace component with a component that already exists as a child in composite!");
        }
        child.component.setParentContainer(null);
        child.setComponent(c2);
        child.component.setParentContainer(this);
        fullrecalcDim();
        markAsDirty();
        return this;
    }

    public Composite setDropShadow(boolean dropShadow, Component<?> component) {
        ComponentWithOffset found = findChildOrFail(component, "setDropShadow");
        found.hasShadow = dropShadow;
        return this;
    }

    public Composite moveChildTo(int row, int col, Component<?> component) {
        return moveChildTo(new Position.Simple(row, col), component);
    }

    public Composite moveChildTo(Position offset, Component<?> component) {
        ComponentWithOffset found = findChildOrFail(component, "moveChildTo");
        found.offset = offset;
        fullrecalcDim();
        markAsDirty();
        clearComputedChildPositions();
        return this;
    }

    public Composite moveChildDelta(Position offset, Component<?> component) {
        ComponentWithOffset found = findChildOrFail(component, "moveChildDelta");
        found.offset = found.offset.offsetAdd(offset);
        fullrecalcDim();
        markAsDirty();
        clearComputedChildPositions();
        return this;
    }

    @Override
    public boolean moveChildToPosition(Position position, Component<?> child) {
        if (this.hasBorder()) {
            position = position.offsetAdd(Position.DOWN_BY_1_AND_RIGHT_BY_1.negate());
        }
        moveChildTo(position, child);
        return true;
    }

    @Override
    public boolean canMoveChild(Component<?> child) {
        if (findChild(child) != null) {
            return true;
        }
        return false;
    }

    public Composite append(Component<?> component) {

        if (children.size() == 0) {
            return add(component);
        }

        boolean hasBorder = hasBorder();

        ComponentWithOffset cp = this.children.stream().max(Position.UTIL.POS_COMPARE).get();
        int rightMost = cp.getRightMostCol();
        if (component.getWidth() + rightMost < this.bounds.getWidth() + (hasBorder ? -2 : 0)) {
            return this.add(cp.getRow(), rightMost + 1, component);
        }

        Rectangle calculatedBounds = Rectangle.UTIL.calcDimensionsWith(children).mergeAndExpandDimensionsWith( Rectangle.UTIL.calcDimensionsFromPositions(this.getPostion_TopLeft()) );

        int bottomMost = calculatedBounds.getBottomMostRow();
        return this.add(bottomMost + 1, this.getPostion_TopLeft().getCol(), component);

    }

    @Override
    public int getCol() {
        return bounds.getCol();
    }

    @Override
    public int getRow() {
        return bounds.getRow();
    }

    @Override
    public int getWidth() {
        return bounds.getWidth();
    }

    @Override
    public int getHeight() {
        return bounds.getHeight();
    }

    @Override
    public void moveTo(int row, int col) {
        Position delta = this.offsetToRowCol(row, col);
        bounds.moveDelta(delta.getRow(), delta.getCol());
        fullrecalcDim();
        if (delta.getRow() != 0 || delta.getCol() != 0) {
            markAsDirty();                               // moved: its panels redraw, clearing where it was
        }
    }

    public void clearAndRemoveAllChildren() {

        List<ComponentWithOffset> copiedChildren = new ArrayList<ComponentWithOffset>(this.children);

        for (ComponentWithOffset child : copiedChildren) {
            // TODO: remove all related child resize requests 
            removeOneComponent(child.component);
        }
        fullrecalcDim();

        this.clear();

        this.onResizeService = CanResize.NOOP;

    }

    public static boolean DRAW_VIA_PARTS = true; //false;
    //public static boolean DRAW_VIA_PARTS = false;
    
    protected void clearBeforeDraw() {
       // if (!DRAW_VIA_PARTS) {
            super.clearBeforeDraw();
//            return;
//        }
        
    }

    protected void drawBorderIfNeeded(IScreenLineSegmentsBuffer segments) {
        if (hasBorder()) {
            if (segments.isEmpty()) {
               // fast!
               segments.getSegments().addAll(this.border.getSegmentsBuffer().getSegments());
            } else {
                //if (!DRAW_VIA_PARTS || this.border.isDirty()) {
                   IScreenLineSegmentsBuffer borderSegments = this.border.getSegmentsBuffer();
                   segments.merge(borderSegments);
               // }
            }
        }
    }

    @Override
    protected void draw(Color color, IScreenLineSegmentsBuffer segments) {
        draw(color, segments, this.boundsFixed);
    }


    protected void draw(Color color, IScreenLineSegmentsBuffer segments, boolean boundsFixedFlag) {
        if (resizeRulesToRun) {                                 // new rules lay out the children: the first layout needs no sums
            resizeRulesToRun = false;
            applyResizeRulesGuard.execute(()-> {
                this.onResizeService.resize(this.getPreferredRectangleForLayout());
            });
        }
        if (border != null) {
            border.checkRightLineComponent();                   // its neighbour moved or was hidden: the border draws again
        }
        drawBorderIfNeeded(segments);
        if (DRAW_VIA_PARTS /*&& children != null && children.size()>1*/) {
            clearComputedChildPositionsIfNeeded();
           DRAW_PARTS_UTIL.drawParts(this, segments.getSegments(), boundsFixedFlag);
        } else {
           drawChildren(color, segments, childrenInZOrder, boundsFixedFlag);
        }
        List<Position> carried = new ArrayList<Position>();
        sharedBorderMoves = collapseBorders ? SharedBorders.share(segments, sharedBorderBoxes(), hasBorder() ? new Rectangle.Simple(0, 0, getHeight(), getWidth()) : null,
                                                                  border != null && border.getTitle() != null, getBlockChars(),
                                                                  sharedLines.get(), sharedLineGrips.get(), getColor(), carried)
                                            : Collections.<SharedBorders.Move>emptyList();
        carriedOntoSharedLines.clear();
        for (Position p : carried) {
            carriedOntoSharedLines.add(new Position.Simple(p.getRow(), p.getCol()));
        }
    }

    /**
     * Shared borders: true - bordered children next to a line (this panel's border, a bordered neighbour, a one-cell gap
     * between two) share it, one line where there were two. Nothing about the children changes; their edges are moved
     * onto the line as they are drawn here (see SharedBorders). False (the default): every box drawn whole, as ever.
     * <pre>
     *     panel.collapseBorders(true);
     *     panel.add(new BorderedComponent(list));                 // its left edge on the panel's: ├ where they meet
     * </pre>
     */
    public Composite collapseBorders(boolean collapse) {
        if (this.collapseBorders != collapse) {
            this.collapseBorders = collapse;
            markAsDirty();
        }
        return this;
    }

    public boolean isCollapseBorders() {
        return collapseBorders;
    }

    /**
     * With collapseBorders, child and everything in it take no part: its boxes are drawn as they are, nothing moved onto
     * this panel's lines - a row of cards, a frame that should stay a frame. (A box on a surface of its own - a card's
     * background - takes no part anyway.)
     * <pre>
     *     screen.collapseBorders(true);
     *     screen.keepWhole(topHalf);           // the reports below share the screen's lines; the tiles above don't
     * </pre>
     */
    public Composite keepWhole(Component<?> child) {
        keptWhole.add(child);
        markAsDirty();
        return this;
    }

    /**
     * Lines its owner draws over it after it has drawn (a FrameSet's dividers, in this panel's cells), asked each time it
     * draws: with collapseBorders, a bordered child's edge right next to one moves onto it, as onto any line.
     */
    public Composite sharedLinesAt(java.util.function.Supplier<List<Rectangle>> lines) {
        return sharedLinesAt(lines, null);
    }

    /**
     * As sharedLinesAt(lines), with the grips its owner draws on them (a divider's ⣿⣿): nothing of a child's edge goes
     * under one - it would cover a footer's button, or a title. Where a child's edge carries something onto a line (a
     * title, a footer, a control's chips), the owner leaves those cells alone as it draws the line: carriedOntoSharedLine.
     */
    public Composite sharedLinesAt(java.util.function.Supplier<List<Rectangle>> lines, java.util.function.Supplier<List<Rectangle>> grips) {
        this.sharedLines = lines != null ? lines : Collections::emptyList;
        this.sharedLineGrips = grips != null ? grips : Collections::emptyList;
        markAsDirty();
        return this;
    }

    /** a cell a child's edge carried onto one of its owner's lines at the last draw (see sharedLinesAt): to leave alone */
    public boolean carriedOntoSharedLine(int row, int col) {
        return !carriedOntoSharedLines.isEmpty() && carriedOntoSharedLines.contains(new Position.Simple(row, col));
    }

    // the children taking part in shared borders: shown, in this layer (not kept on top, not popups)
    private List<SharedBorders.Box> sharedBorderBoxes() {
        List<SharedBorders.Box> boxes = new ArrayList<SharedBorders.Box>();
        for (ComponentWithOffset child : childrenInZOrder) {
            if (!child.visible || child.keptOnTop || child.component.getPopupOwner() != null || keptWhole.contains(child.component)) {
                continue;
            }
            Position at = getPositionRelativeToParent(child.component);
            boxes.add(new SharedBorders.Box(child.component, new Rectangle.Simple(at.getRow(), at.getCol(),
                                                                                    child.component.getHeight(), child.component.getWidth())));
        }
        return boxes;
    }

    private static Color shadowColor = new Colors.FGBGColors(Colors.IBla, Colors.On_Bla);
    private static char  shadowChar = '░';
    //private static char  shadowChar = ' ';

    protected void drawChildren(Color color, IScreenLineSegmentsBuffer destinationSegments, List<ComponentWithOffset> children, boolean boundsFixedFlag) {

        Rectangle clippedArea = bounds;

        Position offset = Position.ZERO;
        if (this.hasBorder()) {
            offset = offset.offsetToRowCol(1, 1);
            clippedArea = new Rectangle.Simple(bounds.getRow()+1, bounds.getCol()+1, bounds.getHeight()-2, bounds.getWidth()-2);   // children stay inside the border
        }

        // loop thru children and draw each
        for (ComponentWithOffset child : children) {
            
            if (child.visible == false) {
                continue;
            }

            Position childOffset = child.offset.offsetAdd(offset);

            if (boundsFixedFlag || this.hasBorder()) {
                ScreenLineSegment.UTIL.addSegmentsWithOffsetBounded(childOffset, clippedArea, destinationSegments.getSegments(),
                                                                    child.component.getSegmentsBuffer().getSegments());
                addDropShadowIfNeeded(childOffset, child, clippedArea, destinationSegments);
            } else {
                ScreenLineSegment.UTIL.addSegmentsWithOffsetUnBounded(childOffset, destinationSegments.getSegments(),
                                                                      child.component.getSegmentsBuffer().getSegments());
                addDropShadowIfNeeded(childOffset, child, clippedArea, destinationSegments);
            }
        }
    }

    private void addDropShadowIfNeeded(Position childOffset, ComponentWithOffset child, Rectangle clippedArea,
                                       IScreenLineSegmentsBuffer destinationSegments) {
        if (child.hasShadow) {
            // right shadow (clipped)
            ScreenLineSegment.UTIL.fillRectWithChar(shadowColor,
                                                    shadowChar,
                                                    new Clipped(clippedArea,new Rectangle.Simple(childOffset.getRow()+1,
                                                                                                 childOffset.getCol()+child.component.getWidth(),
                                                                                                 child.component.getHeight(), 
                                                                                                 1)),
                                                    destinationSegments.getSegments());
            // bottom shadow (clipped)
            ScreenLineSegment.UTIL.fillRectWithChar(shadowColor,
                                                    shadowChar,
                                                    new Clipped(clippedArea,new Rectangle.Simple(childOffset.getRow()+child.component.getHeight(),
                                                                                                 childOffset.getCol()+1,
                                                                                                 1, 
                                                                                                 child.component.getWidth())),
                                                    destinationSegments.getSegments());
            }
    }

    public Position getPositionRelativeToParent(Component<?> child) {
        if (this.hasBorder()) {
            if (child == this.border) {
                return Position.ZERO;
            }
            // return position of child adjusting for border offset (1,1)
            return findChildOrFail(child, "getPositionRelativeToParent").offset.offsetAdd(1, 1);
        }
        return findChildOrFail(child, "getPositionRelativeToParent").offset;
    }

    @Override
    public Component<?> getComponentAtOffset(Position offset) {

        if ( ! this.containsPosition(offset)) {
            return null;
        }

        for (SharedBorders.Move move : sharedBorderMoves) {                // a shared line: the child whose edge it is
            Position source = move.sourceOf(offset.getRow(), offset.getCol());
            if (source != null) {
                Component<?> child = (Component<?>) move.child;
                Position at = getPositionRelativeToParent(child);
                return GetComponentAtOffset.UTIL.getComponentAtOffset(child, source.offsetAdd(at.negate()));
            }
        }
        if (this.hasBorder()) {
            Component<?> onTheLines = border.getComponentOnTheLinesAt(offset);   // on the border: a control, the title, a scroll bar
            if (onTheLines != null) {
                return onTheLines;
            }
            offset = offset.offsetAdd(-1, -1);
        }

        ListIterator<ComponentWithOffset> li = childrenInZOrder.listIterator(childrenInZOrder.size());
        while (li.hasPrevious()) {
            ComponentWithOffset child = li.previous();
            if (child.visible && child.containsPosition(offset)) {
                if (child.component instanceof GetComponentAtOffset) {
                    Position relativeOffset =  offset.offsetAdd(child.offset.negate());
                    return ((GetComponentAtOffset)child.component).getComponentAtOffset(relativeOffset);
                }
                return child.component;
            }
        }
        return this;
    }

    @Override
    public void childResized(Component<?> child) {
        this.markAsDirty();
        fullrecalcDim();
        // the child's new size changes the room left for its siblings: lay them out again. Needed even though
        // fullrecalcDim() can run the rules: it skips them when this panel's size is fixed or unchanged - the
        // usual case, e.g. a side panel collapsing inside a panel its parent sized. The guard skips the call that
        // comes back here when the rules resize a child.
        applyResizeRulesGuard.execute(() -> this.onResizeService.resize(this.getPreferredRectangleForLayout()));
        clearComputedChildPositions();
    }

    @Override
    public Rectangle getRectangleForClearAndFill() {
        return bounds;
    }

    public Composite t(int i, int j, String text) {
        this.add(new TextComponent(getColor(), i, j, text));
        return this;
    }

    /**
     * Add text to panel
     * @return
     */
    public Composite t(String text) {
        this.add(new TextComponent(getColor(), text));
        return this;
    }

    public void hilite() {
        if (hasBorder()) {
            this.border.hilite();
        }
    }

    private Component<?> rightLineBeside;      // the child whose component is on the border's right line; null: none

    /**
     * component on the border's right line, level with the child beside, only while beside is shown: the border
     * draws it (its parent), at the row beside is on now, so it follows beside as it moves. See
     * HasTitleAndBorder.setRightLineComponent. Fails if beside is not a child of this panel.
     */
    @Override
    public boolean setRightLineComponent(Component<?> component, Component<?> beside) {
        if (border == null) {
            return false;
        }
        if (component == null) {
            if (beside != null && beside == rightLineBeside) {    // only the one who put it there takes it off
                rightLineBeside = null;
                border.setRightLineComponentAt(null, null);
                markAsDirty();
            }
            return true;
        }
        findChildOrFail(beside, "setRightLineComponent");
        rightLineBeside = beside;
        border.setRightLineComponentAt(component, () -> {
            ComponentWithOffset child = findChild(beside);
            return child != null && child.visible ? child.getRow() + 1 : -1;     // + 1: under the top line
        });
        markAsDirty();
        return true;
    }

    public void unHilite() {
        if (hasBorder()) {
            this.border.unHilite();
        }
    }

    public void removeChildren() {
        for (ComponentWithOffset child : new ArrayList<ComponentWithOffset>(getChildrenComponentsWithOffset())) {
            remove(child.component);
        }
    }

    /**
     * Everything this panel is the parent of: its border first, if it has one (it draws the border, and the components
     * on its lines - a title-line control, a scroll bar on the right line), then the children add(..)ed, in order. A
     * walk down the tree - focus, disabling, a theme change, a search - so reaches what is on the border as it reaches
     * the rest, with no special case. For only what was add(..)ed: getAddedChildren().
     * <pre>
     *     panel.setBorder(true).setTitleRight(closeButton);
     *     panel.add(list);
     *     panel.getChildren()        // [SimpleBorder (holding closeButton), list]
     *     panel.getAddedChildren()   // [list]
     * </pre>
     */
    @Override
    public Collection<? extends Component<?>> getChildren() {
        List<Component<?>> all = new ArrayList<Component<?>>();
        if (border != null) {
            all.add(border);
        }
        all.addAll(getAddedChildren());
        return all;
    }

    /**
     * The children add(..)ed (or insert(..)ed), in order: what add(..) puts in and remove(..) takes out. A caller that
     * counts, indexes, lays out or removes "what I put in" wants these.
     * <pre>
     *     layout.insert(layout.getAddedChildren().size() - 1, Position.ZERO, errorLine);   // just above the last one
     * </pre>
     */
    public List<Component<?>> getAddedChildren() {
        return getChildrenComponentsWithOffset().stream().map(cO -> cO.component).collect(Collectors.toList());
    }

    /** the same as getAddedChildren() */
    public List<? extends Component<?>> getChildrenList() {
        return getAddedChildren();
    }
    
    @FunctionalInterface
    static interface DrawChildTask {
        void draw(ComponentWithOffset child);
    }

    static class DRAW_PARTS_UTIL {

        static boolean suppressSTATS=true;

        /**
         * @return given a child, returns its bottom and right shadows as a List of 2 ComponentWithOffset objects
         */
        static List<ComponentWithOffset> dropShadowRectangles(Rectangle child) {
            List<ComponentWithOffset> shadows = new ArrayList<ComponentWithOffset>(2);

            Rectangle bottom = new Rectangle.Simple(child.getBottomMostRow()+1, child.getCol()+1, 1, child.getWidth());
            Rectangle right  = new Rectangle.Simple(child.getRow()+1, child.getRightMostCol()+1, child.getHeight(), 1);

            shadows.add( new ComponentWithOffset(Position.ZERO, new MultiCharComponent(shadowColor, shadowChar, bottom)));
            shadows.add( new ComponentWithOffset(Position.ZERO, new MultiCharComponent(shadowColor, shadowChar, right)));
            return shadows;
        }

        static void drawParts(Composite parent, TreeSet<ScreenLineSegment> destination, boolean boundsFixedFlag) {

            Rectangle clippedArea = parent.bounds;

            // loop thru children and draw each
            Position offsetForBorder;
            if (parent.hasBorder()) {
                offsetForBorder = Position.ZERO.offsetToRowCol(1, 1);
                // children stay inside the border - fixed size or growing: a child placed relative to
                // the composite itself (e.g. top-right) can reach the border even when it grows
                clippedArea = new Rectangle.Simple(clippedArea.getRow()+1, clippedArea.getCol()+1,
                                                   Math.max(0, clippedArea.getHeight()-2), Math.max(0, clippedArea.getWidth()-2));   // squeezed to 1 row, the border leaves nothing inside
            } else {
                offsetForBorder = Position.ZERO;
            }
            Rectangle boundingRectangle = clippedArea;
            if (boundingRectangle.getHeight() < 1 || boundingRectangle.getWidth() < 1) {
                // nothing inside to draw on: a 0-high rectangle still has a bottom row (getBottomMostRow stops at its
                // row), so intersectWith below would let the children's first row through - under a 1-row border
                return;
            }

            ElapsedTime el = ElapsedTime.start();
            List<ComponentWithOffset> reverseZOrderChildren = new ArrayList<ComponentWithOffset>(parent.childrenInZOrder).stream()
                                                                                                               .filter(c->c.visible && c.getWidth()>0 && c.getHeight()>0)
                                                                                                               .map(c->c.getComponentWithPrecomputedOffset())
                                                                                                               .flatMap(c-> c.hasShadow ? Stream.concat(Stream.of(c), dropShadowRectangles(c).stream()) 
                                                                                                                                        : Stream.of(c))
                                                                                                               .collect(Collectors.toList());

            if (reverseZOrderChildren.size()==0) {
                return ;
            }

            Component.UTIL.assertSegmentsIntegrity(parent.bounds, destination);

            Collections.reverse(reverseZOrderChildren);
            Collection<RectangleAndSubRectangles> recs = Rectangle.UTIL.differences(reverseZOrderChildren);

            int count = recs.stream().mapToInt(r -> 1 + (r.getSubs()==null?0 : r.getSubs().size())).sum();

      //      Logging.info(String.format("Parts %-20s : %-20s  #squares %4d  elapsed  %4d", "differences", StringUtils.truncate(HasName.UTIL.getName(parent),20), count,el.elapsed()));

            
            DrawChildTask drawFullChildComponent = (childToDraw) -> {
                               //noOverLapsCheck.assertTest("testing child before draw:"+String.valueOf(childToDraw), childToDraw.component.getSegmentsBuffer().getSegments());
                               Component.UTIL.assertComponentSegmentsIntegrity(childToDraw.component);
                               Rectangle boundsForChild =  new Rectangle.Simple(((Position)childToDraw).offsetAdd(offsetForBorder),((Dimension)childToDraw) ).intersectWith(boundingRectangle);
                               if (boundsForChild == null) { // null when intersectWith() detects height or width of boundingRectangle < 1
                                   return ;
                               }

                               ElapsedTime drawChildTime = new ElapsedTime();

                               // a draw means copy childToDraw segments to destination
                               
                               try {
                                   childToDraw.component.getSegmentsBuffer().getSegments().stream()
                                                        .map(s->s.fromOffset(childToDraw.offset.offsetAdd(offsetForBorder)))
                                                        .map(s-> ScreenLineSegment.UTIL.sliceIfNeededToFitRect(s, boundsForChild))
                                                        .filter(s-> s!=null)
                                                        .forEach(s->destination.add(s));
                               } catch (ConcurrentModificationException ce) {
                                   Logging.info("ConcurrentModificationException "+childToDraw.component.getClass().getName());
                                   throw ce;
                               }
                               

//                               Logging.info(String.format("Parts-child %-20s : child: %-20s  #segments %4d  elapsed  %4d",
//                                                          StringUtils.truncate(HasName.UTIL.getName(parent),20),
//                                                          StringUtils.truncate(HasName.UTIL.getName(childToDraw.component),20),
//                                                          childToDraw.component.getSegmentsBuffer().getSegments().size(),
//                                                          drawChildTime.elapsed()));

            };

            // do the first (on top) child
            drawFullChildComponent.draw(reverseZOrderChildren.get(0));
            Component.UTIL.assertSegmentsIntegrity(parent.bounds, destination);

            for (RectangleAndSubRectangles rec : recs) {
                if (rec.isFullyHidden()) {
                    continue;
                }
                ComponentWithOffset child = (ComponentWithOffset) rec.getRectangle();
                if (rec.isNotObscured()) {
                    drawFullChildComponent.draw(child);
                    Component.UTIL.assertSegmentsIntegrity(parent.bounds, destination);
                } else {
                    int rowDelta =  offsetForBorder.getRow();
                    int colDelta =  offsetForBorder.getCol();
                    List<Rectangle> srcPartsNormalized = rec.getSubs().stream().map(r -> new Rectangle.Simple(r.getRow()+rowDelta, r.getCol()+colDelta, r.getHeight(), r.getWidth())).collect(Collectors.toList());
                    SegmentsViewUtils.copyComponentParts(destination, boundingRectangle, child.component, srcPartsNormalized, child.offset.offsetAdd(offsetForBorder));
                    Component.UTIL.assertSegmentsIntegrity(parent.bounds, destination);
                }
            }

         //   Logging.info(String.format("%-20s : %-20s  #kids %4d  elapsed  %4d", "drawViaParts", StringUtils.truncate(HasName.UTIL.getName(parent),20), reverseZOrderChildren.size(),el.recalcElapsed()));

            Component.UTIL.assertSegmentsIntegrity(parent.bounds, destination);

        }

    }

}

package mizzen.components.inspect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import mizzen.components.AbstractComponentWrappper;
import mizzen.components.Component;
import mizzen.components.HasName;
import mizzen.components.ParentContainer;
import mizzen.components.TextComponent;
import mizzen.components.composite.Composite;
import mizzen.components.input.tree.DefaultTreeNode;
import mizzen.components.input.tree.TreeView;
import mizzen.controlcodes.color.Color;
import mizzen.events.EventBus;
import mizzen.events.RequestScrollToView;
import mizzen.events.OnIdleEventEventHandler.RepeatingIntervalWhileCond;
import mizzen.events.focus.FocusManager;
import mizzen.events.focus.Focusable;
import mizzen.geom.Dimension;
import mizzen.geom.Rectangle;
import mizzen.textsegments.CleanString;

/**
 * A live tree of what a screen is made of, and a frame on the screen around the item picked in it. Made for finding
 * out why a component has the size it has, where it is, what is hidden, and where keyboard focus is.
 * <p/>
 * The tree's items can be anything that stands for a component: the components themselves (ofComponents), or a
 * program's own pieces, such as parts known by an id. Three functions describe them: an item's children, the text of
 * its line, and the component to frame when it is picked.
 * <pre>
 *     ComponentInspector&lt;Component&lt;?&gt;&gt; inspector = ComponentInspector.ofComponents(mainPanel);
 *
 *     ComponentInspector&lt;Part&gt; parts = new ComponentInspector&lt;Part&gt;(rootPart,
 *             (part) -> part.children(),
 *             (part) -> part.id() + "  " + part.kind() + "  " + part.size(),
 *             (part) -> part.component());
 * </pre>
 * Each line starts with a mark: ▶ the item keyboard focus is in, ⇥ an item whose component TAB stops on (focus marks
 * need trackFocus). The tree shows itself as big as its lines; put it in something that scrolls (a WindowFrame, a
 * ScrollableComponent). InspectorWindow opens one over a running app with a key.
 * <p/>
 * Live: refresh() rebuilds the tree from the items as they are now, keeping what was open and what was picked. An item
 * not seen before opens. watch(..) does that by itself, a few times a second while the tree is on the screen, and only
 * when something changed; with followFocus on, it also picks the item focus is in, so the frame follows the user's
 * TAB around the screen.
 */
public class ComponentInspector<T> extends AbstractComponentWrappper<TreeView<DefaultTreeNode<T>>> {

    private static final String FOCUSED_MARK = "▶ ";
    private static final String TAB_STOP_MARK = "⇥ ";
    private static final String NO_MARK = "  ";

    private final T root;
    private final Function<T, List<? extends T>> childrenOf;
    private final Function<T, String> lineOf;
    private final Function<T, Component<?>> componentOf;

    private final Set<Component<?>> leftOut = Collections.newSetFromMap(new IdentityHashMap<Component<?>, Boolean>());
    private final Set<T> seen = Collections.newSetFromMap(new IdentityHashMap<T, Boolean>());
    private final List<Consumer<T>> pickListeners = new ArrayList<Consumer<T>>();

    private DefaultTreeNode<T> rootNode;
    private List<String> builtFrom = new ArrayList<String>();   // each item and its line when the tree was built
    private ComponentHighlighter highlighter;                   // null: picking frames nothing
    private FocusManager focusRoot;                             // null: no focus marks
    private Component<?> focusedComponent;                      // as at the last build: the component focus is in
    private boolean followFocus = true;
    private int watching;                                       // which call to watch(..) the running timer belongs to

    /**
     * A tree of the items under root (root itself at the top).
     * <p/>
     * childrenOf: an item's children, in order (empty or null: none). lineOf: the text of its line. componentOf: the
     * component to frame when it is picked (null: nothing to frame).
     */
    public ComponentInspector(T root, Function<T, List<? extends T>> childrenOf, Function<T, String> lineOf,
                              Function<T, Component<?>> componentOf) {
        super((Color) null, new TreeView<DefaultTreeNode<T>>((Color) null, new Dimension.Simple(1, 1), null));
        this.root = root;
        this.childrenOf = childrenOf;
        this.lineOf = lineOf;
        this.componentOf = componentOf;
        getWrappedComponent().nodeText((node) -> markOf(node.getValue()) + lineOf.apply(node.getValue()));
        getWrappedComponent().onChange((te) -> picked());
        leaveOut(this);
        refresh();
    }

    /**
     * A tree of the components under root, as they are laid out (Component and ParentContainer.getChildren). A line
     * says the component's type, its name, the start of its text, its size, and whether its parent hides it:
     * <pre>
     *     TextComponent "status" 'cpu 4 %, memory 42 %'  1x87
     *     ListBox  6x20  popup of DropdownListBox "Theme"
     * </pre>
     * A popup (a dropdown's open list, a menu) is drawn on the root panel, not inside what opened it, so its line
     * names its owner: the component it belongs to for focus.
     */
    public static ComponentInspector<Component<?>> ofComponents(Component<?> root) {
        return new ComponentInspector<Component<?>>(root, ComponentInspector::childrenOfComponent,
                                                    ComponentInspector::describe, (component) -> component);
    }

    // ---- what is shown --------------------------------------------------------------------------

    /**
     * Leaves component out of the tree, with everything under it: the window the inspector is shown in, for example.
     * The inspector itself and its frame are always left out.
     */
    public ComponentInspector<T> leaveOut(Component<?> component) {
        if (component != null) {
            leftOut.add(component);
        }
        return this;
    }

    /**
     * Frames the item picked with a ComponentHighlighter drawn on over (usually the app's main panel). Without one,
     * picking only tells the onPick listeners.
     */
    public ComponentInspector<T> highlightOn(Composite over) {
        return highlighter == null ? highlightWith(new ComponentHighlighter(over)) : this;
    }

    /**
     * Frames the item picked with a highlighter the caller made, which other code may also use (e.g. to take the frame
     * away when what it frames is replaced). Its frame lines are left out of the tree.
     */
    public ComponentInspector<T> highlightWith(ComponentHighlighter highlighter) {
        this.highlighter = highlighter;
        for (Component<?> line : highlighter.getFrameLines()) {
            leaveOut(line);
        }
        highlighter.highlight(componentOf(getPicked()));
        return this;
    }

    /**
     * Marks the item focus is in (▶) and the items TAB stops on (⇥), using the app's root focus manager
     * (TUIApp.getApplicationFocusManager()). null: no focus marks.
     */
    public ComponentInspector<T> trackFocus(FocusManager root) {
        this.focusRoot = root;
        refresh();
        return this;
    }

    /**
     * true (the default): while watched, the item keyboard focus is in is picked as focus moves, so the frame shows
     * which component the user is working with. Needs trackFocus. Focus inside the inspector, or in anything left out
     * of the tree, picks nothing.
     */
    public ComponentInspector<T> followFocus(boolean followFocus) {
        this.followFocus = followFocus;
        return this;
    }

    /**
     * Tells listener each item picked, by the user or with pick(..); null when nothing is picked. E.g. to show the
     * item's details beside the tree.
     */
    public ComponentInspector<T> onPick(Consumer<T> listener) {
        pickListeners.add(listener);
        return this;
    }

    // ---- picking --------------------------------------------------------------------------------

    /**
     * Returns the item picked, or null.
     */
    public T getPicked() {
        DefaultTreeNode<T> node = getWrappedComponent().getValue();
        return node == null ? null : node.getValue();
    }

    /**
     * Picks item, opening the tree down to it, frames its component and tells the onPick listeners; null picks
     * nothing. An item not in the tree (left out, or not there yet) picks nothing.
     */
    public ComponentInspector<T> pick(T item) {
        DefaultTreeNode<T> node = item == null ? null : find(rootNode, item);
        if (node != getWrappedComponent().getValue()) {
            getWrappedComponent().setValue(node);
            picked();
        }
        return this;
    }

    // the user moved the selection, or pick(..) did: frame it and tell the listeners
    private void picked() {
        T item = getPicked();
        if (highlighter != null) {
            highlighter.highlight(componentOf(item));
        }
        for (Consumer<T> listener : pickListeners) {
            listener.accept(item);
        }
    }

    // ---- keeping it live ------------------------------------------------------------------------

    /**
     * Builds the tree again from the items as they are now. What was open stays open, an item not seen before opens,
     * and what was picked stays picked if it is still there.
     */
    public ComponentInspector<T> refresh() {
        T picked = getPicked();
        List<T> open = new ArrayList<T>();
        if (rootNode != null) {
            collectOpen(rootNode, open);
        }
        focusedComponent = focusedComponent();
        rootNode = treeOf(root);
        getWrappedComponent().setModel(rootNode.asModel());
        reopen(rootNode, open);
        builtFrom = snapshot();
        DefaultTreeNode<T> again = picked == null ? null : find(rootNode, picked);
        if (again != null) {
            getWrappedComponent().setValue(again);
        }
        if (highlighter != null) {
            highlighter.highlight(componentOf(again == null ? null : picked));
        }
        return this;
    }

    /**
     * Keeps the tree live while it is on the screen: every millis milliseconds (on the event thread, between redraws)
     * it rebuilds the tree if an item came, went or changed its line, picks the item focus is in (followFocus), and
     * moves the frame if its component moved or resized. It stops by itself once the tree is off the screen; call it
     * again when the tree is shown again. A second call replaces the first.
     */
    public ComponentInspector<T> watch(EventBus bus, int millis) {
        int mine = ++watching;
        bus.appendIdleEventHandler(new RepeatingIntervalWhileCond(millis,
                () -> mine == watching && Component.UTIL.getCanvasOffsetFor(this) != null,
                (te) -> update(te.getEventBus())));
        return this;
    }

    /**
     * Stops what watch(..) started.
     */
    public ComponentInspector<T> stopWatching() {
        watching++;
        return this;
    }

    /**
     * One look, as watch(..) does it: rebuild if anything in the tree changed, follow focus, move the frame.
     */
    public void update() {
        update(null);
    }

    /**
     * As update(); bus, if given, is used to scroll the tree to an item picked because focus moved to it.
     */
    private void update(EventBus bus) {
        if (!snapshot().equals(builtFrom) || focusedComponent() != focusedComponent) {
            refresh();
        }
        if (followFocus && focusedComponent != null) {
            T focusedItem = itemFor(focusedComponent);
            if (focusedItem != null && focusedItem != getPicked()) {
                pick(focusedItem);
                scrollToPicked(bus);
            }
        }
        if (highlighter != null) {
            highlighter.update();
        }
    }

    /**
     * Asks whatever scrolls the tree (a window, a scroll pane) to bring the picked item's line into view. The line's
     * row is counted the way the tree shows its lines: an item, then its children if it is open.
     */
    private void scrollToPicked(EventBus bus) {
        DefaultTreeNode<T> picked = getWrappedComponent().getValue();
        if (bus == null || picked == null) {
            return;
        }
        int[] row = { 0 };
        if (countRowsTo(rootNode, picked, row)) {
            TreeView<DefaultTreeNode<T>> tree = getWrappedComponent();
            bus.raiseEvent(new RequestScrollToView(tree, tree, new Rectangle.Simple(row[0], 0, 1, Math.max(1, tree.getWidth()))));
        }
    }

    // counts the rows shown before target; true once it is found
    private boolean countRowsTo(DefaultTreeNode<T> node, DefaultTreeNode<T> target, int[] row) {
        if (node == target) {
            return true;
        }
        row[0]++;
        if (getWrappedComponent().isExpanded(node)) {
            for (DefaultTreeNode<T> child : node.getChildren()) {
                if (countRowsTo(child, target, row)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ---- the tree -------------------------------------------------------------------------------

    private DefaultTreeNode<T> treeOf(T item) {
        DefaultTreeNode<T> node = new DefaultTreeNode<T>(item);
        for (T child : childrenOf(item)) {
            node.add(treeOf(child));
        }
        return node;
    }

    // the children shown: those not left out
    private List<T> childrenOf(T item) {
        List<T> shown = new ArrayList<T>();
        List<? extends T> children = childrenOf.apply(item);
        if (children != null) {
            for (T child : children) {
                Component<?> component = componentOf(child);
                if (component == null || !leftOut.contains(component)) {
                    shown.add(child);
                }
            }
        }
        return shown;
    }

    private Component<?> componentOf(T item) {
        return item == null ? null : componentOf.apply(item);
    }

    // every item in the tree with its line: when this changes, the tree is built again
    private List<String> snapshot() {
        List<String> all = new ArrayList<String>();
        snapshot(root, all);
        return all;
    }

    private void snapshot(T item, List<String> all) {
        all.add(System.identityHashCode(item) + " " + lineOf.apply(item));
        for (T child : childrenOf(item)) {
            snapshot(child, all);
        }
    }

    private void collectOpen(DefaultTreeNode<T> node, List<T> open) {
        if (getWrappedComponent().isExpanded(node)) {
            open.add(node.getValue());
        }
        for (DefaultTreeNode<T> child : node.getChildren()) {
            collectOpen(child, open);
        }
    }

    // opens what was open before, and every item not seen before
    private void reopen(DefaultTreeNode<T> node, List<T> open) {
        if (seen.add(node.getValue()) || open.contains(node.getValue())) {
            getWrappedComponent().expand(node);
        }
        for (DefaultTreeNode<T> child : node.getChildren()) {
            reopen(child, open);
        }
    }

    private DefaultTreeNode<T> find(DefaultTreeNode<T> node, T item) {
        if (node == null) {
            return null;
        }
        if (node.getValue() == item) {
            return node;
        }
        for (DefaultTreeNode<T> child : node.getChildren()) {
            DefaultTreeNode<T> found = find(child, item);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    // ---- focus ----------------------------------------------------------------------------------

    /**
     * Returns the component keyboard focus is in, or null without trackFocus, when nothing has focus, or when focus is
     * in something left out of the tree (the inspector's own window, while the user works in it).
     */
    private Component<?> focusedComponent() {
        if (focusRoot == null) {
            return null;
        }
        Focusable focused = FocusManager.UTIL.findCurrentFocus(focusRoot);
        Component<?> component = focused == null ? null : focused.getFocusComponent();
        for (Object at = component; at instanceof Component; at = ((Component<?>) at).getParentContainer()) {
            if (leftOut.contains(at)) {
                return null;
            }
        }
        return component;
    }

    /**
     * Returns the item whose component is the focused one or holds it: the deepest one, found by climbing from the
     * focused component through its parents. null if no item holds it.
     */
    private T itemFor(Component<?> component) {
        Map<Component<?>, T> byComponent = new IdentityHashMap<Component<?>, T>();
        collectByComponent(rootNode, byComponent);
        for (Object at = component; at instanceof Component; at = ((Component<?>) at).getParentContainer()) {
            T item = byComponent.get(at);
            if (item != null) {
                return item;
            }
        }
        return null;
    }

    private void collectByComponent(DefaultTreeNode<T> node, Map<Component<?>, T> byComponent) {
        Component<?> component = componentOf(node.getValue());
        if (component != null) {
            byComponent.put(component, node.getValue());
        }
        for (DefaultTreeNode<T> child : node.getChildren()) {
            collectByComponent(child, byComponent);
        }
    }

    /**
     * Returns the mark at the start of item's line: ▶ if focus is in it (the deepest item holding the focused
     * component), ⇥ if its component is one TAB stops on, else blanks of the same width.
     */
    private String markOf(T item) {
        Component<?> component = componentOf(item);
        if (focusedComponent != null && component != null && itemFor(focusedComponent) == item) {
            return FOCUSED_MARK;
        }
        return isTabStop(component) ? TAB_STOP_MARK : NO_MARK;
    }

    /**
     * Says whether TAB stops on component itself: it takes focus, is not a group of other focusable components (a
     * focus manager), is enabled, and is not skipped by TAB.
     */
    private static boolean isTabStop(Component<?> component) {
        if (component == null) {
            return false;
        }
        Focusable focusable = FocusManager.UTIL.focusableFromComponent(component);
        return focusable != null && !(focusable instanceof FocusManager) && focusable.isTabStop() && focusable.isEnabled();
    }

    // ---- ofComponents ---------------------------------------------------------------------------

    private static List<Component<?>> childrenOfComponent(Component<?> component) {
        if (!(component instanceof ParentContainer)) {
            return Collections.emptyList();
        }
        return new ArrayList<Component<?>>(((ParentContainer) component).getChildren());
    }

    /**
     * Returns a component's line: its type (an anonymous class by what it extends), its name if short, the start of
     * its text, its size, "hidden" if its parent doesn't show it, and the owner of a popup.
     * <pre>
     *     TableComponent "sales"  9x70
     *     TextComponent 'Text boxes'  1x10  hidden
     * </pre>
     */
    static String describe(Component<?> component) {
        Class<?> type = component.getClass();
        while (type.isAnonymousClass()) {
            type = type.getSuperclass();
        }
        String name = component instanceof HasName ? ((HasName<?>) component).getName() : null;
        String named = name == null || name.isEmpty() || name.length() > 30 ? "" : " \"" + name + "\"";
        String text = component instanceof TextComponent ? " '" + firstLine(((TextComponent) component).getText()) + "'" : "";
        ParentContainer parent = component.getParentContainer();
        String hidden = parent != null && !parent.isShown(component) ? "  hidden" : "";
        Component<?> owner = component.getPopupOwner();
        String popup = owner == null ? "" : "  popup of " + shortName(owner);
        return type.getSimpleName() + named + text + "  " + component.getHeight() + "x" + component.getWidth() + hidden + popup;
    }

    // e.g. DropdownListBox "Theme": the type and, if short, the name
    private static String shortName(Component<?> component) {
        String name = component instanceof HasName ? ((HasName<?>) component).getName() : null;
        return component.getClass().getSimpleName() + (name == null || name.isEmpty() || name.length() > 30 ? "" : " \"" + name + "\"");
    }

    /**
     * Returns text as one short line: colour codes taken out, its first line only, cut to 30 characters; "…" says
     * there is more.
     */
    private static String firstLine(String text) {
        String plain = text == null ? "" : CleanString.UTIL.clean(text).trim();
        int lineEnd = plain.indexOf('\n');
        boolean more = lineEnd >= 0;
        String line = more ? plain.substring(0, lineEnd).trim() : plain;
        if (line.length() > 30) {
            line = line.substring(0, 30);
            more = true;
        }
        return more ? line + "…" : line;
    }
}

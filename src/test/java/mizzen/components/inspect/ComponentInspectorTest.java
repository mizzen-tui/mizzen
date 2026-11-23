package mizzen.components.inspect;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import junit.framework.TestCase;
import mizzen.components.Component;
import mizzen.components.TextComponent;
import mizzen.components.composite.Composite;
import mizzen.components.composite.VerticalPanel;
import mizzen.components.input.Button;
import mizzen.core.TextSnapshot;
import mizzen.geom.Dimension;
import mizzen.supportfortesting.CanvasForTesting;

/**
 * ComponentInspector and ComponentHighlighter: the tree's lines and marks, picking and the frame it draws, the frame
 * following its component and cut at the panel's edges, rebuilding while keeping what was open and picked, and a tree
 * of a program's own items (as a program with parts known by id would make).
 */
public class ComponentInspectorTest extends TestCase {

    private static Composite screen() {
        Composite screen = new Composite();
        screen.resize(new Dimension.Simple(10, 40));
        screen.add(2, 5, new TextComponent("hello"));
        screen.add(5, 5, new Button("Save"));
        return screen;
    }

    /** puts screen on a canvas, at its top left: its components then have a place on the screen, which a frame needs */
    private static Composite onCanvas(Composite screen) {
        try {
            CanvasForTesting.buildCanvasForTestingNoControlCodesInOutput().addComponentSegments(0, 0, screen);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return screen;
    }

    private static String rendered(Composite screen) {
        return new TextSnapshot(screen.getHeight(), screen.getWidth()).render(screen);
    }

    private static String[] rows(Composite screen) {
        return rendered(screen).split("\n", -1);
    }

    /** a line per component: type, the start of its text, its size; a button is marked as a TAB stop */
    public void testLinesSayWhatEachComponentIs() {
        ComponentInspector<Component<?>> inspector = ComponentInspector.ofComponents(screen());
        String tree = new TextSnapshot(10, 60).render(inspector);
        assertTrue(tree, tree.contains("TextComponent 'hello'  1x5"));
        assertTrue(tree, tree.contains("⇥ Button"));
    }

    /** the inspector, put inside the screen it inspects, leaves itself out */
    public void testItLeavesItselfOut() {
        Composite screen = screen();
        ComponentInspector<Component<?>> inspector = ComponentInspector.ofComponents(screen);
        screen.add(0, 20, inspector);
        inspector.refresh();
        String tree = new TextSnapshot(10, 80).render(inspector);
        assertFalse(tree, tree.contains("ComponentInspector"));
    }

    /** picked, a component gets a frame one cell outside it, and the listeners hear of it */
    public void testPickingFramesTheComponent() {
        Composite screen = screen();
        TextComponent hello = (TextComponent) screen.getAddedChildren().get(0);
        onCanvas(screen);
        List<Component<?>> heard = new ArrayList<Component<?>>();
        ComponentInspector<Component<?>> inspector = ComponentInspector.ofComponents(screen).highlightOn(screen);
        inspector.onPick(heard::add);
        inspector.pick(hello);
        String[] rows = rows(screen);
        assertEquals(String.join("\n", rows), "    ┏━━━━━┓", rows[1].substring(0, 11));
        assertEquals("    ┃hello┃", rows[2].substring(0, 11));
        assertEquals("    ┗━━━━━┛", rows[3].substring(0, 11));
        assertEquals(Collections.singletonList(hello), heard);
        assertEquals("the screen did not grow", 10, screen.getHeight());
    }

    /** the frame follows its component when it moves (update, as watch does it) */
    public void testTheFrameFollowsAMove() {
        Composite screen = screen();
        TextComponent hello = (TextComponent) screen.getAddedChildren().get(0);
        onCanvas(screen);
        ComponentHighlighter highlighter = new ComponentHighlighter(screen).highlight(hello);
        screen.moveChildTo(6, 20, hello);
        assertTrue("moved: the frame changes", highlighter.update());
        assertFalse("not moved again: nothing to do", highlighter.update());
        String[] rows = rows(screen);
        assertEquals(String.join("\n", rows), "┏━━━━━┓", rows[5].substring(19, 26));
    }

    /** highlight(null): the frame goes */
    public void testNoHighlightNoFrame() {
        Composite screen = screen();
        TextComponent hello = (TextComponent) screen.getAddedChildren().get(0);
        onCanvas(screen);
        ComponentHighlighter highlighter = new ComponentHighlighter(screen).highlight(hello);
        assertTrue(rendered(screen), rendered(screen).contains("┃hello┃"));
        highlighter.highlight(null);
        assertFalse(rendered(screen), rendered(screen).contains("┃"));
    }

    /** a component in the corner: the frame is cut at the panel's edges, and the panel doesn't grow to hold it */
    public void testTheFrameIsCutAtTheEdges() {
        Composite screen = new Composite();
        screen.resize(new Dimension.Simple(4, 10));
        TextComponent corner = new TextComponent("abc");
        screen.add(0, 0, corner);
        onCanvas(screen);
        new ComponentHighlighter(screen).highlight(corner);
        String[] rows = rows(screen);
        assertEquals(String.join("\n", rows), "abc┃", rows[0].substring(0, 4));
        assertEquals("━━━┛", rows[1].substring(0, 4));
        assertEquals("4x10", screen.getHeight() + "x" + screen.getWidth());
    }

    /** rebuilt after a change: what was picked stays picked, and a component added since is in the tree */
    public void testRefreshKeepsThePickAndShowsWhatCame() {
        Composite screen = screen();
        TextComponent hello = (TextComponent) screen.getAddedChildren().get(0);
        ComponentInspector<Component<?>> inspector = ComponentInspector.ofComponents(screen);
        inspector.pick(hello);
        screen.add(8, 5, new TextComponent("later"));
        inspector.update();                                        // as watch does it: the tree changed, so rebuilt
        assertSame(hello, inspector.getPicked());
        String tree = new TextSnapshot(10, 60).render(inspector);
        assertTrue(tree, tree.contains("'later'"));
    }

    /** a popup (drawn on the root panel) names the component it belongs to */
    public void testAPopupNamesItsOwner() {
        Composite screen = screen();
        Button owner = (Button) screen.getAddedChildren().get(1);
        owner.setName("Theme");
        VerticalPanel list = new VerticalPanel();
        list.addText("Legacy");
        Component.UTIL.setPopupOwner(list, owner);
        screen.add(6, 5, list);
        String tree = new TextSnapshot(10, 80).render(ComponentInspector.ofComponents(screen));
        assertTrue(tree, tree.contains("popup of Button \"Theme\""));
    }

    /** a program's own items: a line of its choosing, and the item's component framed when picked */
    public void testATreeOfAProgramsOwnItems() {
        Composite screen = screen();
        TextComponent hello = (TextComponent) screen.getAddedChildren().get(0);
        Button save = (Button) screen.getAddedChildren().get(1);
        Item top = new Item("screen", screen, new Item("greeting", hello), new Item("save", save));
        ComponentInspector<Item> inspector = new ComponentInspector<Item>(top, (item) -> item.children,
                (item) -> item.id, (item) -> item.component).highlightOn(screen);
        String tree = new TextSnapshot(6, 40).render(inspector);
        assertTrue(tree, tree.contains("greeting"));
        assertTrue(tree, tree.contains("⇥ save"));
        onCanvas(screen);
        inspector.pick(top.children.get(0));
        assertTrue(rendered(screen), rendered(screen).contains("┃hello┃"));
    }

    /** in a panel with a border, the frame is still one cell outside the component (children start inside the border) */
    public void testTheFrameInABorderedPanel() {
        Composite screen = screen();
        screen.setBorder(true);
        TextComponent hello = (TextComponent) screen.getAddedChildren().get(0);
        onCanvas(screen);
        new ComponentHighlighter(screen).highlight(hello);
        String[] rows = rows(screen);
        assertEquals(String.join("\n", rows), "│    ┏━━━━━┓", rows[2].substring(0, 12));
        assertEquals("│    ┃hello┃", rows[3].substring(0, 12));
    }

    /** a window added after the frame, over it, is drawn above the frame's lines */
    public void testAWindowAddedLaterIsAboveTheFrame() {
        Composite screen = screen();
        TextComponent hello = (TextComponent) screen.getAddedChildren().get(0);
        onCanvas(screen);
        new ComponentHighlighter(screen).highlight(hello);
        mizzen.components.WindowFrame window = new mizzen.components.WindowFrame(" W ", new TextComponent("inside"));
        window.resize(new Dimension.Simple(4, 12));
        screen.add(3, 7, window);
        screen.keepOnTop(window);
        String[] rows = rows(screen);
        assertEquals(String.join("\n", rows), "┌ W ", rows[3].substring(7, 11));
    }

    /** a tree longer than its window: the window's view scrolls it, with a bar; resizing the window resizes the view */
    public void testATallTreeScrollsInItsWindow() {
        VerticalPanel lines = new VerticalPanel();
        for (int i = 0; i < 30; i++) {
            lines.addText("line " + i);
        }
        mizzen.components.WindowFrame window = InspectorWindow.scrollingWindow(" Components ", lines);
        window.resize(new Dimension.Simple(10, 30));
        mizzen.components.scroll.ScrollView view = (mizzen.components.scroll.ScrollView) window.getChildren().stream()
                .filter((c) -> c instanceof mizzen.components.scroll.ScrollView).findFirst().orElse(null);
        assertNotNull("the window holds a view: " + window.getChildren(), view);
        assertEquals("the window's inside", "8x28", view.getHeight() + "x" + view.getWidth());
        assertTrue(view.canScroll());
        String shown = new TextSnapshot(10, 30).render(window);
        assertTrue(shown, shown.contains("▒"));
        window.resize(new Dimension.Simple(14, 40));
        assertEquals("12x38", view.getHeight() + "x" + view.getWidth());
    }

    private static class Item {
        final String id;
        final Component<?> component;
        final List<Item> children;

        Item(String id, Component<?> component, Item... children) {
            this.id = id;
            this.component = component;
            this.children = Arrays.asList(children);
        }
    }
}

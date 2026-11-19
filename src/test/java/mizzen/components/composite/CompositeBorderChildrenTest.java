package mizzen.components.composite;

import mizzen.components.SimpleBorder;
import mizzen.components.TextComponent;
import mizzen.components.input.Button;
import mizzen.components.theme.Theme;
import mizzen.events.EventBus;
import junit.framework.TestCase;

/**
 * A Composite's border is one of its children: getChildren() lists it (first), so a walk down the tree - disabling, a
 * theme change, focus - reaches the components on the border as it reaches the others. getAddedChildren() is only what
 * was add(..)ed.
 */
public class CompositeBorderChildrenTest extends TestCase {

    /** a title-line component that counts the times it was told to forget its theme */
    private static class Counting extends TextComponent {
        int forgot;

        Counting() {
            super("[x]");
        }

        @Override
        public void forgetTheme() {
            forgot++;
            super.forgetTheme();
        }
    }

    public void testTheBorderIsTheFirstChildAndNotAnAddedOne() {
        VerticalPanel panel = new VerticalPanel();
        TextComponent inside = new TextComponent("inside");
        panel.add(inside);
        assertEquals("no border: only what was added", 1, panel.getChildren().size());
        panel.setBorder(true);
        java.util.List<?> children = new java.util.ArrayList<>(panel.getChildren());
        assertEquals(2, children.size());
        assertTrue("the border first", children.get(0) instanceof SimpleBorder);
        assertSame(inside, children.get(1));
        assertEquals("added: only inside", java.util.Collections.singletonList(inside), panel.getAddedChildren());
        assertSame("its parent is the panel", panel, ((SimpleBorder) children.get(0)).getParentContainer());
    }

    public void testDisablingAPanelDisablesTheControlsOnItsBorder() {
        VerticalPanel panel = new VerticalPanel();
        panel.setBorder(true);
        panel.add(new TextComponent("inside"));
        Button onTheLine = new Button("[x]");
        panel.setTitleRight(onTheLine);
        panel.setEnabled(false, new EventBus.STUBBED());
        assertFalse("the button on the top line is disabled with its panel", onTheLine.isEnabled());
    }

    public void testAThemeChangeReachesTheComponentsOnTheBorder() {
        VerticalPanel panel = new VerticalPanel();
        panel.setBorder(true);
        panel.add(new TextComponent("inside"));    // wide enough for the title line to be drawn
        Counting onTheLine = new Counting();
        panel.setTitleRight(onTheLine);
        onTheLine.forgot = 0;                       // being put on the line may tell it once: count only Theme.forget's
        Theme.forget(panel);
        assertEquals("told to forget its theme, as the panel's other components are", 1, onTheLine.forgot);
    }
}

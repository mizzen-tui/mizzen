package mizzen.components;

import mizzen.components.composite.HorizontalPanel;
import mizzen.components.composite.VerticalPanel;
import junit.framework.TestCase;

/**
 * A fold (CollapsiblePanel) and a side panel (CollapsibleSidePanel) made around empty content and filled afterwards -
 * as a program that builds a screen piece by piece does - end up as if their content had been there from the start:
 * the same sizes, open and closed, and they can be added to a row while still empty.
 */
public class CollapsibleFilledLaterTest extends TestCase {

    // the content a fold or a side panel shows: three lines, the widest 30 characters
    private static VerticalPanel fill(VerticalPanel content) {
        return content.addText("one").addText(String.format("%-30s", "two")).addText("three");
    }

    private static String sizes(Component<?> c) {
        return c.getHeight() + "x" + c.getWidth();
    }

    public void testAFoldFilledLaterIsSizedAsOneMadeFull() {
        CollapsiblePanel full = new CollapsiblePanel("Output", fill(new VerticalPanel()));
        VerticalPanel content = new VerticalPanel();
        CollapsiblePanel later = new CollapsiblePanel("Output", content);
        new VerticalPanel().add(later);
        fill(content);

        assertEquals("closed", sizes(full), sizes(later));
        assertEquals("the title bar", sizes(full.titleBanner), sizes(later.titleBanner));
        full.setOpen(true);
        later.setOpen(true);
        assertEquals("open", sizes(full), sizes(later));
    }

    public void testAFoldGrowsWithItsContentWhileOpen() {
        VerticalPanel content = new VerticalPanel();
        CollapsiblePanel later = new CollapsiblePanel("Output", content);
        later.setOpen(true);
        fill(content);
        CollapsiblePanel full = new CollapsiblePanel("Output", fill(new VerticalPanel())).setOpen(true);
        assertEquals(sizes(full), sizes(later));
    }

    public void testAnEmptySidePanelCanBeAddedToARow() {
        CollapsibleSidePanel side = new CollapsibleSidePanel(new VerticalPanel());
        new HorizontalPanel().add(side);                    // threw: its button at column -1
    }

    public void testASidePanelFilledLaterIsSizedAsOneMadeFull() {
        CollapsibleSidePanel full = new CollapsibleSidePanel(fill(new VerticalPanel()));
        new HorizontalPanel().add(full);
        VerticalPanel content = new VerticalPanel();
        CollapsibleSidePanel later = new CollapsibleSidePanel(content);
        new HorizontalPanel().add(later);
        fill(content);

        assertEquals("open", sizes(full), sizes(later));
        full.collapse();
        later.collapse();
        assertEquals("closed: the strip as high as the content", sizes(full), sizes(later));
        full.expand();
        later.expand();
        assertEquals("open again", sizes(full), sizes(later));
    }
}

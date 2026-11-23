package mizzen.components;

import mizzen.components.composite.HorizontalPanel;
import mizzen.components.input.Button;
import junit.framework.TestCase;

/**
 * A hidden button takes its separator with it, and brings it back when shown again: a separator shows only between
 * two buttons that are shown. The end pieces stay.
 */
public class ButtonBarHiddenButtonTest extends TestCase {

    private final ButtonBar bar = new ButtonBar();
    private final Button restart = new Button("Restart"), backup = new Button("Backup"), quit = new Button("Quit");

    @Override
    protected void setUp() {
        bar.addComponent(restart);
        bar.addComponent(backup);
        bar.addComponent(quit);
    }

    // the row as shown: B for a button, | for a middle separator, the end pieces left out
    private String row() {
        HorizontalPanel panel = bar.getWrappedComponent();
        StringBuilder row = new StringBuilder();
        for (Component<?> child : panel.getAddedChildren()) {
            if (!panel.isShown(child)) {
                continue;
            }
            if (child instanceof Button) {
                row.append('B');
            } else if (child instanceof CharComponent && child != panel.getAddedChildren().get(0)
                    && child != panel.getAddedChildren().get(panel.getAddedChildren().size() - 1)) {
                row.append('|');
            }
        }
        return row.toString();
    }

    public void testAllShown() {
        assertEquals("B|B|B", row());
    }

    public void testTheMiddleOneHiddenLeavesOneSeparator() {
        backup.hide();
        assertEquals("B|B", row());
        backup.show();
        assertEquals("shown again: its separator back", "B|B|B", row());
    }

    public void testTheFirstOrTheLastHiddenLeavesNoSeparatorAtTheEdge() {
        restart.hide();
        assertEquals("B|B", row());
        restart.show();
        quit.hide();
        assertEquals("B|B", row());
    }

    public void testTwoHiddenLeaveOne() {
        restart.hide();
        backup.hide();
        assertEquals("B", row());
    }
}

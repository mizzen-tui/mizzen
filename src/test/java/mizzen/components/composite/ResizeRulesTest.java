package mizzen.components.composite;

import mizzen.components.BoundedComponent;
import mizzen.controlcodes.color.Colors;
import mizzen.geom.CanResize;
import mizzen.geom.Dimension;
import junit.framework.TestCase;

/**
 * Resize rules: a rule belongs to the parent and sizes one child from the parent's size. A child
 * that grows leaves room for the siblings after it, a rule can have a minimum, a height rule and a
 * width rule can sit together, and the rules run before the first draw.
 */
public class ResizeRulesTest extends TestCase {

    private static BoundedComponent.DONOTHING box(int height, int width) {
        return new BoundedComponent.DONOTHING(height, width);
    }

    public void testAFillLeavesRoomForThePanesAfterIt() {
        HorizontalPanel row = new HorizontalPanel(Colors.DEFAULT_COLOR, 1);
        BoundedComponent.DONOTHING table = box(5, 10), actions = box(5, 26);
        row.add(table);
        row.add(actions);
        row.onResizeExpandRight(table);
        row.resize(new Dimension.Simple(5, 100));
        assertEquals("100 less the gap and the actions", 73, table.getWidth());
        assertEquals("the actions keep their width", 26, actions.getWidth());
    }

    public void testTheMiddleOfAStackFillsDownToTheRowsBelowIt() {
        VerticalPanel stack = new VerticalPanel();
        BoundedComponent.DONOTHING heading = box(1, 40), list = box(3, 40), buttons = box(1, 40);
        stack.add(heading);
        stack.add(list);
        stack.add(buttons);
        stack.onResizeExpandDown(list);
        stack.resize(new Dimension.Simple(20, 40));
        assertEquals("20 less the heading and the buttons", 18, list.getHeight());
    }

    public void testAFillStopsAtASiblingThatStaysPut() {
        Composite panel = new Composite(new Dimension.Simple(5, 80));
        BoundedComponent.DONOTHING left = box(5, 10), fixed = box(5, 10);
        panel.add(0, 0, left);
        panel.add(0, 50, fixed);
        panel.onResizeExpandRight(left);
        panel.resize(new Dimension.Simple(5, 100));
        assertEquals("up to the sibling at column 50", 50, left.getWidth());
    }

    public void testTheLastChildFillsAsBefore() {
        VerticalPanel stack = new VerticalPanel();
        BoundedComponent.DONOTHING heading = box(1, 40), rest = box(3, 40);
        stack.add(heading);
        stack.add(rest);
        stack.onResizeExpandDownAndRight(rest);
        stack.resize(new Dimension.Simple(20, 60));
        assertEquals(19, rest.getHeight());
        assertEquals(60, rest.getWidth());
    }

    public void testAtLeast() {
        VerticalPanel stack = new VerticalPanel();
        BoundedComponent.DONOTHING top = box(3, 40);
        stack.add(top);
        stack.onResizeExpandDown(top, 40).atLeast(9);
        stack.resize(new Dimension.Simple(50, 40));
        assertEquals("40% of 50", 20, top.getHeight());
        stack.resize(new Dimension.Simple(12, 40));
        assertEquals("40% of 12 is 4: at least 9", 9, top.getHeight());
    }

    public void testAHeightRuleAndAWidthRuleSitTogether() {
        Composite panel = new Composite(new Dimension.Simple(10, 10));
        BoundedComponent.DONOTHING pane = box(3, 3);
        panel.add(pane);
        panel.onResizeExpandRight(pane);
        panel.onResizeExpandDown(pane, 50);
        panel.resize(new Dimension.Simple(40, 80));
        assertEquals("the width rule", 80, pane.getWidth());
        assertEquals("the height rule", 20, pane.getHeight());

        panel.onResizeExpandDown(pane, 25);                   // the same direction: replaces the height rule
        panel.resize(new Dimension.Simple(40, 60));
        assertEquals(10, pane.getHeight());
        assertEquals(60, pane.getWidth());
    }

    public void testTheRulesRunBeforeTheFirstDraw() {
        Composite panel = new Composite(new Dimension.Simple(10, 30));
        BoundedComponent.DONOTHING pane = box(1, 1);
        panel.add(pane);
        panel.onResizeExpandDownAndRight(pane);
        assertEquals("not yet", 1, pane.getWidth());
        panel.getSegmentsBuffer();                             // draws
        assertEquals(10, pane.getHeight());
        assertEquals(30, pane.getWidth());
    }

    // a screen of 20 rows: a title, the steps, a fold (closed: 3 rows), the log that fills, a status line
    private static class Screen {
        final VerticalPanel stack = new VerticalPanel();
        final BoundedComponent.DONOTHING log = box(3, 40), status = box(1, 40);
        final mizzen.components.CollapsiblePanel fold;

        Screen(int foldRows) {
            this(foldRows, false);
        }

        Screen(int foldRows, boolean squeezeToFit) {
            fold = new mizzen.components.CollapsiblePanel("Output", new VerticalPanel().add(box(foldRows, 38)));   // a panel: released with resize(null)
            stack.add(box(1, 40));
            stack.add(box(5, 40));
            stack.add(fold);
            stack.add(log);
            stack.add(status);
            CanResize.ExpandOnResize fill = stack.onResizeExpandDown(log);
            if (squeezeToFit) {
                fill.squeezeToFit();
            }
            stack.resize(new Dimension.Simple(20, 40));
        }

        int statusRow() {
            return stack.getPositionRelativeToParent(status).getRow();
        }

        int rowsUsed() {
            int rows = 0;
            for (mizzen.components.Component<?> c : stack.getAddedChildren()) {
                rows += c.getHeight();
            }
            return rows;
        }
    }

    /** a sibling of the fill that grows by itself (a fold opening) takes its rows from the fill, and gives them back */
    public void testAGrowingSiblingTakesItsRowsFromTheFill() {
        Screen screen = new Screen(6);
        assertEquals(10, screen.log.getHeight());
        screen.fold.setOpen(true);
        assertEquals("the fold's 6 rows from the log", 4, screen.log.getHeight());
        assertEquals("the screen is still 20 rows", 20, screen.rowsUsed());
        screen.fold.setOpen(false);
        assertEquals("given back", 10, screen.log.getHeight());
    }

    /** a sibling that grows by more than the fill has: once it shrinks again, the fill has all its rows back */
    public void testRowsComeBackAfterASiblingGrewPastTheFill() {
        Screen screen = new Screen(15);
        screen.fold.setOpen(true);
        assertEquals(0, screen.log.getHeight());
        screen.fold.setOpen(false);
        assertEquals("all 10 back", 10, screen.log.getHeight());
        assertEquals(20, screen.rowsUsed());
    }

    /** an empty child (0 rows in a stack, 0 columns in a row) takes no room: the next one goes where it is */
    public void testAnEmptyChildTakesNoRoom() {
        VerticalPanel stack = new VerticalPanel();
        BoundedComponent.DONOTHING top = box(2, 10), empty = box(0, 10), below = box(1, 10);
        stack.add(top);
        stack.add(empty);
        stack.add(below);
        assertEquals("right under the top", 2, stack.getPositionRelativeToParent(below).getRow());
        assertEquals(3, stack.getHeight());

        HorizontalPanel row = new HorizontalPanel(Colors.DEFAULT_COLOR, 1);
        BoundedComponent.DONOTHING left = box(1, 5), narrow = box(1, 0), right = box(1, 5);
        row.add(left);
        row.add(narrow);
        row.add(right);
        assertEquals("the empty one's gap only: 5 + 1, then 1", 7, row.getPositionRelativeToParent(right).getCol());
    }

    /** an empty text is a blank line: one row in a stack; in a row, no columns */
    public void testABlankLineIsALine() {
        VerticalPanel stack = new VerticalPanel();
        mizzen.components.TextComponent first = new mizzen.components.TextComponent("first");
        mizzen.components.TextComponent blank = new mizzen.components.TextComponent("");
        mizzen.components.TextComponent second = new mizzen.components.TextComponent("second");
        stack.add(first);
        stack.add(blank);
        stack.add(second);
        assertEquals("1x0", blank.getHeight() + "x" + blank.getWidth());
        assertEquals("a blank row between", 2, stack.getPositionRelativeToParent(second).getRow());
        assertEquals(3, stack.getHeight());
    }

    /** without squeezeToFit, a sibling that grows past the room left pushes the last rows out (the panel clips them) */
    public void testWithoutSqueezeToFitTheStackGoesPastItsSize() {
        Screen screen = new Screen(15);
        screen.fold.setOpen(true);
        assertEquals("1 + 5 + 18 (15, the title, the frame) + 0 + 1", 25, screen.rowsUsed());
    }

    /** with squeezeToFit, the sibling that grew gets only the rows left: the status line stays on the screen */
    public void testSqueezeToFitGivesTheGrownSiblingOnlyTheRowsLeft() {
        Screen screen = new Screen(15, true);
        screen.fold.setOpen(true);
        assertEquals("the log at its least", 0, screen.log.getHeight());
        assertEquals("the fold: 20 - 1 - 5 - 1", 13, screen.fold.getHeight());
        assertEquals(20, screen.rowsUsed());
        assertEquals("the last row", 19, screen.statusRow());
    }

    /** a squeezed sibling goes back to its own size when it shrinks: closed, the fold has 3 rows, the log the rest */
    public void testASqueezedSiblingIsReleasedWhenItShrinks() {
        Screen screen = new Screen(15, true);
        screen.fold.setOpen(true);
        screen.fold.setOpen(false);
        assertEquals(3, screen.fold.getHeight());
        assertEquals(10, screen.log.getHeight());
        assertEquals(20, screen.rowsUsed());
        screen.fold.setOpen(true);
        assertEquals("squeezed again", 13, screen.fold.getHeight());
        assertEquals(19, screen.statusRow());
    }

    /** a sibling released as it closes opens at its own size next time: the screen grew meanwhile, so it all fits */
    public void testAReleasedSiblingOpensAtItsOwnSize() {
        Screen screen = new Screen(15, true);
        screen.fold.setOpen(true);
        screen.fold.setOpen(false);
        screen.stack.resize(new Dimension.Simple(30, 40));
        screen.fold.setOpen(true);
        assertEquals("its own 18 rows, not the 13 it was squeezed to", 18, screen.fold.getHeight());
        assertEquals("30 - 1 - 5 - 18 - 1", 5, screen.log.getHeight());
    }

    /** a sibling that grows within the room the fill has is not squeezed: the fill gives the rows, as without it */
    public void testSqueezeToFitLeavesASiblingThatFits() {
        Screen screen = new Screen(6, true);
        screen.fold.setOpen(true);
        assertEquals("the fold its own 9 rows", 9, screen.fold.getHeight());
        assertEquals(4, screen.log.getHeight());
    }

    /** so far only for a panel's onResizeExpandDown without a percent */
    public void testSqueezeToFitOnAPercentRuleThrows() {
        VerticalPanel stack = new VerticalPanel();
        BoundedComponent.DONOTHING top = box(3, 10);
        stack.add(top);
        try {
            stack.onResizeExpandDown(top, 40).squeezeToFit();
            fail("a percent rule can't squeeze yet");
        } catch (UnsupportedOperationException expected) {
        }
    }

    /** resized to exactly its natural size, a panel is fixed at it all the same: a child growing later is clipped, not grown into */
    public void testResizedToItsOwnSizeAPanelIsFixedAtIt() {
        VerticalPanel stack = new VerticalPanel();
        BoundedComponent.DONOTHING top = box(3, 20), grows = box(2, 20);
        stack.add(top);
        stack.add(grows);
        stack.resize(new Dimension.Simple(5, 20));              // its natural size: 3 + 2
        grows.resize(new Dimension.Simple(6, 20));
        assertEquals("fixed at 5", 5, stack.getHeight());
    }
}

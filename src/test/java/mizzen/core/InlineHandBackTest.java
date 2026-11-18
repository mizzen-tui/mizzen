package mizzen.core;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

import junit.framework.TestCase;
import mizzen.geom.position.Position;

/**
 * An inline app hands the terminal back below its canvas, with the cursor showing - even when an input had focus
 * (its cursor in the form) or a hide was pending. The shell then goes on under what the app drew.
 */
public class InlineHandBackTest extends TestCase {

    private ByteArrayOutputStream out;
    private TerminalScreen screen;
    private Canvas canvas;

    @Override
    protected void setUp() throws Exception {
        out = new ByteArrayOutputStream();
        screen = new TerminalScreen();
        screen.setPrintStream(new PrintStream(out, true, "UTF-8"));
        canvas = new Canvas(screen);
        canvas.setSize(3, 40);
        canvas.t(0, 0, "Name:     David").t(1, 0, "Password: ****").t(2, 0, "[ OK ]");
        canvas.refresh();
    }

    // what the hand-back writes: the last frame, then the line under it for the shell
    private String handBack() {
        out.reset();
        screen.getScreenMode().handBackTerminal(canvas);
        return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String afterLastRow(String written) {
        return written.substring(written.lastIndexOf("[ OK ]") + "[ OK ]".length());
    }

    /** a focused password field: its cursor (row 1, col 14) must not pull the shell back into the form */
    public void testAFocusedInputsCursorStaysInTheForm() {
        canvas.showCursorAt(new Position.Simple(1, 14));
        canvas.refresh();
        String tail = afterLastRow(handBack());
        assertFalse("no move back up into the form: " + printable(tail), movesUp(tail));
        assertFalse("the cursor is not hidden: " + printable(tail), tail.contains("\u001b[?25l"));
    }

    /** a cursor request not yet drawn: the hand-back must not act on it either (its first step hides the cursor) */
    public void testAPendingCursorRequestIsNotActedOn() {
        canvas.showCursorAt(new Position.Simple(1, 14));
        String written = handBack();
        assertFalse("not hidden after the terminal was reset: " + printable(written), written.contains("\u001b[?25l"));
        assertFalse("no move back up into the form: " + printable(written), movesUp(afterLastRow(written)));
    }

    private static boolean movesUp(String s) {
        return java.util.regex.Pattern.compile("\u001b\\[\\d*A").matcher(s).find();
    }

    private static String printable(String s) {
        return s.replace("\u001b", "ESC");
    }
}

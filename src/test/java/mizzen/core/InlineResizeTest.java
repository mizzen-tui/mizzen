package mizzen.core;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * An inline screen after the terminal is resized. When the width changes, the terminal may re-wrap the lines on it,
 * so counting lines back no longer finds the canvas: the visible screen is cleared (not the scrollback) and the canvas
 * starts again at the terminal's top row. A change of height alone re-wraps nothing: the canvas stays where it is.
 */
public class InlineResizeTest extends TestCase {

    private ByteArrayOutputStream out;
    private TerminalScreen screen;
    private Canvas canvas;

    private boolean controlCodesWereEnabled;

    // Every TerminalScreen shares one control-code setting (ControlCodeContext.DEFAULT), and a test that switches the
    // codes off (CanvasForTesting) switches them off for every screen after it. This test reads the codes, so it
    // switches them on for itself and puts the setting back after.
    @Override
    protected void setUp() throws Exception {
        out = new ByteArrayOutputStream();
        screen = new TerminalScreen();
        controlCodesWereEnabled = screen.isControlCodesEnabled();
        screen.setControlCodesEnabled(true);
        screen.setPrintStream(new PrintStream(out, true, "UTF-8"));
        canvas = new Canvas(screen);
        canvas.setSize(3, 40);
        canvas.t(0, 0, "first row").t(1, 0, "second row").t(2, 0, "third row");
        screen.getScreenMode().takeOverTerminal(canvas);        // the first paint, below the prompt
        canvas.refresh();
    }

    @Override
    protected void tearDown() {
        screen.setControlCodesEnabled(controlCodesWereEnabled);
    }

    /** Returns what the screen wrote since the last call. */
    private String written() {
        screen.refresh();
        String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
        out.reset();
        return text;
    }

    public void testANewWidthClearsTheVisibleScreenAndStartsAtTheTop() {
        written();
        screen.getScreenMode().afterResize(true);
        String cleared = written();
        assertTrue("cursor to the top-left, in: " + printable(cleared), cleared.contains("\u001b[H"));
        assertTrue("the visible screen cleared", cleared.contains("\u001b[2J"));
        assertFalse("the scrollback kept", cleared.contains("\u001b[3J"));

        canvas.t(0, 0, "first row again");
        canvas.refresh();
        String frame = written();
        String beforeTheFirstRow = frame.substring(0, frame.indexOf("first row again"));
        assertFalse("drawn from the top: no counting back up first", Pattern.compile("\u001b\\[\\d*A").matcher(beforeTheFirstRow).find());
    }

    public void testANewHeightAloneLeavesTheScreenWhereItIs() {
        written();
        screen.getScreenMode().afterResize(false);
        assertEquals("nothing written", "", written().replace("\u001b[?25l", ""));
    }

    /** Returns text with ESC written as \\e, so a failure message shows the control codes. */
    private static String printable(String text) {
        return text.replace("\u001b", "\\e");
    }
}

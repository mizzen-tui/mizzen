package mizzen.events.keyboard;

import java.util.ArrayList;
import java.util.List;

import mizzen.events.EventBus;
import mizzen.events.TerminalEvent;
import junit.framework.TestCase;

/**
 * The keys that come out of the bytes each terminal sends, as both parsers read them (the default one and the SGR
 * one), one read at a time: the key's name, whether it says Alt and Ctrl, and that a named key is the one defined in
 * Keys (so == finds it). The bytes are what xterm, VS Code and PuTTY were seen to send.
 */
public class KeysFromTerminalsTest extends TestCase {

    /**
     * Returns the keys the parser raises for bytes given as one read, each as its name with " alt" and " ctrl" after
     * it when it says so: "ALT-Left alt", "CTRL-A ctrl".
     */
    private static List<String> keysFrom(InputBytesEventParserInterface parser, int... bytes) {
        List<String> keys = new ArrayList<String>();
        EventBus bus = new EventBus.STUBBED() {
            @Override
            public EventBus raiseEvent(TerminalEvent<?> te) {
                if (te instanceof KeyEvent) {
                    KeyStroke key = ((KeyEvent) te).getKeyStroke();
                    keys.add(key.getName() + (key.isAltKey() ? " alt" : "") + (key.isCtrlKey() ? " ctrl" : ""));
                }
                return this;
            }
        };
        byte[] buffer = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            buffer[i] = (byte) bytes[i];
        }
        parser.parseInput(buffer, bytes.length, bus);
        return keys;
    }

    /** Checks that both parsers give expected (names as keysFrom writes them) for bytes. */
    private static void assertKeys(String what, int[] bytes, String... expected) {
        List<String> wanted = java.util.Arrays.asList(expected);
        assertEquals(what + ", default parser", wanted, keysFrom(new InputBytesEventParser(), bytes));
        assertEquals(what + ", SGR parser", wanted, keysFrom(new SGRInputBytesEventParser(), bytes));
    }

    public void testArrowsPlainAndWithCtrl() {
        assertKeys("Left", new int[] {27, 91, 68}, "Left");
        assertKeys("Ctrl-Left, xterm and VS Code", new int[] {27, 91, 49, 59, 53, 68}, "CTRL-Left ctrl");
        assertKeys("Ctrl-Right, xterm and VS Code (and VS Code's Alt-Right)", new int[] {27, 91, 49, 59, 53, 67}, "CTRL-Right ctrl");
    }

    public void testAltArrowsFromXterm() {
        assertKeys("Alt-Left", new int[] {27, 91, 49, 59, 51, 68}, "ALT-Left alt");
        assertKeys("Alt-Right", new int[] {27, 91, 49, 59, 51, 67}, "ALT-Right alt");
        assertKeys("Alt-Up", new int[] {27, 91, 49, 59, 51, 65}, "ALT-Up alt");
        assertKeys("Alt-Down", new int[] {27, 91, 49, 59, 51, 66}, "ALT-Down alt");
    }

    public void testAltArrowsFromPuttyAreNotEscapeThenTheArrow() {
        assertKeys("Alt-Left", new int[] {27, 27, 91, 68}, "ALT-Left alt");
        assertKeys("Alt-Right", new int[] {27, 27, 91, 67}, "ALT-Right alt");
        assertKeys("Alt-Left, application cursor mode", new int[] {27, 27, 79, 68}, "ALT-Left alt");
    }

    public void testAltWithALetterADigitEnterAndTab() {
        assertKeys("Alt-x", new int[] {27, 'x'}, "ALT-x alt");
        assertKeys("Alt-X", new int[] {27, 'X'}, "ALT-X alt");
        assertKeys("Alt-1: was Escape, then 1", new int[] {27, '1'}, "ALT-1 alt");
        assertKeys("Alt-Enter: was Escape, then Enter", new int[] {27, 13}, "ALT-ENTER alt");
        assertKeys("Alt-Tab", new int[] {27, 9}, "ALT-TAB alt");
    }

    public void testEscapePressedTwiceInOneReadStaysTwoEscapes() {
        assertKeys("Esc Esc", new int[] {27, 27}, "ESC", "ESC");
    }

    public void testCtrlLettersAndKeysAfterEachOther() {
        assertKeys("Ctrl-A", new int[] {1}, "CTRL-A ctrl");
        assertKeys("Left then x", new int[] {27, 91, 68, 'x'}, "Left", "x");
        assertKeys("Shift-Tab", new int[] {27, 91, 90}, "SHIFT-TAB");
    }

    public void testANamedKeyIsTheOneDefinedInKeys() {
        KeyStroke[] found = new KeyStroke[1];
        EventBus bus = new EventBus.STUBBED() {
            @Override
            public EventBus raiseEvent(TerminalEvent<?> te) {
                found[0] = ((KeyEvent) te).getKeyStroke();
                return this;
            }
        };
        new InputBytesEventParser().parseInput(new byte[] {27, 27, 91, 68}, 4, bus);
        assertSame(Keys.ALT_LEFT_KEYSTROKE, found[0]);
    }
}

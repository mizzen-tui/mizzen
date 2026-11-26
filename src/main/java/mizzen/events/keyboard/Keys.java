package mizzen.events.keyboard;

import java.util.Comparator;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;

import mizzen.events.TerminalEvent;

/**
 * Encapsulates common keyboard keys
 */
public class Keys {

    public static char ESC = 27;

    static Comparator<KeySequence> keySequenceComparator = new Comparator<KeySequence>() {
        @Override
        public int compare(KeySequence a1, KeySequence a2) {
            int len = Math.min(a1.getLength(), a2.getLength());
            for (int i = 0; i < len; i++) {
                int cmp = Integer.compare(a1.keys[i], a2.keys[i]);
                if (cmp != 0)
                    return cmp;
            }
            // at this point all elements equal so
            return Integer.compare(a1.getLength(), a2.getLength());
        }
    };

    private static class KeySetEntry {
        KeyStroke keyStroke;
        KeySequence keys;
        
        public KeySetEntry(KeyStroke keyStroke, KeySequence keys) {
            super();
            this.keyStroke = keyStroke;
            this.keys = keys;
        }
        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + ((keyStroke == null) ? 0 : keyStroke.hashCode());
            result = prime * result + ((keys == null) ? 0 : keys.hashCode());
            return result;
        }
        @Override
        public boolean equals(Object obj) {
            if (this == obj)
                return true;
            if (obj == null)
                return false;
            if (getClass() != obj.getClass())
                return false;
            KeySetEntry other = (KeySetEntry) obj;
            if (keyStroke == null) {
                if (other.keyStroke != null)
                    return false;
            } else if (!keyStroke.equals(other.keyStroke))
                return false;
            if (keys == null) {
                if (other.keys != null)
                    return false;
            } else if (!keys.equals(other.keys))
                return false;
            return true;
        }
        
    }


    static Comparator<KeySetEntry>    KeySetEntryComparator = new Comparator<KeySetEntry>() {
        @Override
        public int compare(KeySetEntry ks1, KeySetEntry ks2) {
            return keySequenceComparator.compare(ks1.keys, ks2.keys);
        }
    };

    
    public static TreeSet<KeySetEntry> keystrokesSet       = new TreeSet<KeySetEntry>(KeySetEntryComparator);

    // (int[] keys, String name)
    public static KeyStroke storeNewKeyStroke(KeyStroke ks) {
        
        KeySequence[] keySequences = ks.getKeys();
        for (int i = 0; i < keySequences.length; i++) {
            keystrokesSet.add(new KeySetEntry(ks,keySequences[i]));
        }

        return ks;
    }

    /**
     * Makes a named key, stores it so the parser can find it, and returns it. keys holds every byte sequence a
     * terminal is known to send for the key, found by watching what each terminal sends (xterm and PuTTY send
     * different bytes for the same key; KeyInputEventsProducerTest shows them). alt and ctrl say which modifiers the
     * key carries: what its isAltKey() and isCtrlKey() return.
     * <p/>
     * A byte sequence already stored for another key is not stored again: the parser goes on finding the key that was
     * stored first under those bytes.
     * <pre>
     *     createAndStoreNewKeyStroke(new int[][] {{27,91,49,59,51,68}, {27,27,91,68}}, "ALT-Left", true, false);
     * </pre>
     */
    public static KeyStroke createAndStoreNewKeyStroke(int[][] keys, String name, boolean alt, boolean ctrl) {
        KeyStroke ks = new KeyStroke(keys, name);
        ks.altPressed = alt;
        ks.setCtrl(ctrl);
        storeNewKeyStroke(ks);
        return ks;
    }

    /**
     * Makes a named key with no Ctrl, stores it so the parser can find it, and returns it; see
     * createAndStoreNewKeyStroke(keys, name, alt, ctrl).
     */
    public static KeyStroke createAndStoreNewKeyStroke(int[][] keys, String name, boolean alt) {
        return createAndStoreNewKeyStroke(keys, name, alt, false);
    }

    public static KeyStroke createAndStoreNewKeyStroke(int[] keys, String name, boolean alt) {
        return createAndStoreNewKeyStroke(new int[][] {keys}, name, alt);
    }

    public static KeyStroke createAndStoreNewKeyStroke(int[][] keys, String name) {
        return createAndStoreNewKeyStroke(keys, name, false);
    }

    public static KeyStroke createAndStoreNewKeyStroke(int[] keys, String name) {
        return createAndStoreNewKeyStroke(keys, name, false);
    }


    
    private static KeyStroke createAndStoreNewKeyStroke(int key, String name, boolean alt) {
        return createAndStoreNewKeyStroke(new int[] { key }, name, alt);
    }

    private static KeyStroke createAndStoreNewKeyStroke(int key, String name) {
        return createAndStoreNewKeyStroke(new int[] { key }, name);
    }

    // define some commonly known keys

    public static final KeyStroke F1_KEYSTROKE        = createAndStoreNewKeyStroke(new int[][] {{ 27, 79, 80 },{27,91,91,65}}, "F1");
    public static final KeyStroke F2_KEYSTROKE        = createAndStoreNewKeyStroke(new int[][] {{ 27, 79, 81 },{27,91,91,66}}, "F2");
    public static final KeyStroke F3_KEYSTROKE        = createAndStoreNewKeyStroke(new int[][] {{ 27, 79, 82 },{27,91,91,67}}, "F3");
    public static final KeyStroke F4_KEYSTROKE        = createAndStoreNewKeyStroke(new int[][] {{ 27, 79, 83 },{27,91,91,68}}, "F4");

    public static final KeyStroke F5_KEYSTROKE        = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 49, 53, 126 },{27,91,91,69}}, "F5");
    public static final KeyStroke F6_KEYSTROKE        = createAndStoreNewKeyStroke(new int[] { 27, 91, 49, 55, 126 }, "F6");
    public static final KeyStroke F7_KEYSTROKE        = createAndStoreNewKeyStroke(new int[] { 27, 91, 49, 56, 126 }, "F7");
    public static final KeyStroke F8_KEYSTROKE        = createAndStoreNewKeyStroke(new int[] { 27, 91, 49, 57, 126 }, "F8");

    public static final KeyStroke F9_KEYSTROKE        = createAndStoreNewKeyStroke(new int[] { 27, 91, 50, 48, 126 }, "F9");
    public static final KeyStroke F10_KEYSTROKE       = createAndStoreNewKeyStroke(new int[] { 27, 91, 50, 49, 126 }, "F10");
    public static final KeyStroke F11_KEYSTROKE       = createAndStoreNewKeyStroke(new int[] { 27, 91, 50, 51, 126 }, "F11");
    public static final KeyStroke F12_KEYSTROKE       = createAndStoreNewKeyStroke(new int[] { 27, 91, 50, 52, 126 }, "F12");

    public static final KeyStroke UP_KEYSTROKE        = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 65 },{ 27, 79, 65 }}, "Up");
    public static final KeyStroke DOWN_KEYSTROKE      = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 66 },{ 27, 79, 66 }}, "Down");
    public static final KeyStroke LEFT_KEYSTROKE      = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 68 },{ 27, 79, 68 }}, "Left");
    public static final KeyStroke RIGHT_KEYSTROKE     = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 67 },{ 27, 79, 67 }}, "Right");

    // Ctrl or Alt with an arrow. xterm and VS Code send the modifier inside the sequence: ESC [ 1 ; 5 D is Ctrl-Left,
    // ESC [ 1 ; 3 D is Alt-Left. PuTTY sends ESC and then the arrow's own bytes, in either of its cursor modes (ESC [ D
    // or ESC O D). VS Code sends the Ctrl-Right bytes when Alt-Right is pressed, so in VS Code the two are one key.
    public static final KeyStroke CTRL_LEFT_KEYSTROKE = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 49, 59, 53, 68 }}, "CTRL-Left", false, true);
    public static final KeyStroke CTRL_RIGHT_KEYSTROKE= createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 49, 59, 53, 67 }}, "CTRL-Right", false, true);

    public static final KeyStroke ALT_LEFT_KEYSTROKE  = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 49, 59, 51, 68 }, { 27, 27, 91, 68 }, { 27, 27, 79, 68 }}, "ALT-Left", true, false);
    public static final KeyStroke ALT_RIGHT_KEYSTROKE = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 49, 59, 51, 67 }, { 27, 27, 91, 67 }, { 27, 27, 79, 67 }}, "ALT-Right", true, false);
    public static final KeyStroke ALT_UP_KEYSTROKE    = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 49, 59, 51, 65 }, { 27, 27, 91, 65 }, { 27, 27, 79, 65 }}, "ALT-Up", true, false);
    public static final KeyStroke ALT_DOWN_KEYSTROKE  = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 49, 59, 51, 66 }, { 27, 27, 91, 66 }, { 27, 27, 79, 66 }}, "ALT-Down", true, false);
    
    public static final KeyStroke PGUP_KEYSTROKE      = createAndStoreNewKeyStroke(new int[] { 27, 91, 53, 126 }, "PgUp");
    public static final KeyStroke PGDN_KEYSTROKE      = createAndStoreNewKeyStroke(new int[] { 27, 91, 54, 126 }, "PgDn");

    public static final KeyStroke HOME_KEYSTROKE      = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 72 },{27, 91, 49, 126}}, "Home");
    public static final KeyStroke END_KEYSTROKE       = createAndStoreNewKeyStroke(new int[][] {{ 27, 91, 70 },{27, 91, 52, 126}}, "End");

    public static final KeyStroke INSERT_KEYSTROKE    = createAndStoreNewKeyStroke(new int[] { 27, 91, 50, 126 }, "Insert");
    public static final KeyStroke DELETE_KEYSTROKE    = createAndStoreNewKeyStroke(new int[] { 27, 91, 51, 126 }, "Delete");

    public static final KeyStroke BACKSPACE_KEYSTROKE = createAndStoreNewKeyStroke(127, "Backspace");

    public static final KeyStroke ESC_KEYSTROKE       = createAndStoreNewKeyStroke(ESC, "ESC");
    public static final KeyStroke ENTER_KEYSTROKE     = createAndStoreNewKeyStroke(13, "ENTER");
    public static final KeyStroke TAB_KEYSTROKE       = createAndStoreNewKeyStroke('\t', "TAB");

    public static final KeyStroke SHIFT_TAB_KEYSTROKE = createAndStoreNewKeyStroke(new int[] { 27, 91, 90 }, "SHIFT-TAB");

    // ALT_ESC_KEYSTROKE is never found by the parser. Alt-Esc sends ESC ESC, the same bytes as Escape pressed twice in
    // quick succession, and those stay two Escapes (see getKeyStrokeFromChars). It keeps its old definition, for code
    // that names it.
    public static final KeyStroke ALT_ESC_KEYSTROKE   = createAndStoreNewKeyStroke(ESC, "ALT-ESC", true);
    // Alt-Enter and Alt-Tab are ESC and then Enter or Tab. Until 2026-11 they were defined with the plain keys' bytes
    // (13 and 9); the plain keys were stored first under those bytes, so these two could never be found.
    public static final KeyStroke ALT_ENTER_KEYSTROKE = createAndStoreNewKeyStroke(new int[][] {{ 27, 13 }}, "ALT-ENTER", true);
    public static final KeyStroke ALT_TAB_KEYSTROKE   = createAndStoreNewKeyStroke(new int[][] {{ 27, '\t' }}, "ALT-TAB", true);

    public static final KeyStroke SPACE_KEYSTROKE     = createAndStoreNewKeyStroke(' ', "SPACE");
    

    public static final KeyStroke CTRL_A_KEYSTROKE    = controlCharKeyStrokeAndStore(1);
    public static final KeyStroke CTRL_B_KEYSTROKE    = controlCharKeyStrokeAndStore(2);
    public static final KeyStroke CTRL_C_KEYSTROKE    = controlCharKeyStrokeAndStore(3);
    public static final KeyStroke CTRL_D_KEYSTROKE    = controlCharKeyStrokeAndStore(4);
    public static final KeyStroke CTRL_E_KEYSTROKE    = controlCharKeyStrokeAndStore(5);
    public static final KeyStroke CTRL_F_KEYSTROKE    = controlCharKeyStrokeAndStore(6);
    public static final KeyStroke CTRL_G_KEYSTROKE    = controlCharKeyStrokeAndStore(7);
    public static final KeyStroke CTRL_H_KEYSTROKE    = controlCharKeyStrokeAndStore(8);
    public static final KeyStroke CTRL_I_KEYSTROKE    = controlCharKeyStrokeAndStore(9);
    public static final KeyStroke CTRL_J_KEYSTROKE    = controlCharKeyStrokeAndStore(10);
    public static final KeyStroke CTRL_K_KEYSTROKE    = controlCharKeyStrokeAndStore(11);
    public static final KeyStroke CTRL_L_KEYSTROKE    = controlCharKeyStrokeAndStore(12);
    public static final KeyStroke CTRL_M_KEYSTROKE    = ENTER_KEYSTROKE;  // controlCharKeyStrokeAndStore(13);
    public static final KeyStroke CTRL_N_KEYSTROKE    = controlCharKeyStrokeAndStore(14);
    public static final KeyStroke CTRL_O_KEYSTROKE    = controlCharKeyStrokeAndStore(15);
    public static final KeyStroke CTRL_P_KEYSTROKE    = controlCharKeyStrokeAndStore(16);
    public static final KeyStroke CTRL_Q_KEYSTROKE    = controlCharKeyStrokeAndStore(17);
    public static final KeyStroke CTRL_R_KEYSTROKE    = controlCharKeyStrokeAndStore(18);
    public static final KeyStroke CTRL_S_KEYSTROKE    = controlCharKeyStrokeAndStore(19);
    public static final KeyStroke CTRL_T_KEYSTROKE    = controlCharKeyStrokeAndStore(20);
    public static final KeyStroke CTRL_U_KEYSTROKE    = controlCharKeyStrokeAndStore(21);
    public static final KeyStroke CTRL_V_KEYSTROKE    = controlCharKeyStrokeAndStore(22);
    public static final KeyStroke CTRL_W_KEYSTROKE    = controlCharKeyStrokeAndStore(23);
    public static final KeyStroke CTRL_X_KEYSTROKE    = controlCharKeyStrokeAndStore(24);
    public static final KeyStroke CTRL_Y_KEYSTROKE    = controlCharKeyStrokeAndStore(25);
    public static final KeyStroke CTRL_Z_KEYSTROKE    = controlCharKeyStrokeAndStore(26);

    // IS_KeyStroke.test(evt,ESC_KEYSTROKE)
    public static BiPredicate<TerminalEvent<?>, KeyStroke> IS_KeyStroke = new BiPredicate<TerminalEvent<?>, KeyStroke>() {

        @Override
        public boolean test(TerminalEvent<?> te, KeyStroke keyStroke) {
            if (!(te instanceof KeyEvent)) {
                return false;
            }
            KeyEvent ke = (KeyEvent) te;
            boolean result = ke.isKeyStroke(keyStroke);
            return result;
        }
    };

    public static class IsKeyStrokeEventPredicate implements Predicate<TerminalEvent<?>> {

        private KeyStroke keyStroke;

        public IsKeyStrokeEventPredicate(KeyStroke keyStroke) {
            this.keyStroke.equals(keyStroke);
        }

        @Override
        public boolean test(TerminalEvent<?> te) {
            return IS_KeyStroke.test(te, keyStroke);
        }
    }

    public static KeyStroke controlCharKeyStroke(final int i) {
        return KeyStroke.CTRL_keyStroke(i);
    }

    public static KeyStroke controlCharKeyStrokeAndStore(int key) {
        KeyStroke ks = controlCharKeyStroke(key);
        storeNewKeyStroke(ks);
        return ks;
    }

    /**
     * Returns the key event for a control character read from the terminal. ch is the byte: 1 for Ctrl-A, 13 for
     * Enter, 27 for Escape. alt says the byte came straight after an ESC, which is how a terminal says Alt was held
     * with it, so ESC then 1 arrives as Ctrl-A with Alt. (Before 2026-11 alt was ignored, and Alt with a control key
     * arrived as the control key alone.)
     */
    public static KeyEvent controlChar(final Object inputSource, final char ch, final boolean alt) {
        KeyStroke ks = controlCharKeyStroke(ch);               // made new on each call, so the stored keys are untouched
        ks.altPressed = alt;
        return new KeyEvent(inputSource, ks);
    }

    public static KeyEvent normalKeyEvent(final Object inputSource, char ch) {
        return new KeyEvent(inputSource, new KeyStroke(ch, "" + ch));
    }

    public static class KeyStrokeFindResult {
        public KeyStrokeFindResult(KeyStroke foundKeyStroke, byte[] remainingBuffer) {
            super();
            this.foundKeyStroke = foundKeyStroke;
            this.remainingBuffer = remainingBuffer;
        }

        public KeyStroke foundKeyStroke = null;
        public byte[]    remainingBuffer;

    }

    /**
     * Finds the named key (one defined in this class, such as F1, Left or CTRL-Left) that the bytes read from the
     * terminal start with, and returns it with the bytes left after it.
     * <p/>
     * buffer holds the bytes of one read from the terminal at its start; readIn says how many. Bytes after readIn are
     * left over from earlier reads, and are ignored.
     * <p/>
     * The result holds the key found and a copy of the bytes after it, for the caller to parse next. When the bytes
     * don't start with a named key, the key is null and the copy holds all readIn bytes, unread: the parser then reads
     * them itself (a typed letter, an Alt key, a mouse report).
     * <p/>
     * When the bytes are an ESC followed by more bytes, they are not the Escape key followed by something else. They
     * are a single key: Alt with a key (ESC 1 is Alt-1), or a named key that starts with ESC (ESC ESC [ D is PuTTY's
     * Alt-Left). Without that rule this method returned Escape for them, because ESC is the closest named key in the
     * sorted set, and the app saw Escape (most examples quit) and then the rest. The one exception is ESC ESC and
     * nothing after it: those stay two presses of the Escape key, as before.
     * <pre>
     *     bytes 27 91 68 (Left), readIn 3          -&gt;  Left, no bytes left
     *     bytes 27 91 68 120 (Left, then x)        -&gt;  Left, bytes 120 left
     *     bytes 27 49 (Alt-1)                      -&gt;  null, bytes 27 49 left for the parser (it gives ALT-1)
     *     bytes 27 27 (Esc pressed twice)          -&gt;  Escape, bytes 27 left (the next call gives Escape again)
     * </pre>
     */
    public static KeyStrokeFindResult getKeyStrokeFromChars(byte[] buffer, int readIn) {
        int keysBuffer[] = new int[readIn];
        for (int i = 0; i < readIn; i++) {
            keysBuffer[i] = buffer[i] & 0xff;
        }

        if (readIn == 2 && keysBuffer[0] == ESC && keysBuffer[1] == ESC) {
            // Escape pressed twice, read together: the first Escape now, the second left for the next call. Checked
            // here, by itself, because the nearest key in the sorted set below ESC ESC is not ESC (ALT-ENTER, ESC 13,
            // sorts between them).
            return new KeyStrokeFindResult(ESC_KEYSTROKE, new byte[] { (byte) ESC });
        }

        KeySequence keys = new KeySequence(keysBuffer);
        
        KeySetEntry foundKeySequenceEntry = keystrokesSet.floor(new KeySetEntry(null, keys));

        Supplier<KeyStrokeFindResult> makeNullResult = new Supplier<KeyStrokeFindResult>() {
            @Override
            public KeyStrokeFindResult get() {
                byte newBuf[] = new byte[readIn];
                System.arraycopy(buffer, 0, newBuf, 0, readIn);
                return new KeyStrokeFindResult(null, newBuf);
            }
        };

        if (foundKeySequenceEntry == null) {
            return makeNullResult.get();
        }

        KeyStroke foundKeyStroke = foundKeySequenceEntry.keyStroke;
        
        // something found - but does it match any of the keySequences associated with the found KeyStroke ?
        KeySequence[] keySequences = foundKeyStroke.getKeys();
        KeySequence foundMatchingKeySequence = null;
        for (int i = 0; i < keySequences.length; i++) {
            if (keys.startsWith( keySequences[i] )) {
                foundMatchingKeySequence = keySequences[i];
                break;
            }
        }
        
        if (foundMatchingKeySequence == null) {
            return makeNullResult.get();
        }

        if (foundMatchingKeySequence.getLength() == 1 && keysBuffer[0] == ESC && readIn > 1) {
            return makeNullResult.get();                       // one key that starts with ESC: the parser reads it
        }

        int newLen = readIn - foundMatchingKeySequence.getLength();
        if (newLen < 0) {
            return makeNullResult.get();
        }
        byte newBuf[] = new byte[readIn - foundMatchingKeySequence.getLength()];
        System.arraycopy(buffer, foundMatchingKeySequence.getLength(), newBuf, 0, newBuf.length);
        return new KeyStrokeFindResult(foundKeyStroke, newBuf);
    }

}

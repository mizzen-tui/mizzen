package mizzen.events.keyboard;

import mizzen.controlcodes.ControlCode;
import mizzen.core.TerminalScreen;

/**
 * Makes the parser of the terminal's input, and asks the terminal for its mouse reports. Used by InputEventsProducer
 * and MouseEventOrchestrator.
 * <p/>
 * There is one parser, InputBytesEventParser, and it reads mouse reports in both formats a terminal may send: the old
 * X10 one (ESC [ M and three bytes) and SGR (ESC [ &lt; button ; column ; row M). So what is asked of the terminal and
 * what the parser reads can't fall out of step: a terminal that ignores the request for SGR goes on sending X10, and
 * its clicks are still read.
 * <p/>
 * SGR is asked for by default: in X10 a column or row is one byte, so clicks past about column 95 are lost in most
 * terminals (VS Code and MobaXterm sent nothing there, 2026-11). The old format can still be asked for, for a terminal
 * that misbehaves with SGR: -Ddtb.legacyMouseMode=true, or DTB_LEGACY_MOUSE_MODE=true in the environment.
 * <p/>
 * Until 2026-11 there were two parsers, one per format, chosen by that setting, and X10 was the default. The SGR one
 * read the buttons wrongly (a right-click as a release, the wheel as a drag), and the X10 one dropped Ctrl- and
 * Alt-clicks; both dropped the keys held with a click.
 */
public class InputParserManager {

    // Resolved once at class load from -D or ENV
    private static final boolean USE_LEGACY_MODE = resolveLegacyMode();

    /**
     * System property: -Ddtb.legacyMouseMode=true|false
     * Env var: DTB_LEGACY_MOUSE_MODE=true|false
     * System property wins if present.
     */
    private static boolean resolveLegacyMode() {
        String prop = System.getProperty("dtb.legacyMouseMode");
        if (prop != null) {
            return parseBoolean(prop);
        }

        String env = System.getenv("DTB_LEGACY_MOUSE_MODE");
        if (env != null) {
            return parseBoolean(env);
        }

        return false;                                        // SGR, unless asked otherwise
    }

    private static boolean parseBoolean(String value) {
        if (value == null) return false;
        String v = value.trim().toLowerCase();
        return "true".equals(v) || "1".equals(v) || "yes".equals(v) || "on".equals(v);
    }

    /** Says whether the old X10 mouse format is asked of the terminal, rather than SGR (the default). */
    public static boolean isLegacyMode() {
        return USE_LEGACY_MODE;
    }

    /** Returns a new parser of the terminal's input: keys, mouse reports in either format, the terminal's replies. */
    public static InputBytesEventParserInterface getParser() {
        return new InputBytesEventParser();
    }

    /**
     * Asks the terminal to report the mouse: presses and releases (1000), moves with a button held (1002), and, unless
     * the old format was asked for, in the SGR format (1006). These three were checked in VS Code, PuTTY and MobaXterm.
     */
    public static void enableMouseTracking(TerminalScreen screen) {
        disableMouseTracking(screen);

        if (USE_LEGACY_MODE) {
            screen.add(ControlCode.SET_VT200_MOUSE); // 1000h
            screen.add(ControlCode.ENABLE_MOUSE_TRACKING);   // 1002h
            // Logging.info("InputParserManager: Legacy mouse mode enabled");
        } else {
        	
            screen.add(ControlCode.SET_VT200_MOUSE);         // ?1000h
            screen.add(ControlCode.SET_BTN_MOTION_TRACKING); // ?1002h
            screen.add(ControlCode.SET_SGR_EXT_MODE_MOUSE);  // ?1006h
            

            // If you want any-motion instead of button events, use 1003h:
            // screen.add(ControlCode.ENABLE_MOUSE_DRAG_TRACKING); // ?1003h
            // screen.add(ControlCode.SET_SGR_EXT_MODE_MOUSE);     // ?1006h            
            
            // DEL BELOW
            // SGR mode: VT200 + drag tracking + SGR extended mouse
//        	
//        	
//            screen.add(ControlCode.SET_VT200_MOUSE);         // 1000h
//            screen.add(ControlCode.ENABLE_MOUSE_DRAG_TRACKING); // 1003h
//            screen.add(ControlCode.SET_SGR_EXT_MODE_MOUSE);  // 1006h
            // Logging.info("InputParserManager: SGR mouse mode enabled");
        }
    }

    /**
     * Disables all known mouse modes.
     */
    public static void disableMouseTracking(TerminalScreen screen) {
        screen.add(ControlCode.DISABLE_MOUSE_DRAG_TRACKING);
        screen.add(ControlCode.DISABLE_BTN_MOTION_TRACKING);
        screen.add(ControlCode.DISABLE_MOUSE_TRACKING);
        screen.add(ControlCode.DISABLE_VT200_MOUSE);
        screen.add(ControlCode.DISABLE_SGR_EXT_MODE_MOUSE);
        screen.add(ControlCode.DISABLE_EXT_MODE_MOUSE);
        screen.add(ControlCode.DISABLE_URXVT_EXT_MODE_MOUSE);
        screen.add(ControlCode.DISABLE_PIXEL_POSITION_MOUSE);
        screen.add(ControlCode.DISABLE_X10_MOUSE);
        screen.add(ControlCode.DISABLE_VT200_HIGHLIGHT_MOUSE);
        screen.add(ControlCode.DISABLE_BTN_EVENT_MOUSE);
        screen.add(ControlCode.DISABLE_ANY_EVENT_MOUSE);
        screen.add(ControlCode.DISABLE_FOCUS_EVENT_MOUSE);
        screen.add(ControlCode.DISABLE_ALTERNATE_SCROLL);
        screen.refresh();
        // Logging.info("InputParserManager: All mouse modes disabled");
    }
}

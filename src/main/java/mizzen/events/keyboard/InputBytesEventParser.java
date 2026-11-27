package mizzen.events.keyboard;

import java.util.StringJoiner;

import mizzen.events.CPREvent;
import mizzen.events.DSREvent;
import mizzen.events.EventBus;
import mizzen.events.EventBusImpl;
import mizzen.events.TerminalEvent;
import mizzen.events.TerminalEvent.Q_FULL_POLICY;
import mizzen.events.keyboard.Keys.KeyStrokeFindResult;
import mizzen.events.mouse.MOUSE_ACTION;
import mizzen.events.mouse.RawParsedFromConsoleMouseEvent;
import mizzen.geom.position.Position;

// TODO and CRITICAL!!!:   This code is not properly handling when keyboard input is coming in fast..

//  can't handle the following input that comes into the input buffer right away .. 
//  right arrow twice -- Chars read in:  new KeySequence(27,91,67,27,91,67) 
//  left arrow twice -- chars read in: new KeySequence(27,91,68,27,91,68)   - ends up interpreting as ESC , '[' , 'D'
// -- need to rework the parser - in order to break down the sequence correctly
//    logic currently currently assumes that what is read in from the buffer represents 1 key - which is incorrect.

/**
 * A helper class used primarily by {@link InputEventsProducer}.
 * 
 * <p/>
 * 
 * Its job is to process a byte[] buffer of characters (presumably read in from
 * stdin) and converts this into (usually [but not restricted to..]) a KeyStroke object which then gets enqueued
 * into an EventBus to be later handled by the application.
 * 
 * <p/>
 * 
 * Main entry point method is: {@link #parseInput(byte[], int, EventBusImpl)}
 * 
 */
public class InputBytesEventParser implements InputBytesEventParserInterface {

    private static final int STATE_START = 1;
    private static final int STATE_ESCAPE_INTERMEDIATE = 2;
    private static final int STATE_ESCAPE = 3;
    private static final int STATE_NAVIGATION = 4;
    private static final int STATE_X10_MOUSE = 5;              // after ESC [ M: reading the report's three bytes
    private static final int STATE_SGR_MOUSE = 6;              // after ESC [ <: reading button ; column ; row

    private static final int STATE_REPORT_START = 11;
    private static final int STATE_REPORT_INTERMEDIATE = 12;

    
    private int parse_STATE = STATE_START;
    
    private final int[] x10Bytes = new int[3];                 // an X10 mouse report's button, column and row bytes
    private int x10Count = 0;                                  // how many of them have been read
    private final StringBuilder sgrNumbers = new StringBuilder();   // an SGR mouse report's digits and ; so far
    private int parsed_row = 0;
    private int parsed_col = 0;
    private String accumulatedDigits;

    private long last_ESC_PRESSED_TIME = Integer.MAX_VALUE;
    
    // only turn this on when you are introducing new input events
    // and you need to debug.. Once done - turn this flag off again
    private static final boolean LOG_DEBUG_EVENTS = false;

    public class InputBytesDEBUGEvent extends TerminalEvent<String> {
        private static final long serialVersionUID = 1L;

        public InputBytesDEBUGEvent(byte[] buffer, int readIn) {
            super(InputBytesEventParser.this, TYPE.DEBUG, null, Q_FULL_POLICY.OFFER);
            StringBuilder sb = new StringBuilder();
            StringJoiner sj = new StringJoiner(",");
            for (int i = 0; i < readIn; i++) {
                int theCHAR = buffer[i] & 0xff;
                if (theCHAR>32 && theCHAR<=127) {
                    sj.add(/*theCHAR+*/"'" +   ((char)theCHAR) + "'");
                } else {
                    sj.add(((int) buffer[i] & 0xff) + "");
                }
            }
            sb.append("Bytes read in:  new KeySequence(" + sj.toString() + ")     ");
            setEventData(sb.toString());
        }
    }

    /**
     * read in
     * 
     * @param buffer
     * @param readIn
     * @param eventBus
     */
    public void parseInput(byte[] buffer, int readIn, EventBus eventBus) {

        if (LOG_DEBUG_EVENTS) {
             eventBus.raiseEvent(new InputBytesDEBUGEvent(buffer, readIn));
        }

        boolean lookForKnownKeys = true;

        while (lookForKnownKeys && buffer.length >= 1) {

            // we have a bunch of predefined keys (defined in Keys F1,F2 ESC etc etc) that might 
            // recognize this input.  We check there first before relying on the parser below
            KeyStrokeFindResult result = Keys.getKeyStrokeFromChars(buffer, readIn);

            if (result.foundKeyStroke != null) {
                eventBus.raiseEvent(new KeyEvent(this, result.foundKeyStroke));
                resetTo_STATE_START();
            } else {
                lookForKnownKeys = false;
            }
            buffer = result.remainingBuffer;
            readIn = result.remainingBuffer.length;
        }

        for (int i = 0; i < readIn; i++) {
            int ch = buffer[i] & 0xff;
            processChar(ch, i, buffer, readIn, eventBus);
        }
        handleESC_ifNeeded(eventBus);
    }

    // returns true if ESC key handled
    private boolean handleESC_ifNeeded(EventBus eventBus) {

        if (parse_STATE == STATE_ESCAPE) {
            long now = System.currentTimeMillis();
            long elapsedSinceEscapePressed = now - last_ESC_PRESSED_TIME;
            if (elapsedSinceEscapePressed > 500) { // 1/2 second ... might be a bit long - we'll see ..
                eventBus.raiseEvent(new KeyEvent(this, Keys.ESC_KEYSTROKE));
                resetTo_STATE_START();
                return true;
            }
        }
        return false;
    }

    private void processChar(int ch, int index, byte[] buffer, int readIn, EventBus eventBus) {

        handleESC_ifNeeded(eventBus);

        // mouse pattern = 27   ,91  ,77 ,    35    ,  45
        //                 ESC  , ]  , M , (col+33) ,  (row+33)

        // CPR pattern   = 27   ,91  , 49 ,    59   , 49 , 82
        //                 ESC  , ]  , 1  ,    ;    , 1  , R
        
        switch (parse_STATE) {
        case STATE_START:

            if (ch == 0x1B) {  // Escape key
                parse_STATE = STATE_ESCAPE;
                last_ESC_PRESSED_TIME = System.currentTimeMillis();
                return;
            }

            if (ch <= 0x1F) {
                // Control character
                eventBus.raiseEvent(Keys.controlChar(this, (char)ch, false));
                resetTo_STATE_START();
                return;
            }

            if (ch >= 0x20) {
                // Normal character
                eventBus.raiseEvent(Keys.normalKeyEvent(this, (char)ch));
                parse_STATE = STATE_START;
                return;
            }

            break;

        case STATE_ESCAPE:
            if (ch <= 0x1F) {
                // ALT-Control character
                eventBus.raiseEvent(Keys.controlChar(this, (char) ch, true));
                resetTo_STATE_START();
                return;
            }
            
            if ( ch == 91 /* same as '[' */) {
                parse_STATE = STATE_REPORT_START;
                parsed_row = -1;
                parsed_col = -1;
                accumulatedDigits = "";
                return;
            }

            if (ch == 'O') {
                // This will be one of the function keys
                parse_STATE = STATE_ESCAPE_INTERMEDIATE;
                return;
            }

            // assume ALT-keystroke
            eventBus.raiseEvent(new KeyEvent(this, KeyStroke.ALTKey((char)ch)));

            resetTo_STATE_START();

            return;

        case STATE_ESCAPE_INTERMEDIATE:

            if ((ch >= 'P') && (ch <= 'S')) {
                // Function key
                switch (ch) {
                case 'P':
                    eventBus.raiseEvent(new KeyEvent(this, Keys.F1_KEYSTROKE));
                    break;
                case 'Q':
                    eventBus.raiseEvent(new KeyEvent(this, Keys.F2_KEYSTROKE));
                    break;
                case 'R':
                    eventBus.raiseEvent(new KeyEvent(this, Keys.F3_KEYSTROKE));
                    break;
                case 'S':
                    eventBus.raiseEvent(new KeyEvent(this, Keys.F4_KEYSTROKE));
                    break;
                default:
                    break;
                }
                resetTo_STATE_START();
                return;
            }

            // Unknown keystroke, ignore
            resetTo_STATE_START();
            return;

        case STATE_X10_MOUSE:
            // ESC [ M, then three bytes: the button number, the column and the row, each 32 more than it is
            x10Bytes[x10Count++] = ch;
            if (x10Count < 3) {
                return;
            }
            raiseMouse(eventBus, x10Bytes[0] - 32, x10Bytes[1] - 32, x10Bytes[2] - 32, false);
            resetTo_STATE_START();
            return;

        case STATE_SGR_MOUSE:
            // ESC [ <, then button ; column ; row written as digits, then M (pressed or moved) or m (released)
            if (ch == 'M' || ch == 'm') {
                String[] numbers = sgrNumbers.toString().split(";");
                if (numbers.length == 3) {
                    try {
                        raiseMouse(eventBus, Integer.parseInt(numbers[0]), Integer.parseInt(numbers[1]),
                                   Integer.parseInt(numbers[2]), ch == 'm');
                    } catch (NumberFormatException notAReport) {
                        // not a mouse report after all: dropped, as any sequence this parser doesn't know
                    }
                }
                resetTo_STATE_START();
                return;
            }
            if ((ch >= '0' && ch <= '9') || ch == ';') {
                sgrNumbers.append((char) ch);
                return;
            }
            resetTo_STATE_START();                                  // not a mouse report: dropped
            return;

        case STATE_REPORT_START:
            
            if (ch == 'M') {                                     // a mouse report in the old X10 format
                parse_STATE = STATE_X10_MOUSE;
                x10Count = 0;
                return;
            }
            if (ch == '<') {                                     // a mouse report in the SGR format
                parse_STATE = STATE_SGR_MOUSE;
                sgrNumbers.setLength(0);
                return;
            }
            
            if (ch != ';' && ch != 'n' && ch!='R' && (ch <'0' || ch > '9') ) {
              // Unknown keystroke, ignore
              resetTo_STATE_START();
              return;
            }
            
            if (ch >= '0' && ch <='9') {
                accumulatedDigits += (char)ch;
                return;
            }

            if (ch == 'n') {
                try {
                    int deviceStatus = Integer.parseInt(accumulatedDigits);
                    eventBus.raiseEvent( new DSREvent(this, deviceStatus));
                } catch (NumberFormatException nfe) {
                    // do nothing - and this will be discarded..
                }
                resetTo_STATE_START();
                return;
            }
            
            if (ch == ';') {
                try {
                    parsed_row = Integer.parseInt(accumulatedDigits);
                    accumulatedDigits = "";
                } catch (NumberFormatException nfe) {
                    resetTo_STATE_START(); // should never get here .. maybe throw exception? ( IllegalStateException?)
                    return;
                }
                parse_STATE = STATE_REPORT_INTERMEDIATE;
                return;
            }
            
            // we're in the unknown - so reset parser
            resetTo_STATE_START();
            
            return ;
             
        case STATE_REPORT_INTERMEDIATE:
            
            if (ch >= '0' && ch <='9') {
                accumulatedDigits += (char)ch;
                return;
            }

            if (ch == 'R') {
                try {
                    parsed_col = Integer.parseInt(accumulatedDigits);
                    eventBus.raiseEvent( new CPREvent(this, parsed_row, parsed_col));
                } catch (NumberFormatException nfe) {
                    // do nothing - and this will be discarded..
                }
                resetTo_STATE_START();
                return;
            }
            
            // unknown state ..
            resetTo_STATE_START();
            return;
            
        default:
            break;
        }
    }
    
    /**
     * Raises the mouse event for one report, from its numbers as the terminal sent them; the X10 and SGR formats both
     * come here, so a click means the same whichever format it came in.
     * <p/>
     * button is the report's button number: its lowest two bits are the button (0 left, 1 middle, 2 right; in X10, 3
     * is a release, which doesn't say which button), and on top of them 4 is added for Shift, 8 for Alt, 16 for Ctrl,
     * 32 while the mouse moves with a button held (a drag), 64 for the wheel (0 up, 1 down). col and row count from
     * 1, as terminals send them; the event's position counts from 0. released is SGR's own release (it ends with m).
     * <pre>
     *     ESC [ &lt; 16 ; 10 ; 5 M      button 16: Ctrl + left, pressed  -&gt;  DOWN_LEFT at 4,9, isCtrl()
     *     ESC [ M  34 42 37         34 - 32 = 2: right, pressed       -&gt;  DOWN_RIGHT at 4,9
     * </pre>
     * A middle drag, and the wheel's buttons beyond up and down, are not raised: nothing uses them.
     */
    private void raiseMouse(EventBus eventBus, int button, int col, int row, boolean released) {
        int which = button & 3;
        boolean drag = (button & 32) != 0;
        MOUSE_ACTION action;
        if ((button & 64) != 0) {
            action = which == 0 ? MOUSE_ACTION.WHEEL_UP : which == 1 ? MOUSE_ACTION.WHEEL_DOWN : null;
        } else if (released || which == 3) {
            action = MOUSE_ACTION.UP;
        } else if (which == 0) {
            action = drag ? MOUSE_ACTION.DOWN_LEFT_DRAG : MOUSE_ACTION.DOWN_LEFT;
        } else if (which == 2) {
            action = drag ? MOUSE_ACTION.DOWN_RIGHT_DRAG : MOUSE_ACTION.DOWN_RIGHT;
        } else {
            action = drag ? null : MOUSE_ACTION.DOWN_MIDDLE;
        }
        if (action == null) {
            return;
        }
        eventBus.raiseEvent(new RawParsedFromConsoleMouseEvent(this, action, new Position.Simple(row - 1, col - 1),
                                                               (button & 4) != 0, (button & 8) != 0, (button & 16) != 0));
    }

    private void resetTo_STATE_START() {
        parsed_row = -1;
        parsed_col = -1;
        accumulatedDigits = null;
        parse_STATE = STATE_START;
    }

    public boolean idle(EventBus eventBus) {
        return handleESC_ifNeeded(eventBus);

    }

}

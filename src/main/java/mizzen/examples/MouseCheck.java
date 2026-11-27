package mizzen.examples;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import mizzen.app.TUIApp;
import mizzen.components.Component;
import mizzen.components.TextComponent;
import mizzen.components.composite.Composite;
import mizzen.components.composite.HorizontalPanel;
import mizzen.components.input.Button;
import mizzen.components.input.TextInput;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventBus;
import mizzen.events.EventHandler;
import mizzen.events.TerminalEvent;
import mizzen.events.TerminalEvent.TYPE;
import mizzen.events.keyboard.InputEventsProducer;
import mizzen.events.mouse.RawParsedFromConsoleMouseEvent;
import mizzen.geom.Dimension;
import mizzen.geom.position.Position;
import mizzen.util.Stty;

/**
 * Finds out what a terminal sends for each kind of mouse click, one step at a time: you type the terminal's name, then
 * it says what to do (a right-click, a Shift-click, the wheel), you click Start, do it in the box, then click Done. What came in between Start and Done
 * is shown, and written to mouse-check.txt in the folder it was started from, bracketed by the step:
 * <pre>
 *     -- Step 2: Right-click in the box (started)
 *        27 91 60 50 59 49 48 59 53 77 | right pressed at column 10, row 5 | Mizzen: UP at 4,9
 *     -- done
 * </pre>
 * Each line is the bytes of one read from the terminal, what they mean (decoded here, apart from Mizzen's parser), and
 * what Mizzen's parser made of them. A step with nothing between Start and Done means the terminal kept that click for
 * itself (a Shift-click that selects text, a right-click that opens the terminal's menu).
 * <p/>
 * It asks the terminal for the SGR mouse format; with x10 as its argument, for the old X10 format. Run it once each way
 * in each terminal:
 * <pre>
 *     java -cp mizzen.jar mizzen.examples.MouseCheck
 *     java -cp mizzen.jar mizzen.examples.MouseCheck x10
 * </pre>
 */
public class MouseCheck {

    /** The steps, in order: what to do in the box. */
    private static final String[] STEPS = {
        "Left-click in the box.",
        "Right-click in the box.",
        "Middle-click in the box (press the wheel).",
        "Hold Shift and left-click in the box.",
        "Hold Ctrl and left-click in the box.",
        "Hold Alt and left-click in the box.",
        "Turn the wheel up, then down, over the box.",
        "Drag across the box: press, move, release.",
        "Make the window wider than 100 columns, then click near its right edge.",
    };

    /** How many of the latest reads the screen shows. */
    private static final int SHOWN = 8;

    private static boolean sgr;
    private static int step = 0;
    private static volatile boolean recording = false;
    private static String mizzenMadeOfIt = "";                        // what Mizzen's parser made of the latest read
    private static final List<String> readsOfThisStep = new ArrayList<String>();

    private static final TextComponent instruction = new TextComponent(pad("", 100));
    private static final TextComponent hint = new TextComponent(pad("", 100));
    private static final List<TextComponent> readLines = new ArrayList<TextComponent>();
    private static final TextInput terminalTyped = new TextInput(40);    // the terminal's name, as the tester types it
    private static boolean headerWritten = false;
    private static final Button start = new Button("Start");
    private static final Button done = new Button("Done");
    private static final Button quit = new Button("Quit");

    /**
     * Starts the check full screen, reading the terminal through a stream that hands each read to the check as well
     * as to Mizzen's parser.
     */
    public static void main(String[] args) {
        sgr = !(args.length > 0 && args[0].equals("x10"));
        // the parser Mizzen reads with, chosen when it is first asked for: the one for the format asked of the terminal
        System.setProperty("dtb.legacyMouseMode", sgr ? "false" : "true");

        TUIApp app = new TUIApp((bus) -> readingTheTerminal(bus), new String[0]);
        app.setDefaultMainApplicationPanel().setOnReadyStart((tApp) -> {
            Composite screen = (Composite) tApp.getMainApplicationPanel();
            screen.add(0, 1, new TextComponent("Mouse check - " + terminalName() + ", " + (sgr ? "SGR" : "X10")
                                               + " format asked for"));
            screen.add(1, 1, new HorizontalPanel().add(new TextComponent("Which terminal is this? ")).add(terminalTyped));
            screen.add(2, 1, instruction);
            screen.add(3, 1, hint);
            Composite box = new Composite(new Dimension.Simple(6, 50));
            box.setBorder(true);
            box.setTitle(" the box ");
            screen.add(5, 1, box);
            screen.add(12, 1, new HorizontalPanel().add(start).add(done).add(quit));
            for (int i = 0; i < SHOWN; i++) {
                TextComponent line = new TextComponent(pad("", 110));
                readLines.add(line);
                screen.add(15 + i, 1, line);
            }
            start.onChange((te) -> startStep());
            done.onChange((te) -> finishStep(te.getEventBus()));
            quit.onChange((te) -> te.getEventBus().raiseEvent(new TerminalEvent<Void>(te.getEventBus(), TYPE.TERMINATE, null)));
            peekAtMizzensClicks(tApp.getEventBus());
            showStep();
        }).start();
    }

    /**
     * Returns the terminal reader for the app: raw mode on, and stdin read through a stream that, for each read while
     * a step is recording, notes its bytes and what they mean (on the bus thread, where the screen may be changed).
     */
    private static InputEventsProducer readingTheTerminal(EventBus bus) {
        try {
            Stty.setRaw();                                       // the app's own reader: raw mode is the app's to set
            FilterInputStream terminal = new FilterInputStream(new FileInputStream(FileDescriptor.in)) {
                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    int n = super.read(b, off, len);
                    if (n > 0 && recording) {
                        byte[] copy = new byte[n];
                        System.arraycopy(b, off, copy, 0, n);
                        bus.asynch((te) -> noteRead(copy));       // after the parser's own events for these bytes
                    }
                    return n;
                }
            };
            return new InputEventsProducer(terminal, bus);
        } catch (Exception cannot) {
            throw new IllegalStateException("MouseCheck: could not read the terminal", cannot);
        }
    }

    /**
     * Notes what Mizzen's parser makes of each click, without taking the click from the app: a handler at the front
     * of the bus that reads the event and then says it doesn't handle it, so it goes on as before.
     */
    private static void peekAtMizzensClicks(EventBus bus) {
        bus.prependEventHandler(new ConditionalEventHandler() {
            @Override
            public EventHandler canHandle(TerminalEvent<?> te) {
                if (recording && te instanceof RawParsedFromConsoleMouseEvent) {
                    RawParsedFromConsoleMouseEvent click = (RawParsedFromConsoleMouseEvent) te;
                    String keys = (click.isShift() ? "shift+" : "") + (click.isAlt() ? "alt+" : "") + (click.isCtrl() ? "ctrl+" : "");
                    mizzenMadeOfIt += (mizzenMadeOfIt.isEmpty() ? "" : ", ") + keys + click.getMouseAction() + " at "
                                      + click.getMousePosition().getRow() + "," + click.getMousePosition().getCol();
                }
                return null;                                     // not this one's: the app handles the click as usual
            }

            @Override
            public void handle(TerminalEvent<?> te) {
            }
        });
    }

    /** Shows the step's instruction, or the end when every step is done. */
    private static void showStep() {
        if (step >= STEPS.length) {
            instruction.setText(pad("All steps done. The results are in mouse-check.txt. Click Quit.", 100));
            hint.setText(pad("", 100));
            return;
        }
        instruction.setText(pad("Step " + (step + 1) + " of " + STEPS.length + ": " + STEPS[step], 100));
        hint.setText(pad(step == 0 ? "Type the terminal's name above, then click Start, do it in the box, then click Done."
                                   : "Click Start, do it in the box, then click Done.", 100));
        for (TextComponent line : readLines) {
            line.setText(pad("", 110));
        }
    }

    /** Starts recording the step: what comes in from now until Done is the step's. */
    private static void startStep() {
        if (step >= STEPS.length || recording) {
            return;
        }
        if (!headerWritten) {
            String typed = terminalTyped.getValue() == null ? "" : terminalTyped.getValue().trim();
            write("== Mouse check: " + (typed.isEmpty() ? "(terminal not named)" : typed) + " - " + terminalName() + ", "
                  + (sgr ? "SGR" : "X10") + " format asked for");
            headerWritten = true;
        }
        readsOfThisStep.clear();
        mizzenMadeOfIt = "";
        recording = true;
        write("-- Step " + (step + 1) + ": " + STEPS[step].replaceAll("\\.$", "") + " (started)");
        hint.setText(pad("Recording. Do it in the box, then click Done.", 100));
    }

    /** Ends the step's recording, writes " -- done" after its reads, and goes on to the next step. */
    private static void finishStep(EventBus bus) {
        if (!recording) {
            return;
        }
        recording = false;
        if (readsOfThisStep.isEmpty()) {
            write("   (nothing came in: the terminal kept it, or it wasn't done)");
        }
        write("-- done");
        step++;
        showStep();
    }

    /**
     * Notes one read from the terminal: its bytes, what they mean, and what Mizzen made of them, on the screen and in
     * the file. A click on the check's own buttons (the Start click's release, the Done click) is left out: it isn't
     * part of the step.
     */
    private static void noteRead(byte[] bytes) {
        if (isCursorReport(bytes)) {
            return;                                      // the terminal answering Mizzen's "where is the cursor?"
        }
        List<int[]> reports = new ArrayList<int[]>();
        String meaning = meaningOf(bytes, reports);
        for (int[] report : reports) {
            if (onAButton(report[1] - 1, report[0] - 1)) {           // the report counts from 1; the screen from 0
                mizzenMadeOfIt = "";
                return;
            }
        }
        StringBuilder numbers = new StringBuilder();
        for (byte b : bytes) {
            numbers.append(b & 0xff).append(' ');
        }
        String line = numbers.toString().trim() + " | " + (meaning.isEmpty() ? "not a mouse report" : meaning)
                      + " | Mizzen: " + (mizzenMadeOfIt.isEmpty() ? "nothing" : mizzenMadeOfIt);
        mizzenMadeOfIt = "";
        readsOfThisStep.add(line);
        write("   " + line);
        int from = Math.max(0, readsOfThisStep.size() - SHOWN);
        for (int i = 0; i < SHOWN; i++) {
            String shown = from + i < readsOfThisStep.size() ? readsOfThisStep.get(from + i) : "";
            readLines.get(i).setText(pad(shown, 110));
        }
    }

    /**
     * Says whether the bytes are only the terminal's answer to Mizzen asking where the cursor is: ESC [ row ; column R.
     * Mizzen asks now and then while it runs, so these come in during a step without anything being done.
     */
    private static boolean isCursorReport(byte[] b) {
        String text = new String(b, StandardCharsets.US_ASCII);
        return text.matches("(\u001b\\[\\d+;\\d+R)+");
    }

    /** Says whether the screen position (row, column, from 0) is on Start, Done or Quit. */
    private static boolean onAButton(int row, int col) {
        for (Component<?> button : new Component<?>[] {start, done, quit}) {
            Position at = Component.UTIL.getCanvasOffsetFor(button);
            if (at != null && row >= at.getRow() && row < at.getRow() + button.getHeight()
                           && col >= at.getCol() && col < at.getCol() + button.getWidth()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns what the mouse reports in the bytes of one read mean, decoded here, apart from Mizzen's parser, and adds
     * each report's column and row (from 1) to reports. "" when the read holds no mouse report.
     * <p/>
     * A report is ESC [ M and three bytes, each 32 more than its number (the old X10 format: button, column, row), or
     * ESC [ &lt; button ; column ; row and M for pressed or m for released (SGR). The button number is read the same way in
     * both: its lowest two bits are the button (0 left, 1 middle, 2 right; in X10, 3 is a release), 4 is added for
     * Shift, 8 for Alt, 16 for Ctrl, 32 while the mouse moves with a button down (a drag), 64 for the wheel (button
     * 0 up, 1 down).
     */
    private static String meaningOf(byte[] b, List<int[]> reports) {
        StringBuilder meaning = new StringBuilder();
        for (int i = 0; i + 2 < b.length; i++) {
            if (b[i] != 27 || b[i + 1] != '[') {
                continue;
            }
            if (b[i + 2] == 'M') {
                if (i + 5 > b.length - 1) {
                    break;                                      // the report's six bytes go past this read
                }
                int button = (b[i + 3] & 0xff) - 32, col = (b[i + 4] & 0xff) - 32, row = (b[i + 5] & 0xff) - 32;
                meaning.append(inWords(button, col, row, (button & 3) == 3 && (button & 64) == 0)).append("; ");
                reports.add(new int[] {col, row});
                i += 5;
            } else if (b[i + 2] == '<') {
                int end = i + 3;
                while (end < b.length && b[end] != 'M' && b[end] != 'm') {
                    end++;
                }
                if (end >= b.length) {
                    break;
                }
                String[] numbers = new String(b, i + 3, end - i - 3, StandardCharsets.US_ASCII).split(";");
                if (numbers.length == 3) {
                    int col = Integer.parseInt(numbers[1]), row = Integer.parseInt(numbers[2]);
                    meaning.append(inWords(Integer.parseInt(numbers[0]), col, row, b[end] == 'm')).append("; ");
                    reports.add(new int[] {col, row});
                }
                i = end;
            }
        }
        return meaning.length() == 0 ? "" : meaning.substring(0, meaning.length() - 2);
    }

    /**
     * Returns one mouse report in words, from its button number, column, row (from 1) and whether it was a release:
     * "ctrl+right pressed at column 12, row 3".
     */
    private static String inWords(int button, int col, int row, boolean released) {
        String keys = ((button & 4) != 0 ? "shift+" : "") + ((button & 8) != 0 ? "alt+" : "") + ((button & 16) != 0 ? "ctrl+" : "");
        String which = (button & 64) != 0 ? ((button & 3) == 0 ? "wheel up" : (button & 3) == 1 ? "wheel down" : "wheel " + (button & 3))
                     : new String[] {"left", "middle", "right", "a button"}[button & 3];
        String what = released ? "released" : (button & 32) != 0 ? "dragged" : (button & 64) != 0 ? "turned" : "pressed";
        return keys + which + " " + what + " at column " + col + ", row " + row;
    }

    /** Adds a line to mouse-check.txt in the working folder; a line that can't be written is dropped, said once. */
    private static void write(String line) {
        try (PrintWriter out = new PrintWriter(new FileWriter("mouse-check.txt", true))) {
            out.println(line);
        } catch (IOException cannot) {
            hint.setText(pad("Could not write mouse-check.txt: " + cannot.getMessage(), 100));
        }
    }

    /** Returns the terminal's name as its environment gives it: TERM_PROGRAM (VS Code says vscode) and TERM. */
    private static String terminalName() {
        String program = System.getenv("TERM_PROGRAM");
        String term = System.getenv("TERM");
        return (program == null ? "" : program + ", ") + "TERM=" + (term == null ? "?" : term);
    }

    /** Returns text padded with spaces to width, so a shorter text drawn over a longer one leaves nothing behind. */
    private static String pad(String text, int width) {
        return text.length() >= width ? text.substring(0, width) : String.format("%-" + width + "s", text);
    }
}

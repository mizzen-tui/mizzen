package mizzen.examples;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventBus;
import mizzen.events.EventBusImpl;
import mizzen.events.TerminalEvent.IS_Event_TYPE;
import mizzen.events.TerminalEvent.TYPE;
import mizzen.events.keyboard.InputEventsProducer;
import mizzen.events.keyboard.KeyEvent;
import mizzen.events.keyboard.KeyStroke;
import mizzen.events.keyboard.Keys;
import mizzen.util.Stty;

/**
 * Shows what a terminal sends for each key, and the key Mizzen makes of it: for checking Mizzen's keys in a new
 * terminal, and for finding the bytes of a key Keys doesn't know yet (Keys' definitions were found this way).
 * <p/>
 * Each read from the terminal is one line: the bytes, then the keys the parser made of them, with alt and ctrl when
 * the key says so. A read that made no key says so: the bytes were dropped. The keys to try are listed once at the
 * start. Escape doesn't quit, so it can be tested too: q or Ctrl-C ends it, and prints a summary to copy, with the
 * terminal's name and which keys on the list were seen.
 * <pre>
 *     java -cp target/classes mizzen.examples.KeyInputEventsProducerTest
 *
 *     read  27 27 91 68         -&gt;  ALT-Left alt          Alt-Left: done
 *     read  27 91 49 59 50 68   -&gt;  (no key: dropped)
 * </pre>
 */
public class KeyInputEventsProducerTest {

    /** The keys to try, by what to press, each with the key Mizzen should make of it. */
    private static final Map<String, KeyStroke> CHECKLIST = new LinkedHashMap<String, KeyStroke>();
    static {
        CHECKLIST.put("Left", Keys.LEFT_KEYSTROKE);
        CHECKLIST.put("Right", Keys.RIGHT_KEYSTROKE);
        CHECKLIST.put("Ctrl-Left", Keys.CTRL_LEFT_KEYSTROKE);
        CHECKLIST.put("Ctrl-Right", Keys.CTRL_RIGHT_KEYSTROKE);
        CHECKLIST.put("Alt-Left", Keys.ALT_LEFT_KEYSTROKE);
        CHECKLIST.put("Alt-Right", Keys.ALT_RIGHT_KEYSTROKE);
        CHECKLIST.put("Alt-Up", Keys.ALT_UP_KEYSTROKE);
        CHECKLIST.put("Alt-Down", Keys.ALT_DOWN_KEYSTROKE);
        CHECKLIST.put("Alt-1", KeyStroke.ALTKey('1'));
        CHECKLIST.put("Alt-x", KeyStroke.ALTKey('x'));
        CHECKLIST.put("Alt-Enter", Keys.ALT_ENTER_KEYSTROKE);
        CHECKLIST.put("Alt-Tab", Keys.ALT_TAB_KEYSTROKE);
        CHECKLIST.put("Esc", Keys.ESC_KEYSTROKE);
    }

    private static final Map<String, String> seen = new LinkedHashMap<String, String>();   // checklist name -> the bytes that made it
    private static final List<String> others = new ArrayList<String>();                    // other reads, as printed
    private static String lastRead = "";                                                    // the bytes of the latest read
    private static int keysFromLastRead = 0;

    /**
     * Reads keys from the terminal in raw mode until q or Ctrl-C, printing each read and the keys made of it, then
     * prints a summary and gives the terminal back as it was.
     */
    public static void main(String[] args) throws Exception {
        Stty.setRaw();
        EventBus eventBus = new EventBusImpl();
        line("Keys check in " + terminalName() + ". Press each key on the list; q or Ctrl-C ends it.");
        line("Escape takes half a second to show: Mizzen waits to see whether more bytes follow it.");
        line("");
        line("Keys to try: " + String.join("  ", CHECKLIST.keySet()));
        line("");

        // stdin, with each read printed before the parser sees it
        FilterInputStream terminal = new FilterInputStream(new FileInputStream(FileDescriptor.in)) {
            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                int n = super.read(b, off, len);
                if (n > 0) {
                    noteReadEnded();
                    StringBuilder bytes = new StringBuilder();
                    for (int i = 0; i < n; i++) {
                        bytes.append(b[off + i] & 0xff).append(' ');
                    }
                    lastRead = bytes.toString().trim();
                    keysFromLastRead = 0;
                    print(String.format("read  %-22s ->", lastRead));
                }
                return n;
            }
        };
        new InputEventsProducer(terminal, eventBus);

        eventBus.appendEventHandler(new ConditionalEventHandler.Impl(new IS_Event_TYPE(TYPE.KEYPRESS), (te) -> {
            KeyStroke key = ((KeyEvent) te).getKeyStroke();
            keysFromLastRead++;
            String shown = key.getName() + (key.isAltKey() ? " alt" : "") + (key.isCtrlKey() ? " ctrl" : "");
            String done = "";
            for (Map.Entry<String, KeyStroke> item : CHECKLIST.entrySet()) {
                if (key.equals(item.getValue()) && !seen.containsKey(item.getKey())) {
                    seen.put(item.getKey(), lastRead);
                    done = "   " + item.getKey() + ": done";
                }
            }
            if (done.isEmpty()) {
                others.add(lastRead + " -> " + shown);
            }
            print("  " + String.format("%-20s", shown) + done);
            if (key.equals(Keys.CTRL_C_KEYSTROKE) || (key.getName().equals("q") && !key.isAltKey())) {
                finish(eventBus);
            }
        }));
    }

    /**
     * Ends the line of the read before, saying so when it made no key.
     */
    private static void noteReadEnded() {
        if (!lastRead.isEmpty()) {
            if (keysFromLastRead == 0) {
                print("  (no key: dropped)");
                others.add(lastRead + " -> no key");
            }
            line("");
        }
    }

    /** Prints the summary for the owner to copy, gives the terminal back in cooked mode, and ends the program. */
    private static void finish(EventBus eventBus) {
        line("");
        line("");
        line("== Keys check: " + terminalName());
        for (String name : CHECKLIST.keySet()) {
            line(String.format("  %-11s %s", name, seen.containsKey(name) ? "ok    (" + seen.get(name) + ")" : "NOT SEEN"));
        }
        if (!others.isEmpty()) {
            line("  other reads:");
            for (String other : others) {
                line("    " + other);
            }
        }
        eventBus.stopConsuming();
        try {
            Stty.setCooked();
        } catch (Exception cannot) {
            line("Could not give the terminal back in cooked mode: run stty sane");
        }
        System.exit(0);
    }

    /** Returns the terminal's name as its environment gives it: TERM_PROGRAM (VS Code says vscode) and TERM. */
    private static String terminalName() {
        String program = System.getenv("TERM_PROGRAM");
        String term = System.getenv("TERM");
        return (program == null ? "" : program + ", ") + "TERM=" + (term == null ? "?" : term);
    }

    /** Prints text with no line end. The terminal is in raw mode, so a line end is \r\n: see line(..). */
    private static synchronized void print(String text) {
        System.out.print(text);
        System.out.flush();
    }

    /** Prints text and a line end that works in raw mode (\r\n: back to the left, then down). */
    private static synchronized void line(String text) {
        System.out.print(text + "\r\n");
        System.out.flush();
    }
}

package mizzen.core;

import java.io.IOException;
import java.io.PrintStream;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import mizzen.controlcodes.ControlCode;
import mizzen.controlcodes.ControlCode.BaseTextControlCode;
import mizzen.controlcodes.ControlCodeContext;
import mizzen.controlcodes.Renderer;
import mizzen.controlcodes.Renderer.RendererBuffer;
import mizzen.controlcodes.Renderer.TextRenderer;
import mizzen.controlcodes.color.ColorBGPipe;
import mizzen.core.CLIEmitter.DelegateEmitter;
import mizzen.core.CLIEmitter.MapCharsEmitter;
import mizzen.core.CLIEmitter.PrintStreamEmitter;
import mizzen.geom.position.Position;
import mizzen.util.Logging;
import mizzen.util.MapChars;
import mizzen.util.Stty;

/**
 * What the app writes to the terminal: control codes and text are queued (add) and written out together (refresh).
 * <p/>
 * One thread writes. Once an app runs, the terminal belongs to its event bus thread, the UI thread: drawing, mouse
 * handling, resizes and the end of the app all run there, and code on other threads hands work to it
 * (TUIApp.runUIAction). The queue has no lock, on purpose: a lock on every write would be cheap but would invite
 * deadlocks as code is added, and one writing thread needs none. Two threads writing at once corrupt the queue
 * (a ConcurrentModificationException, or output lost or doubled).
 * <p/>
 * So the rule is checked: setWritingThread names the thread, and a write from any other thread while it runs is
 * reported once per thread with where it came from (thrown instead, when throwOnWrongThread is set, as in tests). The
 * check costs a thread comparison per write. The few writes that must come from elsewhere (a shutdown hook, when the
 * app is ended by a signal) go through runOnWritingThread.
 */
public class TerminalScreen implements ControlCodeContext {

    // the thread allowed to write once an app runs (its event bus thread); null: any (before start, or no app)
    private volatile Thread writingThread;
    // runs a task on writingThread (on the event bus: an idle-time handler)
    private volatile Consumer<Runnable> runOnWritingThread;
    // the threads already reported for writing from the wrong thread: reported once each
    private final Set<Thread> reported = ConcurrentHashMap.newKeySet();
    private static volatile boolean throwOnWrongThread = false;

    boolean                 refreshed   = false;

    // how the screen sits in the terminal: below the prompt (inline) or the whole terminal
    private ScreenMode      screenMode  = new InlineScreenMode(this);

    // this ctx is used simply to hold the iscolor and is controlcode enables flags
    ControlCodeContext      ctx        = ControlCodeContext.DEFAULT;

    // Typically points to System.out
    CLIEmitter              baseEmitter = CLIEmitter.DEFAULT;

    // An emitter that tracks # lines output to baseEmitter (System.out)
    LineTrackingCLIEmmitter out         = new LineTrackingCLIEmmitter(new TerminalContextDelegate(this) {
                                            @Override
                                            public void write(String s) {
                                                TerminalScreen.this.getBaseEmitter().print(s);
                                            }
                                        });

    RendererBuffer          rb          = new RendererBuffer();
    ColorBGPipe             colorPipe   = new ColorBGPipe();

    public void setPrintStream(PrintStream out) {
        if (out == null) {
            out = System.out;
        }

        this.baseEmitter = new PrintStreamEmitter(out);
    }
    
    CLIEmitter getBaseEmitter() {
        return this.baseEmitter;
    }

    public void setMappedCharacters(MapChars mapChars) {
        // this.baseEmitter = null;
        this.wrapEmitter( new MapCharsEmitter(null, mapChars));
    }

    // returns true if mapped chars removed
    public boolean removeMappedChars() {
        if (this.baseEmitter instanceof MapCharsEmitter) {
            return unwrapEmitter();
        }
        return false;
    }

    public void wrapEmitter(DelegateEmitter wrappingEmitter) {
        wrappingEmitter.setDelegate(baseEmitter);
        this.baseEmitter = wrappingEmitter;
    }
    
    // returns true if emitter is unwrapped
    public boolean unwrapEmitter() {
        if (this.baseEmitter instanceof DelegateEmitter) {
            CLIEmitter baseE = ((DelegateEmitter)this.baseEmitter).getDelegate();
            this.baseEmitter = baseE;
            return true;
        }
        return false;
    }
    
    public void setRaw()  {
        try {
            Stty.setRaw();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void setCooked() throws IOException {
        try {
            Stty.setCooked();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public boolean isRaw() {
        return Stty.isRaw();
    }

    public boolean isCooked() {
        return Stty.isCooked();
    }

    @Override
    public boolean isControlCodesEnabled() {
        return ctx.isControlCodesEnabled();
    }

    @Override
    public void setControlCodesEnabled(boolean enable) {
        ctx.setControlCodesEnabled(enable);
    }

    @Override
    public boolean isColorEnabled() {
        return ctx.isColorEnabled();
    }

    @Override
    public void write(String s) {
        out.print(s);
    }

    @Override
    public void write(BaseTextControlCode cc) {
        out.outputRenderer(cc);
    }
    
    public TerminalScreen add(Renderer r) {
        checkThread();
        if (refreshed) {
            screenMode.home();
            refreshed = false;
        }
        rb.append( colorPipe.wrap(r));
        return this;
    }

    /**
     * Write text to screen
     * @param s the text
     */
    public TerminalScreen t(String s) {
        return add(new TextRenderer(s));
    }

    public TerminalScreen refresh() {
        checkThread();
        screenMode.render(() -> rb.render(this));
        rb.clear();
        refreshed = true;
        return this;
    }

    public TerminalScreen cr() {
        return add(ControlCode.CR);
    }

    public TerminalScreen clear() {
        checkThread();
        rb.clear();
        screenMode.clear();
        refreshed = true;
        return this;
    }
    
    /**
     * Move cursor to screen's top-left (0,0) position
     */
    public TerminalScreen home() {
        screenMode.home();
        return this;
    }

    public ScreenMode getScreenMode() {
        return screenMode;
    }

    /** inline (the default) or full screen - set before the app starts drawing */
    public TerminalScreen setScreenMode(ScreenMode screenMode) {
        this.screenMode = screenMode;
        return this;
    }


    public LineTrackingCLIEmmitter getEmitter() {
        return this.out;
    }

    public void showCursorAt(Position showCursorPosition, boolean showCursor) {
        if (showCursorPosition == null ||
            showCursorPosition.getRow()<0 || 
            showCursorPosition.getCol()<0) {
            throw new IllegalStateException("showCursor request illegal " + String.valueOf(showCursorPosition));
        }
        screenMode.showCursorAt(showCursorPosition, showCursor);
    }

    public void showCursor() {
        //Logging.info("TerminalScreen.showCursor()");
        add(ControlCode.SHOW_CURSOR);
    }

    public void hideCursor() {
        
      //  Logging.info("TerminalScreen.hideCursor()");
       // add(ControlCode.HIDE_CURSOR);
        out.hideCursor();
        
    }


    /**
     * Names the thread that alone writes to the terminal from now on (a running app's event bus thread), and how to
     * run a task on it (for runOnWritingThread). null for thread: any thread may write again.
     * <pre>
     *     screen.setWritingThread(bus.getThread(), (task) -> bus.appendEventHandler(new OnIdleEventEventHandler.OneTime(task)));
     * </pre>
     */
    public void setWritingThread(Thread thread, Consumer<Runnable> runOnIt) {
        this.runOnWritingThread = runOnIt;
        this.writingThread = thread;
    }

    /**
     * Runs writes on the writing thread and waits for them, at most timeoutMillis; if that thread doesn't run them in
     * time (it has ended, or is stuck), runs them on this thread instead, and from then on any thread may write. They
     * run once either way. For a shutdown hook: the app ended by a signal while its UI thread may be drawing.
     * <pre>
     *     screen.runOnWritingThread(() -> { screen.add(ControlCode.SHOW_CURSOR); screen.refresh(); }, 500);
     * </pre>
     */
    public void runOnWritingThread(Runnable writes, long timeoutMillis) {
        Thread thread = writingThread;
        Consumer<Runnable> runOnIt = runOnWritingThread;
        if (thread == null || thread == Thread.currentThread() || !thread.isAlive() || runOnIt == null) {
            writes.run();
            return;
        }
        AtomicBoolean ran = new AtomicBoolean(false);
        CompletableFuture<Void> done = new CompletableFuture<Void>();
        runOnIt.accept(() -> {
            try {
                if (ran.compareAndSet(false, true)) {
                    writes.run();
                }
                done.complete(null);
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        try {
            done.get(timeoutMillis, TimeUnit.MILLISECONDS);
            return;
        } catch (Exception notInTime) {
            // the writing thread didn't run it in time: written from here instead (below)
        }
        if (ran.compareAndSet(false, true)) {
            writingThread = null;                          // it isn't answering: nothing more to protect
            writes.run();
        }
    }

    /**
     * Makes a write from the wrong thread throw instead of being reported (tests: a stray writer fails the test).
     */
    public static void setThrowOnWrongThread(boolean throwIt) {
        throwOnWrongThread = throwIt;
    }

    /**
     * Checks that the writing thread, if one is named and still running, is the one writing. A wrong one is reported
     * once (to the log, with where the write came from), or thrown with throwOnWrongThread. Costs a thread comparison.
     */
    private void checkThread() {
        Thread thread = writingThread;
        Thread current = Thread.currentThread();
        if (thread == null || thread == current || !thread.isAlive()) {
            return;
        }
        IllegalStateException wrong = new IllegalStateException("TerminalScreen: written from thread '" + current.getName()
                + "' while '" + thread.getName() + "' owns the terminal: hand the work to it (TUIApp.runUIAction)");
        if (throwOnWrongThread) {
            throw wrong;
        }
        if (reported.add(current)) {
            Logging.forceLogInfo(wrong.getMessage() + "\n" + stackOf(wrong));
        }
    }

    private static String stackOf(Throwable t) {
        java.io.StringWriter text = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(text));
        return text.toString();
    }
}

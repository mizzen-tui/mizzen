package mizzen.core;

import mizzen.controlcodes.ControlCode;
import mizzen.controlcodes.ControlCode.BaseTextControlCode;
import mizzen.events.keyboard.InputParserManager;
import mizzen.geom.position.Position;
import mizzen.util.Stty;

/**
 * The canvas below the shell prompt: TerminalScreen's line tracking (LineTrackingCLIEmmitter) counts
 * the lines written since home, and home is "up that many lines". The canvas may be smaller than the
 * terminal - a pop-up in a command line session - and what it showed stays in the scrollback on exit.
 */
public class InlineScreenMode implements ScreenMode {

    private final TerminalScreen screen;
    private final Thread onShutdown = new Thread(this::handBackAtShutdown, "InlineScreenMode-shutdown");
    private Canvas canvas;                     // the one drawn below the prompt; null until the terminal is taken over
    private boolean handedBack;

    public InlineScreenMode(TerminalScreen screen) {
        this.screen = screen;
    }

    /**
     * Paint once before raw mode: rows end with real newlines then, which scroll the terminal to make
     * room for the canvas below the prompt. From here, an app ended by a signal (SIGTERM, SIGINT, SIGHUP: any end that
     * runs shutdown hooks) still gives the terminal back: see handBackAtShutdown.
     */
    @Override
    public synchronized void takeOverTerminal(Canvas canvas) {
        if (this.canvas != null) {
            return;
        }
        this.canvas = canvas;
        canvas.refresh();
        Runtime.getRuntime().addShutdownHook(onShutdown);
    }

    @Override
    public void home() {
        screen.getEmitter().clearLastTrackedLines(false);
    }

    /**
     * When the terminal's width changed, clears the visible screen and starts the canvas again at its top row, so the
     * redraw that follows lands on a clean screen at a known place.
     * <p/>
     * The canvas's top is found by counting the lines written since it (home goes up that many). A terminal that
     * re-wraps its lines when its width changes (VS Code's, GNOME Terminal, Windows Terminal) splits a canvas row in
     * two when narrowed, or joins two when widened, so the count then lands somewhere else, over pieces of the old
     * frame that can't be found to erase. The terminal's top row is a place known for certain, not counted.
     * <p/>
     * Only the visible screen is cleared, not the scrollback: what was above the screen is still there to scroll back
     * to, though the shell lines that were visible above the canvas go from view. A change of height alone re-wraps
     * nothing, so the canvas stays where it is.
     */
    @Override
    public void afterResize(boolean widthChanged) {
        if (!widthChanged || canvas == null) {
            return;
        }
        screen.getEmitter().outputRenderer(new BaseTextControlCode(ControlCode.escape_CHR + "[H"));   // cursor to the top-left
        screen.getEmitter().outputRenderer(ControlCode.ERASE_SCREEN);                               // the visible screen
        screen.getEmitter().startTrackingHere();
    }

    @Override
    public void clear() {
        screen.getEmitter().clearLastTrackedLines(true);
    }

    @Override
    public void showCursorAt(Position position, boolean showCursor) {
        screen.getEmitter().showCursorAt(position, showCursor);
    }

    @Override
    public void render(Runnable render) {
        render.run();
    }

    /**
     * a full redraw (raw mode is off: real newlines), then one more newline: the prompt goes below the canvas.
     * The components' cursor request is forgotten first (Canvas.forgetCursor): a focused input would pull the
     * cursor back into the canvas, and a pending request would hide it.
     */
    @Override
    public void handBackTerminal(Canvas canvas) {
        synchronized (this) {
            handedBack = true;
            try {
                Runtime.getRuntime().removeShutdownHook(onShutdown);
            } catch (IllegalStateException alreadyShuttingDown) {
                // the app is ending anyway: the hook sees handedBack and does nothing
            } catch (IllegalArgumentException neverAdded) {
                // the terminal was never taken over
            }
        }
        canvas.forgetCursor();
        if (canvas.getCanvasBackend() instanceof ScreenCanvasBackend) {
            ((ScreenCanvasBackend) canvas.getCanvasBackend()).fullUpdateOnNextRefresh();
        }
        canvas.refresh();
        screen.getEmitter().outputRenderer(ControlCode.CR);     // straight out: screen.cr() would go home first
    }

    /**
     * The app ended without handing the terminal back (a signal: SIGTERM, SIGINT, SIGHUP). As full screen does: the
     * mouse modes off, the cursor shown, the cursor under the canvas, the terminal out of raw mode - so the shell isn't
     * left reading mouse clicks as text. Not redrawn: another thread may be in the middle of drawing; the last frame
     * stays in the scrollback, as at a normal end. (SIGKILL runs no hook: nothing can be done here then.)
     */
    private void handBackAtShutdown() {
        synchronized (this) {
            if (handedBack || canvas == null) {
                return;
            }
            handedBack = true;
        }
        // this hook runs on its own thread while the app's UI thread may still be drawing: the writes go to that
        // thread (TerminalScreen's one-writer rule), or are made here if it doesn't answer in time
        screen.runOnWritingThread(() -> {
            InputParserManager.disableMouseTracking(screen);
            screen.add(ControlCode.SHOW_CURSOR);
            screen.refresh();                                                    // sends only what was queued: no redraw
            // under the canvas: to its top line, down to its last, then onto a new line (which scrolls, at the bottom)
            screen.getEmitter().clearLastTrackedLines(false);
            if (canvas.getHeight() > 1) {
                screen.getEmitter().outputRenderer(new ControlCode.CursorDown(canvas.getHeight() - 1));
            }
            screen.getEmitter().outputRenderer(new BaseTextControlCode("\r\n"));
            try {
                Stty.setCooked();
            } catch (Exception e) {
                // nothing more we can do at shutdown
            }
        }, 500);
    }
}

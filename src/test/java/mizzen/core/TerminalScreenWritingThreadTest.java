package mizzen.core;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

import junit.framework.TestCase;

/**
 * TerminalScreen's one-writer rule: once a writing thread is named, a write from another thread is caught; a shutdown
 * hook's writes run on the writing thread, or on the hook's own thread when the writing thread doesn't answer.
 */
public class TerminalScreenWritingThreadTest extends TestCase {

    private final TerminalScreen screen = new TerminalScreen();
    private final ByteArrayOutputStream written = new ByteArrayOutputStream();
    private final BlockingQueue<Runnable> tasks = new ArrayBlockingQueue<Runnable>(10);
    private Thread ui;

    @Override
    protected void setUp() {
        screen.setPrintStream(new PrintStream(written));
        TerminalScreen.setThrowOnWrongThread(true);
        ui = new Thread(() -> {                         // a UI thread: runs the tasks it is handed
            try {
                while (true) {
                    tasks.take().run();
                }
            } catch (InterruptedException ended) {
                // the test is over
            }
        }, "test-ui");
        ui.start();
    }

    @Override
    protected void tearDown() throws Exception {
        TerminalScreen.setThrowOnWrongThread(false);
        ui.interrupt();
        ui.join(1000);
    }

    /** with no writing thread named, any thread may write */
    public void testAnyThreadBeforeOneIsNamed() {
        screen.t("hello").refresh();
        assertTrue(written.toString().contains("hello"));
    }

    /** a write from another thread than the one named is caught */
    public void testAWriteFromAnotherThreadIsCaught() {
        screen.setWritingThread(ui, tasks::add);
        try {
            screen.t("stray");
            fail("a write from the test's thread should be caught");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("test-ui"));
        }
    }

    /** runOnWritingThread runs the writes on the writing thread and waits for them */
    public void testWritesAreHandedToTheWritingThread() {
        screen.setWritingThread(ui, tasks::add);
        screen.runOnWritingThread(() -> {
            assertSame(ui, Thread.currentThread());
            screen.t("from the ui").refresh();
        }, 2000);
        assertTrue(written.toString().contains("from the ui"));
    }

    /** a writing thread that doesn't answer: the writes are made here, once, and any thread may write after */
    public void testAWritingThreadThatDoesNotAnswer() throws Exception {
        screen.setWritingThread(ui, (task) -> { });     // never runs what it is given
        screen.runOnWritingThread(() -> screen.t("at shutdown").refresh(), 100);
        assertTrue(written.toString().contains("at shutdown"));
        screen.t("after").refresh();                    // not caught: the rule is off once its thread didn't answer
        assertTrue(written.toString().contains("after"));
    }

    /** the writes run once, even if the writing thread gets to them after the wait gave up */
    public void testWritesRunOnceWhenTheWritingThreadIsLate() throws Exception {
        BlockingQueue<Runnable> late = new ArrayBlockingQueue<Runnable>(1);
        screen.setWritingThread(ui, late::add);         // held back until after the wait
        StringBuilder runs = new StringBuilder();
        screen.runOnWritingThread(() -> runs.append("x"), 100);
        late.poll(1, TimeUnit.SECONDS).run();          // the writing thread gets to it now: too late
        assertEquals("x", runs.toString());
    }
}

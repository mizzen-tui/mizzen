package mizzen.app;

import java.io.ByteArrayInputStream;
import java.io.UnsupportedEncodingException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import mizzen.events.EventBus;
import mizzen.events.keyboard.InputEventsProducer;
import junit.framework.TestCase;

/**
 * An app may take the event bus before start(), to build its components on the bus thread and measure them before it
 * sets the canvas size (an inline screen does). The bus must work from then on (asynch tasks run), and the terminal
 * must not be switched to raw mode until start(), which first paints once and registers the hook that gives the
 * terminal back. What start() does on a real terminal is checked by driving an inline app, not here.
 */
public class EventBusBeforeStartTest extends TestCase {

    /** A reader of no input (as a terminal no one types in) that counts the calls to switch to raw mode. */
    private static class QuietReader extends InputEventsProducer {
        int rawModeStarts = 0;

        QuietReader(EventBus bus) throws UnsupportedEncodingException {
            super(new ByteArrayInputStream(new byte[0]), bus);
        }

        @Override
        public void startRawMode() {
            rawModeStarts++;
        }
    }

    private QuietReader reader;

    /** Returns an app whose reader is a QuietReader, kept in reader once the bus is made. */
    private TUIApp app() {
        return new TUIApp((bus) -> {
            try {
                reader = new QuietReader(bus);
                return reader;
            } catch (UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    public void testAnAsynchTaskRunsBeforeStart() throws InterruptedException {
        EventBus bus = app().getEventBus();
        try {
            CountDownLatch ran = new CountDownLatch(1);
            bus.asynch((te) -> ran.countDown());
            assertTrue("a task given to the bus before start() runs (an inline screen built then hung)",
                       ran.await(5, TimeUnit.SECONDS));
        } finally {
            bus.stopConsuming();
        }
    }

    public void testRawModeWaitsForStart() {
        TUIApp app = app();
        EventBus bus = app.getEventBus();
        try {
            assertSame("the same bus each time", bus, app.getEventBus());
            assertNotNull("the bus has its reader", reader);
            assertEquals("no raw mode before start()", 0, reader.rawModeStarts);
        } finally {
            bus.stopConsuming();
        }
    }

    public void testAppReadsStdinAfterTakingTheBusIsRefused() {
        TUIApp app = app();
        EventBus bus = app.getEventBus();
        try {
            app.appReadsStdin();
            fail("appReadsStdin after getEventBus should be refused: the reader is reading stdin already");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().startsWith("appReadsStdin() was called after getEventBus()."));
        } finally {
            bus.stopConsuming();
        }
    }
}

package mizzen.app;

import mizzen.events.EventBus;
import junit.framework.TestCase;

/**
 * An app may take the event bus before start(), to build its components on the bus thread and measure them before it
 * sets the canvas size (an inline screen does). Taking the bus must not start reading the terminal, which would switch
 * it to raw mode before start() has painted once and registered the hook that gives the terminal back. What start()
 * does on a real terminal is checked by driving an inline app, not here.
 */
public class EventBusBeforeStartTest extends TestCase {

    public void testTakingTheBusBeforeStartDoesNotReadTheTerminal() {
        int[] readersMade = {0};
        TUIApp app = new TUIApp((eventBus) -> {
            readersMade[0]++;                          // the terminal reader would switch the terminal to raw mode
            return null;
        });
        EventBus bus = app.getEventBus();
        try {
            assertNotNull(bus);
            assertSame("the same bus each time", bus, app.getEventBus());
            assertEquals("no terminal reader before start()", 0, readersMade[0]);
        } finally {
            bus.stopConsuming();
        }
    }
}

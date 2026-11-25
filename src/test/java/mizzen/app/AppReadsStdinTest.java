package mizzen.app;

import junit.framework.TestCase;

/**
 * TUIApp.appReadsStdin's refusals: after start(), and in a TUIApp with an InputEventsProducer builder of its own. Each
 * says what is wrong and how to fix it. Where it works, it changes the terminal (raw mode on /dev/tty), so that is
 * checked by driving an app, not here: these refuse before changing anything.
 */
public class AppReadsStdinTest extends TestCase {

    /** after start(): the terminal's input is already read from stdin */
    public void testAfterStartItIsRefused() {
        TUIApp app = new TUIApp();
        app.terminal().started = true;
        try {
            app.appReadsStdin();
            fail("appReadsStdin after start() should be refused");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().startsWith("appReadsStdin() was called after start()."));
            assertTrue(expected.getMessage(), expected.getMessage().contains(".appReadsStdin()"));     // the fix, as code
        }
    }

    /** with a builder of the app's own: Mizzen would have to replace it, and says so instead */
    public void testWithAnInputEventsProducerOfItsOwnItIsRefused() {
        TUIApp app = new TUIApp((eventBus) -> null);
        try {
            app.appReadsStdin();
            fail("appReadsStdin with an InputEventsProducer builder of the app's own should be refused");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().startsWith("appReadsStdin() can't be used with your own InputEventsProducer."));
            assertTrue(expected.getMessage(), expected.getMessage().contains("InputEventsProducer.fromTty(eventBus)"));
        }
    }
}

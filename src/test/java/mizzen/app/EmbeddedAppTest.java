package mizzen.app;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import mizzen.components.ChildComponentManager;
import mizzen.components.Component;
import mizzen.components.TextComponent;
import mizzen.components.composite.Composite;
import mizzen.components.modal.Dialog;
import mizzen.components.theme.Theme;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventBus;
import mizzen.events.EventHandlerContainer;
import mizzen.events.OnIdleEventEventHandler;
import mizzen.events.OnTerminateEventHandler;
import mizzen.events.TerminalEvent;
import mizzen.events.keyboard.KeyInputEventHandler;
import mizzen.events.keyboard.Keys;
import mizzen.geom.Dimension;
import junit.framework.TestCase;

/**
 * A TUIApp made inside TUIApp.runEmbedded runs inside the host: its main panel goes into the host's
 * panel, its handlers onto the host's bus - and close() takes all of that out again. Outside
 * runEmbedded a TUIApp is the usual terminal one. Bad launch code fails without leaving anything behind.
 */
public class EmbeddedAppTest extends TestCase {

    /** the host's bus: keeps what is on it; idle() runs the idle handlers once, as the real bus does when idle */
    static class HostBus extends EventBus.STUBBED {
        final List<ConditionalEventHandler> handlers = new ArrayList<>();

        @Override
        public EventHandlerContainer prependEventHandler(ConditionalEventHandler eventHandler) {
            handlers.add(0, eventHandler);
            return this;
        }

        @Override
        public EventHandlerContainer appendEventHandler(ConditionalEventHandler eventHandler) {
            handlers.add(eventHandler);
            return this;
        }

        @Override
        public EventBus appendIdleEventHandler(OnIdleEventEventHandler onIdleEventHandler) {
            handlers.add(onIdleEventHandler);
            return this;
        }

        @Override
        public EventBus appendTerminateEventHandler(OnTerminateEventHandler terminateHandler) {
            handlers.add(terminateHandler);
            return this;
        }

        @Override
        public EventHandlerContainer removeEventHandler(ConditionalEventHandler eventHandler) {
            handlers.remove(eventHandler);
            return this;
        }

        @Override
        public EventBus raiseEvent(TerminalEvent<?> te) {
            return this;
        }

        void idle() {
            TerminalEvent<Void> timer = new TerminalEvent<Void>(this, TerminalEvent.TYPE.TIMER, null, this);
            for (ConditionalEventHandler handler : new ArrayList<>(handlers)) {
                if (handler instanceof OnIdleEventEventHandler && handler.canHandle(timer) != null) {
                    handler.handle(timer);
                }
            }
        }
    }

    private final HostBus hostBus = new HostBus();
    private final Composite slot = new Composite(new Dimension.Simple(10, 40));
    private TUIApp host;

    @Override
    protected void setUp() {
        // a host that is only a bus: the embedded app needs nothing else of it here
        host = new TUIApp((TUIAppInterface) Proxy.newProxyInstance(TUIAppInterface.class.getClassLoader(),
                new Class<?>[] { TUIAppInterface.class },
                (proxy, method, args) -> method.getName().equals("getEventBus") ? hostBus : null));
    }

    public void testTheAppRunsInTheSlotAndCloseTakesEverythingOut() {
        AtomicReference<TUIApp> setupGot = new AtomicReference<>();
        Embedding embedding = TUIApp.runEmbedded(host, slot, () -> {
            new TUIApp(new String[0])
                .setDefaultMainApplicationPanel()
                .setOnReadyStart((tApp) -> {
                    setupGot.set(tApp);
                    tApp.getEventBus().appendEventHandler(new KeyInputEventHandler(Keys.ESC_KEYSTROKE, (te) -> {}));
                    tApp.getEventBus().appendIdleEventHandler(new OnIdleEventEventHandler.RepeatingInterval(100, (te) -> {}));
                })
                .start();
        });
        Component<?> panel = (Component<?>) embedding.tuiApp().getMainApplicationPanel();
        assertTrue("its main panel is in the host's panel", slot.containsChild(panel));
        assertEquals("its main panel is the host panel's size", 40, panel.getWidth());

        assertEquals("before the setup ran: the setup task is on the bus", 1, embedding.handlersOnHostBus());
        hostBus.idle();
        assertSame("the setup code got the embedded TUIApp", embedding.tuiApp(), setupGot.get());
        assertEquals("after: its key handler and timer (the setup task has gone)", 2, embedding.handlersOnHostBus());
        assertEquals(2, hostBus.handlers.size());

        embedding.close();
        assertTrue("nothing of it left on the host's bus", hostBus.handlers.isEmpty());
        assertEquals(0, embedding.handlersOnHostBus());
        assertFalse("its panel is out of the host's panel", slot.containsChild(panel));
        embedding.close();                          // again: nothing happens
    }

    /** a bordered slot folded to its top line (FlipSplitter's SECOND_ONLY) has no inside: the app gets no rows - it threw, -1 high */
    public void testASlotFoldedToItsTopLineGivesTheAppNoRows() {
        Composite bordered = new Composite(new Dimension.Simple(10, 40));
        bordered.setBorder(true);
        Embedding embedding = TUIApp.runEmbedded(host, bordered, () -> new TUIApp().setDefaultMainApplicationPanel().start());
        bordered.resize(new Dimension.Simple(1, 40));
        embedding.resize();
        Component<?> panel = (Component<?>) embedding.tuiApp().getMainApplicationPanel();
        assertEquals(0, panel.getHeight());
        bordered.resize(new Dimension.Simple(10, 40));
        embedding.resize();
        assertEquals("unfolded: the inside again", 8, panel.getHeight());
        embedding.close();
    }

    public void testHandlersItRemovesItselfAreForgotten() {
        Embedding embedding = TUIApp.runEmbedded(host, slot, () -> new TUIApp().setDefaultMainApplicationPanel().start());
        hostBus.idle();
        ConditionalEventHandler key = new KeyInputEventHandler(Keys.ESC_KEYSTROKE, (te) -> {});
        EventBus bus = embedding.tuiApp().getEventBus();
        bus.appendEventHandler(key);
        assertEquals(1, embedding.handlersOnHostBus());
        bus.removeEventHandler(key);
        assertEquals(0, embedding.handlersOnHostBus());
        assertTrue(hostBus.handlers.isEmpty());

        // a one-shot task: forgotten once it ran, though it takes itself off the host's bus (te.getEventBus())
        AtomicInteger ran = new AtomicInteger();
        bus.asynch((te) -> ran.incrementAndGet());
        assertEquals(1, embedding.handlersOnHostBus());
        hostBus.idle();
        assertEquals(1, ran.get());
        assertEquals(0, embedding.handlersOnHostBus());
        assertTrue(hostBus.handlers.isEmpty());
    }

    /** what a handler adds through its event (te.getEventBus()), as a dialog does, is the app's too */
    public void testWhatAHandlerAddsThroughItsEventIsTakenOutOnClose() {
        Embedding embedding = TUIApp.runEmbedded(host, slot, () -> new TUIApp().setDefaultMainApplicationPanel().start());
        hostBus.idle();
        ConditionalEventHandler dialog = new KeyInputEventHandler(Keys.ESC_KEYSTROKE, (te) -> {});
        embedding.tuiApp().getEventBus().appendIdleEventHandler(new OnIdleEventEventHandler.OneTime(
                (te) -> te.getEventBus().prependEventHandler(dialog)));
        hostBus.idle();
        assertEquals("the dialog's handler, through the event's bus", 1, embedding.handlersOnHostBus());
        assertEquals(1, hostBus.handlers.size());

        embedding.close();
        assertTrue("closing took the dialog's handler off too", hostBus.handlers.isEmpty());
    }

    public void testATUIAppOutsideRunEmbeddedIsTheTerminalOne() {
        TUIApp.runEmbedded(host, slot, () -> new TUIApp().setDefaultMainApplicationPanel().start()).close();
        assertNotNull(new TUIApp().terminal());
    }

    public void testLaunchCodeThatThrowsLeavesNothingBehind() {
        RuntimeException failure = new RuntimeException("setup failed");
        try {
            TUIApp.runEmbedded(host, slot, () -> {
                TUIApp app = new TUIApp().setDefaultMainApplicationPanel();
                app.getEventBus().appendEventHandler(new KeyInputEventHandler(Keys.ESC_KEYSTROKE, (te) -> {}));
                app.start();
                throw failure;
            });
            fail("expected the launch code's exception");
        } catch (RuntimeException e) {
            assertSame(failure, e);
        }
        assertTrue(hostBus.handlers.isEmpty());
        assertTrue(slot.getAddedChildren().isEmpty());
        assertNotNull("not embedding any more", new TUIApp().terminal());
    }

    /**
     * a wrong Mizzen argument in an embedded app goes to the host as the exception: an app on its own exits on it,
     * but the process here is the host's
     */
    public void testAWrongArgumentGoesToTheHost() {
        try {
            TUIApp.runEmbedded(host, slot, () -> new TUIApp(new String[] { "theme=Nope" }).setDefaultMainApplicationPanel().start());
            fail("expected the wrong theme to fail");
        } catch (MizzenBadArgumentException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("Nope"));
        }
        assertTrue(slot.getAddedChildren().isEmpty());
        assertNotNull("not embedding any more", new TUIApp().terminal());
    }

    /** appReadsStdin in an embedded app does nothing: it reads no input of its own, the host's events reach it */
    public void testAppReadsStdinDoesNothingWhenEmbedded() {
        Embedding embedding = TUIApp.runEmbedded(host, slot, () -> new TUIApp().appReadsStdin().setDefaultMainApplicationPanel().start());
        assertEquals(1, slot.getAddedChildren().size());
        embedding.close();
    }

    public void testLaunchCodeMustMakeAndStartOneTUIApp() {
        assertFails("made no TUIApp", () -> {});
        assertFails("did not start", () -> new TUIApp().setDefaultMainApplicationPanel());
        assertFails("second TUIApp", () -> {
            new TUIApp().setDefaultMainApplicationPanel().start();
            new TUIApp();
        });
        assertTrue(hostBus.handlers.isEmpty());
        assertTrue(slot.getAddedChildren().isEmpty());
    }

    public void testTheTerminalIsTheHosts() {
        Embedding embedding = TUIApp.runEmbedded(host, slot, () -> new TUIApp().setDefaultMainApplicationPanel().start());
        try {
            embedding.tuiApp().getScreen();
            fail("an embedded app has no screen");
        } catch (UnsupportedOperationException expected) {
        }
        embedding.close();
    }

    /** one terminal: a second TUIApp starting on it fails (pointing at runEmbedded) until the first terminates */
    public void testOnlyOneTUIAppAtATimeHasTheTerminal() {
        TerminalApp first = new TUIApp().terminal();
        TerminalApp second = new TUIApp().terminal();
        TerminalApp.claimTheTerminal(first);
        try {
            TerminalApp.claimTheTerminal(first);          // the same one again: fine
            try {
                TerminalApp.claimTheTerminal(second);
                fail("a second TUIApp got the terminal");
            } catch (IllegalStateException expected) {
                assertTrue(expected.getMessage().contains("runEmbedded"));
            }
            TerminalApp.releaseTheTerminal(second);       // not its to release: no effect
            try {
                TerminalApp.claimTheTerminal(second);
                fail("released by the wrong TUIApp");
            } catch (IllegalStateException expected) {
            }
            // an embedded TUIApp is not a terminal one: fine while the first has the terminal
            TUIApp.runEmbedded(host, slot, () -> new TUIApp().setDefaultMainApplicationPanel().start()).close();
        } finally {
            TerminalApp.releaseTheTerminal(first);
        }
        TerminalApp.claimTheTerminal(second);              // free again
        TerminalApp.releaseTheTerminal(second);
    }

    private void assertFails(String messagePart, Embedding.Launch launch) {
        try {
            TUIApp.runEmbedded(host, slot, launch);
            fail("expected a failure: " + messagePart);
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(messagePart));
        }
    }

    /** of(component): the app whose main panel is first above it - an embedded app's own, inside the host's */
    public void testOfFindsTheAppAComponentIsOn() {
        Composite hostPanel = new Composite(new Dimension.Simple(20, 60));
        hostPanel.add(slot);
        host.setMainApplicationPanel(hostPanel);
        TextComponent onTheHost = new TextComponent("host's");
        hostPanel.add(onTheHost);
        Embedding embedding = TUIApp.runEmbedded(host, slot, () -> new TUIApp().setDefaultMainApplicationPanel().start());
        TextComponent onTheExample = new TextComponent("example's");
        embedding.tuiApp().getMainApplicationPanel().add(onTheExample);

        assertSame(embedding.tuiApp(), TUIApp.of(onTheExample));
        assertSame(host, TUIApp.of(onTheHost));
        assertNull("on no screen", TUIApp.of(new TextComponent("nowhere")));
    }

    /** Dialog.show(component): over the embedded app's own panel, on its own bus - so closing it takes the dialog too */
    public void testADialogShownFromAComponentBelongsToItsApp() {
        Embedding embedding = TUIApp.runEmbedded(host, slot, () -> new TUIApp().setDefaultMainApplicationPanel().start());
        hostBus.idle();
        TextComponent onTheExample = new TextComponent("example's");
        ChildComponentManager<?> examplePanel = embedding.tuiApp().getMainApplicationPanel();
        examplePanel.add(onTheExample);
        int before = embedding.handlersOnHostBus();

        Dialog dialog = Dialog.info("Saved.").ok().show(onTheExample);
        assertTrue(dialog.isOpen());
        assertEquals("its modal handler is the example's", before + 1, embedding.handlersOnHostBus());
        assertNotNull("it is on the example's panel", examplePanel.findComponentByName("dialog"));

        embedding.close();
        assertTrue("nothing of it left on the host's bus", hostBus.handlers.isEmpty());
    }

    public void testShowFromAComponentOnNoScreenFails() {
        try {
            Dialog.info("Saved.").ok().show(new TextComponent("nowhere"));
            fail("on no screen");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("show(app)"));
        }
    }

    /** an embedded app with no theme of its own: its components take the host's - its theme crosses into what it runs */
    public void testAnEmbeddedAppTakesItsHostsTheme() {
        Composite hostPanel = new Composite(new Dimension.Simple(20, 60));
        hostPanel.add(slot);
        host.setMainApplicationPanel(hostPanel);
        host.setTheme(Theme.CLASSIC);
        Embedding embedding = TUIApp.runEmbedded(host, slot, () -> new TUIApp().setDefaultMainApplicationPanel().start());
        TextComponent onTheExample = new TextComponent("example's");
        embedding.tuiApp().getMainApplicationPanel().add(onTheExample);
        try {
            assertSame(Theme.CLASSIC, onTheExample.getTheme());
            embedding.tuiApp().setTheme(Theme.LIGHT);
            assertSame("its own, once it has one", Theme.LIGHT, onTheExample.getTheme());
        } finally {
            host.setTheme(null);
        }
    }
}

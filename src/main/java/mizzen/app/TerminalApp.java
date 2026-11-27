package mizzen.app;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

import mizzen.components.ChildComponentManager;
import mizzen.components.Component;
import mizzen.components.legacy.ComponentInspectorLegacy;
import mizzen.components.CompositeWithFocusManager;
import mizzen.components.HasName;
import mizzen.components.WindowFrame;
import mizzen.components.composite.Composite;
import mizzen.components.modal.Dialog;
import mizzen.components.scroll.FindScrollToViewHandler;
import mizzen.controlcodes.ControlCode;
import mizzen.controlcodes.color.Color;
import mizzen.core.Canvas;
import mizzen.core.FullScreenMode;
import mizzen.core.TerminalScreen;
import mizzen.core.ScreenCanvasBackend;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventBus;
import mizzen.events.EventBusImpl;
import mizzen.events.EventHandler;
import mizzen.events.OnIdleEventEventHandler;
import mizzen.events.OnRequestUpdateCanvasEventHandler;
import mizzen.events.OnResizeEventHandler;
import mizzen.events.OnTerminateEventHandler;
import mizzen.events.RepaintWhenDirty;
import mizzen.events.RequestUpdateCanvasEvent;
import mizzen.events.TerminalEvent;
import mizzen.events.TerminalEvent.IS_Event_TYPE;
import mizzen.events.TerminalEvent.TYPE;
import mizzen.events.focus.DefaultFocusManager;
import mizzen.events.focus.FocusManager;
import mizzen.events.keyboard.InputEventsProducer;
import mizzen.events.keyboard.KeyInputEventHandler;
import mizzen.events.keyboard.KeyStroke;
import mizzen.events.keyboard.Keys;
import mizzen.events.mouse.MouseEventOrchestrator;
import mizzen.events.resize.TerminalResizeDetection;
import mizzen.examples.TestsCommon;
import mizzen.geom.CanResize;
import mizzen.geom.Dimension;
import mizzen.geom.position.Position;
import mizzen.util.ElapsedTime;
import mizzen.util.Stty;

/**
 * TUIApp's work when it owns the terminal: raw mode, the canvas, the screen, the event bus, mouse,
 * CTRL-C, resizes. The public TUIApp holds one and forwards to it (see TUIAppInterface).
 * <p/>
 * owner: the TUIApp it works for - what callbacks and names see (a setup lambda gets a TUIApp).
 */
final class TerminalApp implements TUIAppInterface {

    private final TUIApp owner;


    EventBus eventBus;
    Canvas master_canvas;
    TerminalScreen screen;
    Function<TUIApp, Boolean> updateCanvas;
    BiConsumer<TUIApp, TerminalEvent<?>> exceptionHandler = new DefaultExceptionAction();
    Exception lastException = null;
    Consumer<TUIApp> terminateAction = new DefaultTerminateAction();
    MouseEventOrchestrator mouseEventOchestrator;
    
    Consumer<TUIApp> onReadyStartAction = null;
    BiConsumer<TUIApp, Dimension> onResizeAction = null;

    /** How long the terminal's size must stay the same before a resize is handled: one redraw for a window dragged. */
    static final int RESIZE_SETTLE_MILLIS = 200;
    private int resizesSeen = 0;                       // resize events so far: only the latest is handled, once settled
    private Dimension terminalSizeDrawnFor = null;     // the terminal's size the screen was last drawn for; null: not yet
    
    String confirmApplicationExitMessage = null;  

    Runnable refreshCanvasIfModifiedAction;

    KeyStroke terminateAppHotKey = Keys.CTRL_C_KEYSTROKE;
    KeyInputEventHandler terminateAppHotKeyEventHandler;

    KeyStroke noGraphicsToggleHotKey = Keys.CTRL_X_KEYSTROKE;
    
    ChildComponentManager<?> mainApplicationPanel;
    Component<?>  rootPanelForMouseEvents;   // usually rootPanelForMouseEvents and mainApplicationPanel are the same
    
    WindowFrame inspectorWindowFrame;

    InputEventsProducer eventsProducer = null;
    
    boolean verifyFocusables = true;

    // root focus manager TUIApp builds itself when the main panel is not a focus manager. Created once
    // (also before start, so settings such as setInitialFocus can be given to it) and filled at start.
    private DefaultFocusManager builtRootFocusManager;
    
    // reads what the terminal sends from stdin: the usual case. Named, so appReadsStdin can tell it from an app's own
    private static final Function<EventBus, InputEventsProducer> FROM_STDIN = (eventBus)-> {
        try {
            return new InputEventsProducer(eventBus);
        } catch (UnsupportedEncodingException e) {
            throw new RuntimeException(e);
        }
    };

    // reads what the terminal sends from /dev/tty: for an app whose stdin is its data (appReadsStdin)
    private static final Function<EventBus, InputEventsProducer> FROM_TTY = (eventBus)-> {
        try {
            return InputEventsProducer.fromTty(eventBus);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    };

    Function<EventBus, InputEventsProducer> inputEventsProducerBuilder = FROM_STDIN;

    boolean useMouse = true;

    boolean started = false;

    // full screen (alternate screen) or inline - null until set, or until start() decides by size
    Boolean fullScreen = null;

    TerminalApp(TUIApp owner, Function<EventBus, InputEventsProducer> inputEventsProducerBuilder) {
        this(owner);
        this.inputEventsProducerBuilder = inputEventsProducerBuilder;
    }

    TerminalApp(TUIApp owner) {
        this.owner = owner;
    }

    /**
     * This app reads its own stdin: what the terminal sends is read from /dev/tty, and raw mode is set and restored
     * there (see TUIApp.appReadsStdin). Before start only; fails, saying why and how to fix it, after start, with an
     * InputEventsProducer of the app's own, or when there is no terminal to read.
     */
    void appReadsStdin() {
        if (started) {
            throw new IllegalStateException(String.join("\n",
                "appReadsStdin() was called after start().",
                "",
                "  start() has already set up the terminal: it is reading the terminal's input (keys, mouse, the",
                "  terminal's replies) from stdin, and set raw mode by it. Changing where that input comes from now",
                "  would leave the app reading the wrong one.",
                "",
                "  To fix it, call appReadsStdin() where the TUIApp is made, before start():",
                "      new TUIApp(args)",
                "              .appReadsStdin()",
                "              .setOnReadyStart((tApp) -> { ... })",
                "              .start();"));
        }
        if (eventsProducer != null) {
            throw new IllegalStateException(String.join("\n",
                "appReadsStdin() was called after getEventBus().",
                "",
                "  Making the event bus also made its reader of the terminal's input, and that reader reads stdin.",
                "  Changing where the input comes from now would leave it reading the wrong one.",
                "",
                "  To fix it, call appReadsStdin() first, where the TUIApp is made:",
                "      TUIApp tApp = new TUIApp(args).appReadsStdin();",
                "      EventBus bus = tApp.getEventBus();"));
        }
        if (inputEventsProducerBuilder != FROM_STDIN && inputEventsProducerBuilder != FROM_TTY) {
            throw new IllegalStateException(String.join("\n",
                "appReadsStdin() can't be used with your own InputEventsProducer.",
                "",
                "  This TUIApp was made with TUIApp(inputEventsProducerBuilder, ...), so it reads the terminal's input",
                "  (keys, mouse, the terminal's replies) through the InputEventsProducer your builder makes.",
                "",
                "  appReadsStdin() says stdin is this app's data (cat notes.md | app). For that, Mizzen must make the",
                "  InputEventsProducer itself, reading from /dev/tty instead of stdin - which would replace yours.",
                "  Rather than drop your builder without telling you, it stops here.",
                "",
                "  To fix it, keep one of the two:",
                "    - use new TUIApp(args).appReadsStdin(): Mizzen reads the terminal from /dev/tty;",
                "    - or keep your builder, drop appReadsStdin(), and have your builder make",
                "          InputEventsProducer.fromTty(eventBus)",
                "      and call Stty.terminalIsTty() before start(), so raw mode is set and restored on /dev/tty."));
        }
        try {
            new FileInputStream(InputEventsProducer.TTY).close();
        } catch (IOException none) {
            throw new IllegalStateException(String.join("\n",
                "appReadsStdin(): there is no terminal to read (" + InputEventsProducer.TTY + ": " + none.getMessage() + ").",
                "",
                "  appReadsStdin() reads the terminal's input (keys, mouse) from " + InputEventsProducer.TTY + ", the terminal",
                "  this program runs in, because stdin is the app's data. This program has none: it was started",
                "  without a terminal - from cron, a service, or docker run without -t.",
                "",
                "  To fix it, run the program in a terminal (for docker: docker run -it)."), none);
        }
        Stty.terminalIsTty();
        inputEventsProducerBuilder = FROM_TTY;
    }

    public TerminalApp initFromArgs(String[] args) {
        screen = TestsCommon.getTerminalScreenForTesting(args);
        master_canvas = TestsCommon.getMasterCanvasForTesting(screen);
        master_canvas.setEmptyChar(' ');
        return this;
    }

    public Dimension getDimensions() {
        return getCanvas().asRectangle();
    }
    
    /**
     * Which component gets keyboard focus when the app starts (default: the first focusable one).
     * Stored by the application's root focus manager, not by TUIApp.
     */
    public TerminalApp setInitialFocus(Component<?> component) {
        configureRootFocusManager(fm -> fm.setInitialFocus(component));
        return this;
    }

    /**
     * true (default): focus goes to the initial component when the app starts, so TAB and typing work
     * without clicking first. false: nothing has focus until the user clicks something.
     * Stored by the application's root focus manager, not by TUIApp.
     */
    public TerminalApp setAutoFocus(boolean autoFocus) {
        configureRootFocusManager(fm -> fm.setAutoFocus(autoFocus));
        return this;
    }

    // the application's root focus manager: the main panel itself if it manages focus (e.g. the
    // default panel), otherwise the one TUIApp builds
    private void configureRootFocusManager(java.util.function.Consumer<DefaultFocusManager> configure) {
        Object root = getMainApplicationPanel() instanceof FocusManager ? getMainApplicationPanel()
                                                                        : getBuiltRootFocusManager();
        if (!DefaultFocusManager.applyIfDefaultFocusManager(root, configure)) {
            throw new IllegalStateException("The main application panel's focus manager is not a DefaultFocusManager - cannot configure it");
        }
    }

    private DefaultFocusManager getBuiltRootFocusManager() {
        if (builtRootFocusManager == null) {
            builtRootFocusManager = new DefaultFocusManager().setNameFromOwner(getMainApplicationPanel());
        }
        return builtRootFocusManager;
    }

    public TerminalApp verifyFocusables(boolean verifyFocusables) {
        this.verifyFocusables = verifyFocusables;
        return this;
    }

    public Canvas getCanvas() {
        if (master_canvas == null) {
            throw new NullPointerException("Canvas not initialized.\n  Need to first call initFromArgs(args) or new TUIApp(args)");
        }
        return master_canvas;
    }

    public TerminalScreen getScreen() {
        return screen;
    }

    public EventBus getEventBus() {

        if (eventBus == null) {
            makeEventBus();
        }
        return eventBus;
    }

    public void runUIAction(Runnable task) {
        getEventBus().appendEventHandler(new OnIdleEventEventHandler.OneTime(
                ()-> {
                    task.run();
                    doRefreshCanvasIfModified();
                }
        ));
    }

    public TerminalApp setMainApplicationPanel(ChildComponentManager<?> mainApplicationPanel) {

        if (started) {
            throw new IllegalStateException("You must only call setMainApplicationPanel() before calling setOnReadyStart() and before calling start()");
        }
        applicationFocusManager = null;                 // one made for an earlier panel no longer applies

        // make sure size is not too large
        if ( ! this.getCanvas().asRectangle().contains(mainApplicationPanel)) {
            if (mainApplicationPanel instanceof CanResize) {
                Dimension newDimension = new Dimension.Simple(Math.min(mainApplicationPanel.getHeight(), getCanvas().getHeight()),
                                                              Math.min(mainApplicationPanel.getWidth() , getCanvas().getWidth()));
                ((CanResize)mainApplicationPanel).resize(newDimension);
            } else {
                throw new IllegalStateException("You have attempted to assign a mainApplicationPanel "
                                                + "that is larger than the canvas and does not implement CanResize. "
                                                + "Class = " + mainApplicationPanel.getClass().getName());
            }
        }

        this.mainApplicationPanel = mainApplicationPanel;

        HasName.UTIL.setDefaultNameFromParentObject(this.mainApplicationPanel, owner, "mainPanel");
        
        return this;
    }
    
    public TerminalApp setDefaultMainApplicationPanel() {
        return setMainApplicationPanel(  new CompositeWithFocusManager()
                                                 .setBounds(this.getCanvas())
                                                 .setEmptyChar(this.getCanvas().getEmptyChar()));
    }

    public ChildComponentManager<?> getMainApplicationPanel() {
        if (this.mainApplicationPanel == null) {
            throw new NullPointerException("\n\nError calling getMainApplicationPanel():\n"+
                                           "  mainApplicationPanel is not yet defined.\n"+
                                           "   You must first call either ..\n"+
                                           "      1) setMainApplicationPanel(..) ..\n"+
                                           "        or ..\n"+
                                           "      2) setDefaultMainApplicationPanel()\n"
                                           );
                                            
        }
        return this.mainApplicationPanel;
    }

    public Component<?> findFirstComponentForCondition(Function<Component<?>, Boolean> condition) {
        return getMainApplicationPanel().findFirstComponentForCondition(condition);
    }

    public Component<?> findComponentByName(String name) {
        return getMainApplicationPanel().findComponentByName(name);
    }

    public <T> T findComponentByName(String name, Class<T> clazz) {
        return getMainApplicationPanel().findComponentByName(name, clazz);
    }

    public TerminalApp confirmOnExit(String confirmApplicationExitMessage) {
        if (this.mainApplicationPanel == null) {
            throw new IllegalStateException("Cannot call confirmOnExit() yet!\n  First call TUIApp.setMainApplicationPanel(..) or .. TUIApp.setDefaultMainApplicationPanel()");
        }
        this.confirmApplicationExitMessage = confirmApplicationExitMessage;
        return this;
    }

    public TerminalApp confirmOnExit() {
        return this.confirmOnExit("Exit application?");
    }

    public KeyInputEventHandler getTerminateAppHotKeyEventHandler() {
        return terminateAppHotKeyEventHandler;
    }
    
    public Function<TUIApp, Boolean> getUpdateCanvas() {
        return this.updateCanvas;
    }

    public void setUpdateCanvas(Function<TUIApp, Boolean> updateCanvas) {
        this.updateCanvas = updateCanvas;
    }

    public void setTerminateHandler(Consumer<TUIApp> terminateAction) {
        this.terminateAction = terminateAction;
    }

    public TerminalApp setOnReadyStart(Consumer<TUIApp> onReadyStartAction) {
        this.onReadyStartAction = onReadyStartAction;
        return this;
    }

    public TerminalApp setOnResizeAction(BiConsumer<TUIApp, Dimension> resizeAction) {
        this.onResizeAction = resizeAction;
        return this;
    }

    public TerminalApp appendOnResizeAction(BiConsumer<TUIApp, Dimension> resizeAction) {

        BiConsumer<TUIApp, Dimension> previousOnResizeAction =   this.getResizeAction()!=null ? this.getResizeAction() : (t,s)->{};

        setOnResizeAction((tApp,size)->{
            previousOnResizeAction.accept(tApp, size);
            resizeAction.accept(tApp, size);
        });

        return this;
    }

    public BiConsumer<TUIApp, Dimension> getResizeAction() {
        return this.onResizeAction;
    }

    /**
     * Makes the event bus and its reader of the terminal, which raises the bus's idle events between reads: they run
     * eventBus.asynch(..) tasks, so the bus works from here, before start(). An app may take the bus before start()
     * (getEventBus), to build its components on the bus thread and measure them before it sets the canvas size, as an
     * inline screen does:
     * <pre>
     *     EventBus bus = tApp.getEventBus();           // the bus works; the terminal stays in cooked mode
     *     bus.asynch((te) -&gt; buildParts(tApp));        // runs now, on the bus thread
     *     tApp.setCanvasSize(rowsNeeded, width).start();
     * </pre>
     * The terminal is not switched to raw mode here: startRawMode does it, in start().
     */
    private void makeEventBus() {
        eventBus = new EventBusImpl();
        try {
            this.eventsProducer = inputEventsProducerBuilder.apply(eventBus);
        } catch (Exception e) {
            eventBus.stopConsuming();
        }
    }

    /**
     * Switches the terminal to raw mode, through its reader (InputEventsProducer.startRawMode). Called only from
     * startOnTheTerminal, after the screen mode's takeOverTerminal has painted once (in cooked mode, so an inline
     * screen's newlines scroll the terminal) and registered the shutdown hook that gives the terminal back. So raw
     * mode never starts without that hook in place, and an app that fails before start() leaves the terminal as it
     * found it.
     * <p/>
     * Only raw mode waits for start(), not the reader: the reader also keeps the bus's idle events going, which run
     * asynch tasks, and an app that builds its screen on the bus before start() needs them (see makeEventBus).
     */
    private void startRawMode() {
        if (eventsProducer != null) {
            eventsProducer.startRawMode();
        }
    }

    public void setIdleEventStarvationLimit(int interval) {
        if (this.eventsProducer == null) {
            throw new IllegalStateException("ERROR in setIdleEventStarvationLimit()!  You cannot call setIdleEventStarvationLimit() until InputEventsProducer has been created.  Make the call in the onReadyStartAction callback. ");
        }
        this.eventsProducer.setIdleEventStarvationLimit(interval);
    }

    public TerminalApp setCanvasSize(Dimension size) {
        Canvas canvas = getCanvas();
        Dimension curSize = canvas.asRectangle();
        if (this.started && !size.contains(curSize)) { // new size is smaller - so clear
            if (canvas.segmentsSize() > 0) {
                canvas.clearCanvas();
                canvas.refresh();
            }
        }
        canvas.setSize(size.getHeight(), size.getWidth());
        if (this.started) {
            canvas.refresh();
        }
        return this;
    }

    public TerminalApp setCanvasSize(int height, int width) {
        Dimension desiredDimension = new Dimension.Simple(height, width);
        Dimension terminalDimension = TestsCommon.terminalSize();
        return setCanvasSize(terminalDimension.contains(desiredDimension)?desiredDimension:terminalDimension);
    }

    boolean canvasClearedAndNowEmpty = true;

    public TerminalApp clearCanvas() {
        getCanvas().clearCanvas();
        canvasClearedAndNowEmpty = true;
        return this;
    }

    public TerminalApp setEmptyChar(char emptyChar) {
        this.getCanvas().setEmptyChar(emptyChar);
        return this;
    }

    public char getEmptyChar() {
        return this.getCanvas().getEmptyChar();
    }

    public TerminalApp setEmptyColors(Color emptyColor) {
        this.getCanvas().setEmptyColors(emptyColor);
        return this;
    }

    public Color getEmptyColor() {
        return this.getCanvas().getEmptyColor();
    }

    private void makeRefreshCanvasIfModifiedAction() {
        refreshCanvasIfModifiedAction = () -> {
            boolean canvasRefreshRequired = (updateCanvas == null) ? true : updateCanvas.apply(owner);
            if (canvasRefreshRequired) {
                canvasClearedAndNowEmpty = false;
                getCanvas().refresh();
            }
        };
    }

    public void doRefreshCanvasIfModified() {
        if (this.refreshCanvasIfModifiedAction == null) {
            makeRefreshCanvasIfModifiedAction();
        }
        refreshCanvasIfModifiedAction.run();
    }

    // this gets call when user hits terminate app hot key -- usually CTRL-C
    private void onClick_terminateAppHotKey(TerminalEvent<?> te) {
        EventHandler raiseTerminateEvent = (e)-> e.getEventBus().raiseEvent(new TerminalEvent<Void>(e.getEventBus(), TYPE.TERMINATE, null));
        if (this.confirmApplicationExitMessage != null) {
            // confirm application exit
            // the bus taken now: te (the CTRL-C) is over by the time Yes is pressed, and an event over has no bus
            EventBus bus = te.getEventBus();
            Dialog.question(this.confirmApplicationExitMessage).title(" Yes / No ")
                  .button("yes", "Yes", (d) -> bus.raiseEvent(new TerminalEvent<Void>(bus, TYPE.TERMINATE, null))).key(KeyStroke.caseInsensitive('y'))
                  .cancel("No", (d) -> { }).key(KeyStroke.caseInsensitive('n'))      // Esc says No too
                  .show(bus, this.mainApplicationPanel);
        } else {
            // kill the app by signaling to interested handlers that we are going down
            raiseTerminateEvent.handle(te);
        }
    }

    /**
     * Draws the whole screen again for the terminal's new size, once it has stopped changing: the app's resize action
     * first (it may give the canvas a new size, up to the terminal's), then the screen mode's preparation (an inline
     * screen whose width changed starts again at the terminal's top), then everything drawn again and sent whole.
     * <p/>
     * After a resize the terminal can't be trusted to show what was last sent (it may have re-wrapped or cut lines),
     * and the canvas may have been emptied by a new size. So the whole frame is sent (the backend's full update, not
     * only what changed) and the main panel is marked dirty, so the usual repaint draws everything, whether or not
     * anything on it changed.
     */
    private void resizedTo(Dimension size) {
        if (onResizeAction != null) {
            onResizeAction.accept(owner, size);
        }
        if ( ! size.contains( getCanvas() )) {
            // a canvas bigger than the terminal (the app's resize action didn't make it fit) would mess up the output
            master_canvas.setSize( size.getHeight(), size.getWidth() );
        }
        boolean widthChanged = terminalSizeDrawnFor == null || terminalSizeDrawnFor.getWidth() != size.getWidth();
        terminalSizeDrawnFor = new Dimension.Simple(size);
        screen.getScreenMode().afterResize(widthChanged);
        if (getCanvas().getCanvasBackend() instanceof ScreenCanvasBackend) {
            ((ScreenCanvasBackend) getCanvas().getCanvasBackend()).fullUpdateOnNextRefresh();
        }
        if (mainApplicationPanel instanceof Component) {
            ((Component<?>) mainApplicationPanel).markAsDirty();
        }
        eventBus.raiseEvent(new RequestUpdateCanvasEvent(owner));
    }

    /** mouse handling is on by default - this is only needed after disableMouseHandling() */
    public TerminalApp enableMouseHandling() {
        this.useMouse = true;
        return this;
    }

    /**
     * Turn mouse handling off (it is on by default): the terminal then keeps the mouse for itself,
     * e.g. so the user can select and copy text. Call before start().
     */
    public TerminalApp disableMouseHandling() {
        this.useMouse = false;
        return this;
    }

    public TerminalApp enableMouseHandling(Component<?> rootPanelForMouseEvents) {
        this.useMouse = true;
        this.rootPanelForMouseEvents = rootPanelForMouseEvents;
        return this;
    }

    public TerminalApp enableComponentInspector() {
        return enableComponentInspector(null);
    }
    
    public TerminalApp enableComponentInspector(KeyStroke toggleKey) {
        if (toggleKey == null) {
            toggleKey = Keys.CTRL_D_KEYSTROKE;
        }

        // Add a hotkey to toggle the visibility of the inspector window
        KeyInputEventHandler inspectorToggleHandler = new KeyInputEventHandler(toggleKey, (te) -> {
            if (inspectorWindowFrame != null) {
                String inspectorName = HasName.UTIL.getName(this.inspectorWindowFrame);
                if (this.findComponentByName(inspectorName) == null) {
                    Position startPos = ((Component<?>)getMainApplicationPanel())
                                                       .getPreferredRectangleForLayout()
                                                       .centered(inspectorWindowFrame);
                    getMainApplicationPanel().add(startPos, inspectorWindowFrame);
                } else {
                    getMainApplicationPanel().remove(inspectorWindowFrame);
                }
                te.getEventBus().raiseEvent(new RequestUpdateCanvasEvent(owner));
            } else {
                // First time request, so create a WindowFrame wrapping the ComponentInspectorLegacy
                if (this.inspectorWindowFrame == null) {
                    this.inspectorWindowFrame = ComponentInspectorLegacy.resizableInspector(owner);
                    HasName.UTIL.setDefaultNameFromParentObject(this.inspectorWindowFrame, owner, "ComponentInspector");
                    te.getEventBus().raiseEvent(new RequestUpdateCanvasEvent(owner));
                }
            }
        });

        // first on the bus: app-wide, whatever has focus (a focused component may take every key)
        getEventBus().prependEventHandler(inspectorToggleHandler);

        return this;
    }
    
    
    // The app's focus manager, once found or made: kept here, so asking for it again reads a field. It used to be looked
    // up each time among the event bus's handlers, which are the bus thread's working list: start-up read them from
    // the main thread while the bus thread changed them (ConcurrentModificationException, seen in native builds).
    private volatile FocusManager applicationFocusManager;
    private final Object makingTheFocusManager = new Object();      // so two threads asking at once make only one

    /**
     * Returns the app's focus manager: the main panel's (made and put on the event bus the first time it is asked
     * for), or the one the app put on the bus itself. Safe from any thread.
     */
    public FocusManager getApplicationFocusManager() {
        return getApplicationFocusManager(verifyFocusables);
    }

    /**
     * As getApplicationFocusManager(), checking the paths to the focusable components when it is made, if
     * verifyFocusables.
     */
    FocusManager getApplicationFocusManager(boolean verifyFocusables) {
        FocusManager known = applicationFocusManager;
        if (known != null) {
            return known;
        }
        synchronized (makingTheFocusManager) {
            if (applicationFocusManager == null) {
                applicationFocusManager = findOrMakeApplicationFocusManager(verifyFocusables);
            }
            return applicationFocusManager;
        }
    }

    /**
     * Finds the app's focus manager on the event bus, or makes it from the main panel and puts it there. Called once,
     * by getApplicationFocusManager.
     */
    private FocusManager findOrMakeApplicationFocusManager(boolean verifyFocusables) {

        if (TerminalApp.this.eventBus == null) {
            //throw new IllegalStateException("TUIApp.getApplicationFocusManager() ERROR!.  Cannot call getApplicationFocusManager() before the eventbus has been created!");
            getEventBus();
        }
        FocusManager mainFocusManager = null;
        boolean addToEventBusRequired = false;
        
        if (this.getMainApplicationPanel() != null && this.getMainApplicationPanel() instanceof FocusManager) {
            mainFocusManager = (FocusManager) this.getMainApplicationPanel();
            final FocusManager focusManageToSearchFor = mainFocusManager;
            addToEventBusRequired = null == TerminalApp.this.eventBus.findFirstEventHandlerOfType((cH) -> cH == focusManageToSearchFor );
        } else {
            // main panel is not a focus manager so let's look for the first one on the eventbus and use it
            mainFocusManager = (FocusManager) TerminalApp.this.eventBus.findFirstEventHandlerOfType((cH) -> cH instanceof FocusManager );
        }

        if (mainFocusManager != null) {
            if (addToEventBusRequired) {
                return buildAndAttachFocusManager(verifyFocusables);
            }
            return mainFocusManager;
        }
        return buildAndAttachFocusManager(verifyFocusables);
    }
    
    private FocusManager buildAndAttachFocusManager(boolean verifyFocusables) {
        FocusManager mainFocusManager = FocusManager.UTIL.buildFocusManagerFromComponent(TerminalApp.this.getMainApplicationPanel(),
                                                                                         TerminalApp.this.getEventBus(),
                                                                                         ()->getBuiltRootFocusManager());
        if (mainFocusManager != null) {
            HasName.UTIL.setDefaultNameFromParentObject(mainFocusManager, owner, "mainFocusManager");
            TerminalApp.this.getEventBus().appendEventHandler(  mainFocusManager );
        }

     // sanity test
        if (verifyFocusables) {
            FocusManager.UTIL.verifyPathsToFocusables(mainFocusManager, (Component<?>) TerminalApp.this.getMainApplicationPanel());
        }
        return mainFocusManager;
    }

    // the TerminalApp that has the terminal: from start() until it terminates. There is one terminal,
    // so a second TerminalApp starting meanwhile is a mistake - a TUIApp meant to run inside another
    // is started through TUIApp.runEmbedded, which makes it an EmbeddedApp, not a TerminalApp.
    private static TerminalApp hasTheTerminal;

    static synchronized void claimTheTerminal(TerminalApp app) {
        if (hasTheTerminal != null && hasTheTerminal != app) {
            throw new IllegalStateException("A TUIApp is already running on this terminal - there can be only one.\n"
                                            + "  To run a TUIApp inside another, start it with TUIApp.runEmbedded(host, panel, launch).");
        }
        hasTheTerminal = app;
    }

    static synchronized void releaseTheTerminal(TerminalApp app) {
        if (hasTheTerminal == app) {
            hasTheTerminal = null;
        }
    }

    public void start() {
        claimTheTerminal(this);
        try {
            startOnTheTerminal();
        } catch (RuntimeException e) {
            // A start that failed part way must still end the program: the event bus (and the keyboard reader, which
            // stops with it) would otherwise keep the JVM running with the terminal in raw mode, and the exception
            // would end only the main thread. Stopped, the JVM ends, and the screen mode's shutdown hook gives the
            // terminal back (mouse modes off, cursor shown, raw mode off).
            if (eventBus != null) {
                eventBus.stopConsuming();
            }
            releaseTheTerminal(this);
            throw e;
        }
    }

    public TerminalApp setFullScreen(boolean fullScreen) {
        if (started) {
            throw new IllegalStateException("setFullScreen(..) must be called before start()");
        }
        this.fullScreen = fullScreen;
        return this;
    }

    public boolean isFullScreen() {
        return Boolean.TRUE.equals(fullScreen);
    }

    // the canvas is the terminal's size (as it is unless the app set a smaller one)
    private boolean canvasFillsTheTerminal() {
        Dimension terminal = TestsCommon.terminalSize();
        return getCanvas().getHeight() >= terminal.getHeight() && getCanvas().getWidth() >= terminal.getWidth();
    }

    private void startOnTheTerminal() {

        if (fullScreen == null) {
            setFullScreen(canvasFillsTheTerminal());
        }
        if (fullScreen) {
            screen.setScreenMode(new FullScreenMode(screen));
        }

        this.started = true;

        // before raw mode (startRawMode() below): inline, the first paint makes room below the prompt;
        // full screen, the terminal switches to its alternate screen
        screen.getScreenMode().takeOverTerminal(getCanvas());
        terminalSizeDrawnFor = TestsCommon.terminalSize();      // a resize later compares its width with this

        // Every write this start-up makes on the main thread comes here, before the event bus thread can draw: from
        // setWritingThread below, only that thread writes to the terminal. Keep it so. The mouse-mode codes used to be
        // written after the bus had started, and the two threads then used TerminalScreen's queue at once
        // (ConcurrentModificationException, seen in a native build, where the bus starts without the JVM's delay).
        screen.add(ControlCode.HIDE_CURSOR);
        if (useMouse) {
            MouseEventOrchestrator.enableMouseMode(screen);
        } else {
            MouseEventOrchestrator.disableAllMouseModes(screen);
        }
        screen.refresh();

        if (this.eventBus == null) {
            makeEventBus();
        }
        startRawMode();                                 // raw mode only now, with the hand-back hook registered
        // from here the terminal is the event bus thread's: a write from another thread is reported (TerminalScreen)
        if (eventBus instanceof EventBusImpl) {
            final EventBus bus = eventBus;
            screen.setWritingThread(((EventBusImpl) eventBus).getThread(),
                                    (task) -> bus.appendEventHandler(new OnIdleEventEventHandler.OneTime(task)));
        }

        mouseEventOchestrator = new MouseEventOrchestrator(screen, getCanvas(), eventBus);

        if (useMouse) {
            mouseEventOchestrator.registerMouseHandler();          // the codes went out above: this writes nothing
            if (rootPanelForMouseEvents == null) {
                if (mainApplicationPanel != null && mainApplicationPanel instanceof Component) {
                    rootPanelForMouseEvents = (Component<?>)mainApplicationPanel;
                }
            }

            if (rootPanelForMouseEvents != null) {
                mouseEventOchestrator.appendApplicationMouseEventToClickable(rootPanelForMouseEvents, null);
            }

        }

        // first on the bus, so it works whatever has focus (a focused component may take every key)
        terminateAppHotKeyEventHandler = new KeyInputEventHandler(terminateAppHotKey, (te) -> onClick_terminateAppHotKey(te) );
        eventBus.prependEventHandler(terminateAppHotKeyEventHandler);

        // the application's focus manager goes on the bus before the application's setup code
        // (setOnReadyStart) adds its own handlers: a key goes to the focused component and what it is
        // inside first; an app-wide key handler added by the application gets only the keys nobody
        // there used (as an accelerator should). CTRL-C (above) stays first.
        if (mainApplicationPanel instanceof FocusManager) {
            getApplicationFocusManager();
        }

        makeRefreshCanvasIfModifiedAction();

        // if updateCanvas not specified by client app, then let's try to make our own
        if (updateCanvas == null && mainApplicationPanel != null && mainApplicationPanel instanceof Component) {
            Component<?> __mainPanel = (Component<?>) mainApplicationPanel;

            this.setUpdateCanvas((tApp)->{
                
                boolean dirty = __mainPanel.isDirty() ||
                                canvasClearedAndNowEmpty ||
                                (getCanvas().isEmpty() && !__mainPanel.getSegmentsBuffer().isEmpty());
                
                if ( ! dirty) {
                    return false; // false means no GUI update required
                }

                ElapsedTime canvasUpdateTime = ElapsedTime.start();

                tApp.getCanvas().clearAndAddComponentSegments( __mainPanel );

                // Logging.info("Canvas.addComponentSegments() time: " + canvasUpdateTime.toString());
 
                return true; // true means updated
            });
        }

        Runnable updateThenForceRefresh = () -> {
            updateCanvas.apply(owner);
            getCanvas().refresh();
        };

        if (noGraphicsToggleHotKey != null) {
            // TODO: -move addNoGraphicsToggleEvent(..) outside of testsCommon
            TestsCommon.addNoGraphicsToggleEvent(eventBus, screen, updateThenForceRefresh);
        }

        eventBus.appendEventHandler(master_canvas.asShowCursorEventHandler());
        eventBus.appendEventHandler(master_canvas.asHideCursorEventHandler());

        // setup event handlers to deal with terminal resizes
        TerminalResizeDetection.initiate(screen, eventBus);

        if (this.updateCanvas != null) {
            eventBus.appendEventHandler(new OnRequestUpdateCanvasEventHandler(refreshCanvasIfModifiedAction));
        }

        // repaint what changed without being asked: code that changes the screen need not raise RequestUpdateCanvasEvent
        if (this.updateCanvas != null && mainApplicationPanel instanceof Component) {
            eventBus.appendEventHandler(new RepaintWhenDirty((Component<?>) mainApplicationPanel));
        }

        // on terminate: the application's terminate action, then the terminal is free for another TUIApp
        eventBus.appendEventHandler(new OnTerminateEventHandler(() -> {
            try {
                if (terminateAction != null) {
                    terminateAction.accept(owner);
                }
            } finally {
                releaseTheTerminal(this);
            }
        }));

        if (this.updateCanvas != null) {
            eventBus.appendEventHandler(new OnIdleEventEventHandler.OneTime(refreshCanvasIfModifiedAction));
        }

        if (exceptionHandler != null) {
            eventBus.appendEventHandler(
                    new ConditionalEventHandler.Impl(new IS_Event_TYPE(TYPE.EXCEPTION), new EventHandler() {
                        @Override
                        public void handle(TerminalEvent<?> te) {
                            exceptionHandler.accept(owner, te);
                        }
                    }));
        }

        // Do we have an onResizeAction defined? If no - let's make one
        // TODO:  this needs a LOT of work - try out ButtonBar test to see what I mean..
        if (this.onResizeAction == null  && mainApplicationPanel != null && mainApplicationPanel instanceof CanResize) {

            CanResize __mainPanel = (CanResize) mainApplicationPanel;

            this.setOnResizeAction( (tApp, size)->{

                tApp.clearCanvas();
                tApp.setCanvasSize(size);

                if ( __mainPanel instanceof Dimension ) {
                    if ( ! tApp.getCanvas().contains((Dimension) __mainPanel )) {
                        __mainPanel.resize(tApp.getCanvas());
                    } else {
                        __mainPanel.resize(tApp.getCanvas());
                    }
                } else {
                    __mainPanel.resize(tApp.getCanvas());
                    if (__mainPanel instanceof Composite) {  // this is a hack - fix composite resize!
                        ((Composite)__mainPanel).fullrecalcDim();
                    }
                }
            } );
        }

        eventBus.appendEventHandler(new FindScrollToViewHandler());
        
        eventBus.appendEventHandler(new OnResizeEventHandler() {
            @Override
            public void handleResize(Dimension size) {
                // a window being dragged sends a resize for every step: handled once the size has stopped changing
                int seen = ++resizesSeen;
                eventBus.asynchAfter(RESIZE_SETTLE_MILLIS, (te) -> {
                    if (seen == resizesSeen) {
                        resizedTo(size);
                    }
                });
            }
        });

        if (this.onReadyStartAction != null) {
            // asynchronously run the application custom startup code
            eventBus.asynch(new EventHandler() {
                @Override
                public void handle(TerminalEvent<?> te) {
                    // run start up (custom setup) code
                    TerminalApp.this.onReadyStartAction.accept(owner);
                    // do the first canvas paint (asynchronously)
                    
                    if (TerminalApp.this.eventBus != null) {
                        // eventbus is non-null - then ensure that we have a focusManager
                        FocusManager root = getApplicationFocusManager();
                        if (root != null) {
                            DefaultFocusManager.applyIfDefaultFocusManager(root, fm -> fm.giveInitialFocus(te.getEventBus()));
                        }
                    }
                    
                    
                    eventBus.raiseEvent(new RequestUpdateCanvasEvent(owner));
                }
            });
        }
    }



}
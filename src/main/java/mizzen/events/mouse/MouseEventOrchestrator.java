package mizzen.events.mouse;

import java.util.function.BiConsumer;
import java.util.function.BiFunction;

import mizzen.components.Component;
import mizzen.components.GetComponentAtOffset;
import mizzen.controlcodes.ControlCode;
import mizzen.controlcodes.ControlCode.BaseTextControlCode;
import mizzen.core.Canvas;
import mizzen.core.TerminalScreen;
import mizzen.events.CPREvent;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.ConditionalEventHandler.HandleOnceHandler;
import mizzen.events.EventBus;
import mizzen.events.EventHandler;
import mizzen.events.TerminalEvent;
import mizzen.events.TerminalEvent.IS_Event_TYPE;
import mizzen.events.TerminalEvent.TYPE;
import mizzen.events.focus.Focusable;
import mizzen.events.focus.RequestFocusEvent;
import mizzen.events.focus.ToFocusable;
import mizzen.events.keyboard.InputParserManager;
import mizzen.geom.position.Position;
import mizzen.util.Logging;

/**
 * Enables/disables tracking of raw console mouse events and then translating them
 * to ApplicationMouseEvents and then mapping these mouse clicks to "Focusable" components
 * on the canvas.
 */
public class MouseEventOrchestrator {

    private TerminalScreen screen;
    private Canvas canvas;
    private EventBus eventBus;
    private ConditionalEventHandler mouseTrackingEventHandler;
    
    private Draggable currentDraggable;

    /**
     * MouseEventOrchestrator  
     * @param screen
     * @param canvas
     * @param eventBus
     */
    public MouseEventOrchestrator(TerminalScreen screen, Canvas canvas, EventBus eventBus) {
        super();
        this.screen = screen;
        this.canvas = canvas;
        this.eventBus = eventBus;
        this.mouseTrackingEventHandler = null;
    }

    private static IS_Event_TYPE canHandle_CPR_Event = new IS_Event_TYPE(TYPE.CPR_REPORT);
    
    private static class HandleOnceCPREvent extends HandleOnceHandler {
        public HandleOnceCPREvent(EventHandler handler) {
            super(new ConditionalEventHandler.Impl(canHandle_CPR_Event, handler));
        }
        public String toString() {
            return "HandleOnceCPREvent";
        }
    }

    public void enableMouseHandling(Component<?> rootComponent) {
        enableMouseHandling();
        appendApplicationMouseEventToClickable(rootComponent, null);
    }

    /**
     * Turns the terminal's mouse reporting on and listens for it: registerMouseHandler, then the mouse-mode codes
     * written and flushed. It writes to the terminal, so it must run on the thread that writes to it (the event bus
     * thread in a running app). TerminalApp's start-up does the two halves separately: see registerMouseHandler.
     */
    public void enableMouseHandling() {
        registerMouseHandler();
        enableMouseMode(screen);
        screen.refresh();
    }

    /**
     * Listens for the terminal's mouse reports on the event bus, and writes nothing to the terminal. Does nothing if
     * it is listening already.
     * <p/>
     * Separate from enableMouseHandling because of a race at start-up: TerminalApp writes the mouse-mode codes on the
     * main thread before the event bus thread starts, and only then registers this. Writing the codes after the bus
     * had started let the main thread and the bus thread use TerminalScreen's buffer at once
     * (ConcurrentModificationException in a native build, where the bus starts without the JVM's delay).
     */
    public void registerMouseHandler() {

        if (mouseTrackingEventHandler != null) {
            return;
        }

        // Setup event handlers

        // When mouse handling is enabled, we need to capture raw console mouse events, which contain the
        // full console row/col coordinates of the mouse click.
        // Then we need to map that row/col to the row/col within the application canvas - this is 
        // referred to as the applicationMousePosition ..  if the canvas is not full screen, then 
        // resulting applicationMousePosition will be different from console row/col position.

        IS_Event_TYPE canHandleRAWMouseEventPredicate = new IS_Event_TYPE(TYPE.RAW_MOUSE);

        // capture RAW_MOUSE console events
        mouseTrackingEventHandler = new ConditionalEventHandler.Impl( canHandleRAWMouseEventPredicate,
                  (te)->{
                      RawParsedFromConsoleMouseEvent rme = (RawParsedFromConsoleMouseEvent) te;

                      rme.getMouseAction();
                      if (rme.getMouseAction()==null) {
                          throw new NullPointerException(String.valueOf(rme));
                      }

                      Position lastRequestedCursorPosition = canvas.getLastRequestCursorPosition();

                      // (1) now let's move the screen cursor position to its top-left ( its 0,0 )
                      screen.home();

                      // (2) now let's ask the terminal its current cursor position - we get the result
                      // in an event-handler ( HandleOnceCPREvent )
                      screen.add(ControlCode.CPR);
                      te.getEventBus().appendEventHandler(new HandleOnceCPREvent((te2)->{
                          CPREvent cpr = (CPREvent) te2;

                          // (3) now we have the Cursor Position Report (CPR) ( note: CPR reports 1,1 as top-left )
                          // let's map the raw mouse position to the application position 
                          Position applicationMousePosition = cpr.getPosition().offsetAdd(-1, -1).negate().offsetAdd( rme.getEventData() );

                          //Logging.info("\n\n------ mouse captured: ---------------");
                          //Logging.info("mouse info: " + String.valueOf(rme));
                          //Logging.info("current cursor pos: " + String.valueOf(cpr));
                          //Logging.info("current app mouse pos: " + String.valueOf(applicationMousePosition));

                          if (lastRequestedCursorPosition != null) {
                              screen.showCursorAt(lastRequestedCursorPosition, false);
                              screen.refresh();
                          }

                          if (this.canvas.asRectangle().containsPosition(applicationMousePosition)) {
                              // (4) raise an ApplicationMouseEvent event only if within canvas rectangle
                              ApplicationMouseEvent aMe = new ApplicationMouseEvent( rme.getSource() , rme.getMouseAction(), applicationMousePosition);
                              te2.getEventBus().raiseEvent( aMe );
                             // Logging.info("app mouse info:: " + String.valueOf(aMe));
                          }
                          //Logging.info("--------------------------------------\n\n");
                      }));
                      screen.refresh();

                  }).setName("MouseEventOrchestrator:RAW:mouseTrackingEventHandler");

        eventBus.appendEventHandler( mouseTrackingEventHandler );
    }
    public static void enableMouseMode(TerminalScreen screen) {
    	InputParserManager.enableMouseTracking(screen);
 //   	enableMouseMode(screen, true);
    }

    public static void enableMouseMode(TerminalScreen screen, boolean useLegacyFallback) {
        if (useLegacyFallback) {
        	disableAllMouseModes(screen);
            screen.add(ControlCode.SET_VT200_MOUSE);              
            screen.add(ControlCode.ENABLE_MOUSE_TRACKING);   // 1002h
            Logging.info("enableMouseMode : legacyMode on");
        } else {
        	disableAllMouseModes(screen);  // reset everything to ensure no mode lingers
            screen.add( new BaseTextControlCode(ControlCode.escape_CHR + "[?1000h"));
            screen.add(new BaseTextControlCode("\033[?1003h"));
  //          screen.add(ControlCode.SET_BTN_MOTION_TRACKING);      // 1002h
            screen.add(ControlCode.SET_SGR_EXT_MODE_MOUSE);       // 1006h
//            screen.add(new BaseTextControlCode("\033[?1000h"));
//            screen.add(new BaseTextControlCode("\033[?1003h"));
//            screen.add(new BaseTextControlCode("\033[?1015h"));
//            screen.add(new BaseTextControlCode("\033[?1006h"));
            Logging.info("enableMouseMode : legacyMode off");
        }        
    }

    public static void disableAllMouseModes(TerminalScreen screen) {
    	InputParserManager.disableMouseTracking(screen);
//        screen.add(ControlCode.DISABLE_MOUSE_DRAG_TRACKING);
//        screen.add(ControlCode.DISABLE_BTN_MOTION_TRACKING);
//        screen.add(ControlCode.DISABLE_MOUSE_TRACKING);
//        screen.add(ControlCode.DISABLE_VT200_MOUSE);
//        screen.add(ControlCode.DISABLE_SGR_EXT_MODE_MOUSE);
//        screen.add(ControlCode.DISABLE_EXT_MODE_MOUSE);
//        screen.add(ControlCode.DISABLE_URXVT_EXT_MODE_MOUSE);
//        screen.add(ControlCode.DISABLE_PIXEL_POSITION_MOUSE);
//        screen.add(ControlCode.DISABLE_X10_MOUSE);
//        screen.add(ControlCode.DISABLE_VT200_HIGHLIGHT_MOUSE);
//        screen.add(ControlCode.DISABLE_BTN_EVENT_MOUSE);
//        screen.add(ControlCode.DISABLE_ANY_EVENT_MOUSE);
//        screen.add(ControlCode.DISABLE_FOCUS_EVENT_MOUSE);
//        screen.add(ControlCode.DISABLE_ALTERNATE_SCROLL);
//        screen.refresh();
//        Logging.info("disableAllMouseModes");
    }
    
    
    public void disableMouseHandling()  {

        // disable event handlers
    	disableAllMouseModes(screen);

        if (mouseTrackingEventHandler != null) {

            eventBus.removeEventHandler(mouseTrackingEventHandler);
            mouseTrackingEventHandler = null;

            return;
        }
        if (appMouseToFocusableComponent != null) {

            eventBus.removeEventHandler(appMouseToFocusableComponent);
            appMouseToFocusableComponent = null;

            return;
        }

    }

    ConditionalEventHandler appMouseToFocusableComponent = null;

    /**
     * Builds an eventHandler that accepts ApplicationMouseEvent events and tries very hard to
     * map this event to an appropriate Component object somewhere on the mainApplicationPanel.
     * It determines the clicked component by mapping row/col mouse event with component row/col
     * and if the component is clickable.
     */
    public void appendApplicationMouseEventToClickable(Component<?> mainApplicationPanel, MOUSE_ACTION mouseAction1) {
        // for now add to eventbus - but later - instead add to chained event handler

        if (appMouseToFocusableComponent != null) {
            return; // TODO: throw an exception?  illeglState?
        }

        if (mainApplicationPanel == null) {
            throw new IllegalArgumentException("mainApplicationPanel null - cannot append ApplicationMouseEventHandler");
        }

        ConditionalEventHandler appMouseToFocusableComponent = new ConditionalEventHandler() {

            public String toString() {
                return "MouseEventOrchestrator:appMouseToFocusableComponent";
            }
            
            
            BiFunction<Component<?>,Boolean,Component<?>> findFocusableParent = (c, isClickableOrDraggableRequired) -> {
                while ( c != null ) {
                    if (ToFocusable.UTIL.isFocusable(c)) {
                        if ( ! isClickableOrDraggableRequired ) {
                            return c;
                        }
                        if (c instanceof Clickable || c instanceof Draggable) {
                            return c;
                        }
                    }
                    c = (Component<?>)c.getParentContainer();
                }
                return c;
            };

            /**
             * A drag needs no focus: the draggable between the component under the mouse and the first
             * focusable one above it - one that hands out no focusable, e.g. a drag wrapper around a
             * grid that also holds controls (focus goes to the controls, the drag to the wrapper).
             * null: none (a focusable draggable is found the usual way, with focus).
             */
            private Draggable draggableBelowFocus(Component<?> c) {
                while (c != null) {
                    if (ToFocusable.UTIL.isFocusable(c)) {
                        return null;
                    }
                    if (c instanceof Draggable && c.isEnabled()) {
                        return (Draggable) c;
                    }
                    c = (Component<?>) c.getParentContainer();
                }
                return null;
            }

            /**
             * The component under the mouse if it takes clicks but not keyboard focus (Focusable.takesFocusOnClick
             * false - a scroll pane's scroll bar): presses and drags go to it straight away and focus stays where it
             * was. It is still in the focus tree, so the change it raises reaches its onChange. null: not one.
             */
            private Clickable clickableWithoutFocus(Component<?> c) {
                if (c instanceof Clickable && c.isEnabled() && ToFocusable.UTIL.isFocusable(c)
                        && !ToFocusable.UTIL.toFocusable(c).takesFocusOnClick()) {
                    return (Clickable) c;
                }
                return null;
            }

            /**
             * A click needs no focus either: the clickable between the component under the mouse and
             * the first focusable one above it - one that hands out no focusable, e.g. a LabelFor that
             * focuses its input. null: none (a focusable clickable is found the usual way, with focus).
             */
            private Clickable clickableBelowFocus(Component<?> c) {
                while (c != null) {
                    if (ToFocusable.UTIL.isFocusable(c)) {
                        return null;
                    }
                    if (c instanceof Clickable && c.isEnabled()) {
                        return (Clickable) c;
                    }
                    c = (Component<?>) c.getParentContainer();
                }
                return null;
            }

            IS_Event_TYPE appMouseType = new IS_Event_TYPE(TYPE.APPLICATION_MOUSE);
            
            
            private boolean canHandleMouseEvent(ApplicationMouseEvent appMouseEvent) {
                MOUSE_ACTION action = appMouseEvent.getMouseAction();

                // 1) Drag override: if a drag is in progress, orchestrator must see DRAG/UP
                if (currentDraggable != null &&
                    (action == MOUSE_ACTION.DOWN_LEFT_DRAG || action == MOUSE_ACTION.UP)) {
                    return true;
                }

                // 2) Otherwise, orchestrator only cares about DOWN_LEFT / DRAG
                if (action != MOUSE_ACTION.DOWN_LEFT &&
                    action != MOUSE_ACTION.DOWN_LEFT_DRAG) {
                    return false;
                }

                Position canvasPosition = appMouseEvent.getEventData();

                Position panelOffsetOnCanvas =
                        Component.UTIL.getCanvasOffsetFor(mainApplicationPanel);
                if (panelOffsetOnCanvas == null) {
                    // Panel not attached; better to say "I can't handle"
                    return false;
                }

                Position mousePositionAdjustedForPanel =
                        canvasPosition.offsetAdd(panelOffsetOnCanvas.negate());

                Component<?> componentClicked =
                        GetComponentAtOffset.UTIL.getComponentAtOffset(
                                mainApplicationPanel, mousePositionAdjustedForPanel
                        );

                BiFunction<Component<?>, Boolean, Component<?>> findFocusableParent =
                        (c, isClickableOrDraggableRequired) -> {
                            while (c != null) {
                                if (ToFocusable.UTIL.isFocusable(c)) {
                                    if (!isClickableOrDraggableRequired) {
                                        return c;
                                    }
                                    if (c instanceof Clickable || c instanceof Draggable) {
                                        return c;
                                    }
                                }
                                c = (Component<?>) c.getParentContainer();
                            }
                            return c;
                        };

                if (action == MOUSE_ACTION.DOWN_LEFT_DRAG && draggableBelowFocus(componentClicked) != null) {
                    return true;
                }
                if (action == MOUSE_ACTION.DOWN_LEFT && clickableBelowFocus(componentClicked) != null) {
                    return true;
                }
                if (clickableWithoutFocus(componentClicked) != null) {
                    return true;
                }

                Component<?> focusCandidate = findFocusableParent.apply(componentClicked, false);

                if (focusCandidate == null || !focusCandidate.isEnabled()) {
                    return false;
                }

                // Here’s the important bit :
                // If the only "focusable" thing is the mainApplicationPanel itself,
                // and there's no clickable/draggable under the mouse, then *do not*
                // claim the event. Let other ApplicationMouseEventHandlers see it
                // (like your drawing tool).
                if (focusCandidate == mainApplicationPanel) {
                    Component<?> clickableOrDraggable =
                            findFocusableParent.apply(componentClicked, true);
                    if (clickableOrDraggable == null) {
                        return false;
                    }
                }

                return true;
            }

            @Override
            public EventHandler canHandle(TerminalEvent<?> te) {
                if (!appMouseType.test(te)) {
                    return null;
                }
                ApplicationMouseEvent ame = (ApplicationMouseEvent) te;
                return canHandleMouseEvent(ame) ? this : null;
            }

            @Override
            public void handle(final TerminalEvent<?> te) {
                final ApplicationMouseEvent appMouseEvent = (ApplicationMouseEvent) te;
                if (currentDraggable != null && (appMouseEvent.getMouseAction() == MOUSE_ACTION.DOWN_LEFT_DRAG || appMouseEvent.getMouseAction() == MOUSE_ACTION.UP)) {
                    boolean handled = handleDragMode(appMouseEvent);
                    if (handled) {
                        return;
                    }
                }

                if (appMouseEvent.getMouseAction() != MOUSE_ACTION.DOWN_LEFT && 
                    //appMouseEvent.getMouseAction() != MOUSE_ACTION.UP &&  // TODO!!! PUT THIS BACK!!! and fix places that are broken! - checkout workbench buttons
                    appMouseEvent.getMouseAction() != MOUSE_ACTION.DOWN_LEFT_DRAG
                    ) {
                    return;
                }

                Position canvasPosition = appMouseEvent.getEventData();

                // mainApplicationPanel is not always at 0,0 (ie when app is not full-screen or when mainPanel is a subset of Canvas) ..always need to account for that
                Position panelOffsetOnCanvas = Component.UTIL.getCanvasOffsetFor(mainApplicationPanel);
                if (panelOffsetOnCanvas == null) {
                    throw new IllegalStateException("mainApplicationPanel used to map mouse events is not attached (directly or indirectly) to the canvas!");
                }

                Position mousePositionAdjustedForPanel = canvasPosition.offsetAdd( panelOffsetOnCanvas.negate());

                Component<?> componentClicked = GetComponentAtOffset.UTIL.getComponentAtOffset( mainApplicationPanel, mousePositionAdjustedForPanel );

                // componentClicked - might not be a Focusable .. so go up its ancestors
                // and find an ancestor that is focusable

//                BiFunction<Component<?>,Boolean,Component<?>> findFocusableParent = (c, isClickableOrDraggableRequired) -> {
//                    while ( c != null ) {
//                        if (ToFocusable.UTIL.isFocusable(c)) {
//                            if ( ! isClickableOrDraggableRequired ) {
//                                return c;
//                            }
//                            if (c instanceof Clickable || c instanceof Draggable) {
//                                return c;
//                            }
//                        }
//                        c = (Component<?>)c.getParentContainer();
//                    }
//                    return c;
//                };

                if (appMouseEvent.getMouseAction() == MOUSE_ACTION.DOWN_LEFT_DRAG && currentDraggable == null) {
                    Draggable draggable = draggableBelowFocus(componentClicked);
                    if (draggable != null && checkHandleDragStart(draggable, appMouseEvent)) {
                        return;
                    }
                }

                if (appMouseEvent.getMouseAction() == MOUSE_ACTION.DOWN_LEFT) {
                    Clickable clickable = clickableBelowFocus(componentClicked);
                    if (clickable != null) {
                        clickable.onClick(eventBus);
                        return;
                    }
                }

                // a press or a drag on a control that takes no focus from a click: to it, at the mouse's place in it
                Clickable clickableTakingNoFocus = clickableWithoutFocus(componentClicked);
                if (clickableTakingNoFocus != null) {
                    Position clickableTopLeftOnCanvas = Component.UTIL.getCanvasOffsetFor((Component<?>) clickableTakingNoFocus);
                    if (clickableTopLeftOnCanvas != null) {
                        ApplicationMouseEvent mouseEventInClickable = new ApplicationMouseEvent(appMouseEvent.getSource(),
                                appMouseEvent.getMouseAction(), clickableTopLeftOnCanvas.offsetTo(canvasPosition));   // the mouse, from the clickable's corner
                        mouseEventInClickable.setEventBus(eventBus);
                        clickableTakingNoFocus.onClick(mouseEventInClickable);
                    } else {
                        clickableTakingNoFocus.onClick(eventBus);      // not on the canvas: no position to give
                    }
                    return;
                }

                componentClicked = findFocusableParent.apply(componentClicked, false);

                if (componentClicked == null || !componentClicked.isEnabled()) {
                    return;
                }

                Focusable focusableComponent = ToFocusable.UTIL.toFocusable(componentClicked);

                if (focusableComponent != null) {
                    eventBus.raiseEvent( new RequestFocusEvent(focusableComponent));
                    if (appMouseEvent.getMouseAction() == MOUSE_ACTION.DOWN_LEFT_DRAG) {
                        if (currentDraggable == null && componentClicked instanceof Draggable) {
                            if (checkHandleDragStart((Draggable)componentClicked, appMouseEvent)) {
                                currentDraggable = (Draggable)componentClicked;
                                //Logging.info("onDragStart!!!");
                                return ;
                            }
                        }
                    }

                    componentClicked = findFocusableParent.apply(componentClicked, true);

                    // handle clickable component
                    if (componentClicked instanceof Clickable) {
                        
//Logging.info("-------------------------------");
//Logging.info("componentClicked = " + componentClicked);
//Logging.info("-------------------------------");
                        Clickable clickable = (Clickable)componentClicked;
                        Focusable focusableAndClickable = ToFocusable.UTIL.toFocusable(componentClicked);
                        if (focusableAndClickable == null) {
                            return;
                        }
/* 
                        EventHandler mapMouseClickToComponentsClickHandler = (te2)->{
                            if (focusableAndClickable.hasFocus()) {
                                // map mouse position as an offset into the clicked component
                                // and pass the component a new mouse event with this offset
                                Position clickableOffsetOnCanvas = Component.UTIL.getCanvasOffsetFor((Component<?>)clickable);
                                if (clickableOffsetOnCanvas != null) {
                                    Position mouseOffsetIntoClickable = clickableOffsetOnCanvas.offsetTo(canvasPosition);
                                    ApplicationMouseEvent newMouseEvent = new ApplicationMouseEvent(appMouseEvent.getSource(), appMouseEvent.getMouseAction(), mouseOffsetIntoClickable);
                                    newMouseEvent.setEventBus(te2.getEventBus());
                                    clickable.onClick(newMouseEvent);
                                    return;
                                }
                                // can't map to an offset into component so just send the eventbus
                                clickable.onClick( te2.getEventBus() );
                            }
                        };

                        if (focusableAndClickable.hasFocus()) {
                            // component already has focus so lets process click
                            eventBus.asynch((te2)-> mapMouseClickToComponentsClickHandler.handle(te2));
                        } else {
                            eventBus.raiseEvent( new RequestFocusEvent(focusableComponent).then(() -> { 
                                                                                                      eventBus.asynch((te2)-> mapMouseClickToComponentsClickHandler.handle(te2));
                                                                                                      }
                                                                                               )
                                               );
                        }

*/
                        
/* ---------- START OF NEW --------------*/
                        
                        
                        ApplicationMouseEvent newMouseEvent = null;
                        // map mouse position as an offset into the clicked component
                        // and pass the component a new mouse event with this offset
                        // Please note:  Essential that mouseEvent with offset relative to clickable gets calculated now 
                        //               before calls to set focus happen --as set focus ( on some components ) can
                        //               cause scroll to view events which potentially moves the component
                        Position clickableOffsetOnCanvas = Component.UTIL.getCanvasOffsetFor((Component<?>)clickable);
                        if (clickableOffsetOnCanvas != null) {
                            Position mouseOffsetIntoClickable = clickableOffsetOnCanvas.offsetTo(canvasPosition);
                            newMouseEvent = new ApplicationMouseEvent(appMouseEvent.getSource(), appMouseEvent.getMouseAction(), mouseOffsetIntoClickable);
                        }

                        ApplicationMouseEvent mouseEventForClickable = newMouseEvent;

                        BiConsumer<Component<?>, ApplicationMouseEvent> mapMouseClickToComponentsClickHandler = (clickedComponent, mouseEventForClickedComponent)->{
                            if (focusableAndClickable.hasFocus()) {
                                // map mouse position as an offset into the clicked component
                                // and pass the component a new mouse event with this offset
                                if (mouseEventForClickedComponent != null) {
                                    mouseEventForClickedComponent.setEventBus(MouseEventOrchestrator.this.eventBus);
                                    clickable.onClick(mouseEventForClickedComponent);
                                    return;
                                }
                                // can't map to an offset into component so just send the eventbus
                                clickable.onClick( MouseEventOrchestrator.this.eventBus );
                            }
                        };

                        if (focusableAndClickable.hasFocus()) {
                            // component already has focus so lets process click
                            eventBus.asynch((te2)-> mapMouseClickToComponentsClickHandler.accept((Component<?>)clickable, mouseEventForClickable));
                        } else {
                            eventBus.raiseEvent( new RequestFocusEvent(focusableComponent).then(() -> { 
                                                                                                      eventBus.asynch((te2)-> mapMouseClickToComponentsClickHandler.accept((Component<?>)clickable, mouseEventForClickable));
                                                                                                      }
                                                                                               )
                                               );
                        }

/* ---------- END   OF NEW --------------*/
                        
                        // Handle Draggable
                    } else if (componentClicked instanceof Draggable) {
                        Draggable draggable = (Draggable) componentClicked;
                        Focusable focusableAndDraggable = ToFocusable.UTIL.toFocusable(componentClicked);
                        if (focusableAndDraggable == null) {
                            return;
                        }
                        
                       // Logging.info("Handle Draggable  --- about to raise an event --- why?  Need to ensure this is correct ..previous mE = "+appMouseEvent);

                        ApplicationMouseEvent appMouseEventDrag = new ApplicationMouseEvent(appMouseEvent.getSource(), MOUSE_ACTION.DOWN_LEFT_DRAG, appMouseEvent.getEventData());

                        if (appMouseEvent.isSame(appMouseEventDrag)) {
                            return;  // prevent sending the same mouse event if its the same as what was just received ( avoid endless event looping )
                        }
                        appMouseEvent.getEventBus().raiseEvent(appMouseEventDrag);
                    }
                }
            }
        };
        eventBus.appendEventHandler(appMouseToFocusableComponent);
    }

    protected boolean handleDragMode(final ApplicationMouseEvent appMouseEventRelativeToCanvas) {
        // appMouseEvent.getMouseAction() == MOUSE_ACTION.DOWN_LEFT_DRAG || appMouseEvent.getMouseAction() == MOUSE_ACTION.UP)

        if (currentDraggable == null) {
            return false;
        }

//        Position draggableOffsetOnCanvas = Component.UTIL.getCanvasOffsetFor((Component<?>)currentDraggable);
//        Position mouseOffsetIntoDraggable = draggableOffsetOnCanvas.offsetTo(appMouseEvent.getEventData());
//        ApplicationMouseEvent newMouseEvent = new ApplicationMouseEvent(appMouseEvent.getSource(), appMouseEvent.getMouseAction(), mouseOffsetIntoDraggable);
//        newMouseEvent.setEventBus(MouseEventOrchestrator.this.eventBus);

        if (appMouseEventRelativeToCanvas.getMouseAction() == MOUSE_ACTION.DOWN_LEFT_DRAG) {
            if (currentDraggable.onDrag(appMouseEventRelativeToCanvas)) {
                return true;
            }
            currentDraggable.onDragStop(appMouseEventRelativeToCanvas);
            this.currentDraggable = null;
            return false;
        }

        if (appMouseEventRelativeToCanvas.getMouseAction() == MOUSE_ACTION.UP) {
            currentDraggable.onDragStop(appMouseEventRelativeToCanvas);
            this.currentDraggable = null;
            return true;
        }

        return false;
    }

    protected boolean checkHandleDragStart(Draggable newDraggable, ApplicationMouseEvent appMouseEventRelativeToCanvas) {
        if (currentDraggable != null) {
            return false;
        }

//        Position draggableOffsetOnCanvas = Component.UTIL.getCanvasOffsetFor((Component<?>)newDraggable);
//        Position mouseOffsetIntoDraggable = draggableOffsetOnCanvas.offsetTo(appMouseEvent.getEventData());
//        ApplicationMouseEvent newMouseEvent = new ApplicationMouseEvent(appMouseEvent.getSource(), appMouseEvent.getMouseAction(), mouseOffsetIntoDraggable);
//        newMouseEvent.setEventBus(MouseEventOrchestrator.this.eventBus);

        if (newDraggable.onDragStart(appMouseEventRelativeToCanvas)) {
            this.currentDraggable = newDraggable;
            return true;
        }

        return false;
    }

}

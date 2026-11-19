package mizzen.events.focus;

import java.util.function.Consumer;

import mizzen.components.Component;
import mizzen.events.ConditionalEventHandler;
import mizzen.events.EventBus;
import mizzen.events.EventHandler;
import mizzen.events.TerminalEvent;

/**
 * A ConditionalEventHandler that can have focus; which means
 * that it can have an outside entity (usually a {@link FocusManager}) direct
 * events to it.   
 * 
 * <p/>
 * 
 * This is a useful behaviour for Components that participate in
 * a data-form entry.  
 * 
 * <p/>
 * 
 * A good example is:  {@link mizzen.components.input.TextInput}
 * 
 * 
 */
public interface Focusable extends FocusBehaviour, ConditionalEventHandler {

    /**
     * The component this focusable belongs to: itself if it is a component; for a helper object (a
     * focus behaviour, a wrapper's inner focus manager) the component that handed it out. null if
     * unknown (e.g. one built by hand without a component). Used to work out the focus tree from the
     * component tree - e.g. a ListBox hands out a focus behaviour, whose component is the ListBox.
     */
    default Component<?> getFocusComponent() {
        return this instanceof Component ? (Component<?>) this : null;
    }


    FocusManager getParentFocusManager();

    void setParentFocusManager(FocusManager focusManager);

    /**
     * Focus is moving onto this (e.g. TAB from the previous field): which focusable should it
     * land on? A plain component (not a focus manager) lands on itself, or returns null ("skip me") if disabled.
     * Focus managers pick one of their children instead (see FocusManager.UTIL.enter).
     * Only answers - changes nothing. Not yet used by the focus routing (focus redesign).
     */
    default Focusable enter(FocusDirection dir) {
        return isEnabled() && isTabStop() ? this : null;
    }

    /**
     * Can TAB / SHIFT-TAB land here? false = skip it (like HTML tabindex=-1); it can still be clicked
     * or reached with a hot key. Example: a window's title bar and resize corner - they are for the
     * mouse, so TAB goes straight to the window's content. Default: true.
     */
    default boolean isTabStop() {
        return true;
    }

    /**
     * Does a mouse click (or drag) on this move keyboard focus to it? false: the click is delivered (onClick) and
     * focus stays where it was - for a control that is only the mouse's, whose keys belong to something else. Example:
     * a scroll pane's scroll bar - the pane handles the scroll keys, so after a click on the bar UP and DOWN must
     * still reach the pane. It stays in the focus tree all the same: its change events still reach its onChange.
     * Default: true.
     */
    default boolean takesFocusOnClick() {
        return true;
    }

    /**
     * A nav key (e.g. TAB) was pressed while focusedLeaf, somewhere inside this, has focus:
     * where should focus go next? A plain component (not a focus manager) has nothing inside it, so it answers DONE
     * ("not me - ask my parent"). Focus managers decide among their children (see FocusManager.UTIL.advance).
     * Only answers - changes nothing. Not yet used by the focus routing (focus redesign).
     */
    default Navigation advance(Focusable focusedLeaf, FocusDirection dir) {
        return Navigation.DONE;
    }

    public static class NOOPFocusable implements Focusable {

        @Override
        public boolean hasFocus() {
            return false;
        }

        @Override
        public void setFocus(boolean focus, EventBus eventBus) {
        }

        @Override
        public EventHandler canHandle(TerminalEvent<?> te) {
            return null;
        }

        @Override
        public void handle(TerminalEvent<?> te) {
        }

        @Override
        public FocusManager getParentFocusManager() {
            return null;
        }

        @Override
        public void setParentFocusManager(FocusManager focusManager) {
        }

        @Override
        public boolean isEnabled() {
            return false;
        }
        
    }
    
    public static class FocusableFromParts extends NOOPFocusable {
        FocusManager parentContainer;
        FocusBehaviour behaviour;
        ConditionalEventHandler eventHandler;
        Component<?> component;
        
        public FocusableFromParts(Component<?> component, FocusBehaviour behaviour, ConditionalEventHandler eventHandler) {
            super();
            this.component = component;
            this.behaviour = behaviour;
            this.eventHandler = eventHandler;
        }

        @Override
        public Component<?> getFocusComponent() {
            return component;
        }

        public FocusBehaviour getBehaviour() {
            return behaviour;
        }

        public void setBehaviour(FocusBehaviour behaviour) {
            this.behaviour = behaviour;
        }

        public ConditionalEventHandler getEventHandler() {
            return eventHandler;
        }

        public void setEventHandler(ConditionalEventHandler eventHandler) {
            this.eventHandler = eventHandler;
        }

        @Override
        public boolean hasFocus() {
            return behaviour != null ? behaviour.hasFocus() : false;
        }

        @Override
        public void setFocus(boolean focus, EventBus eventBus) {
            if (behaviour != null) {
                behaviour.setFocus(focus, eventBus);
            }
        }

        @Override
        public boolean isEnabled() {
            if (this.component != null) {
                return this.component.isEnabled();
            }
            return this.behaviour.isEnabled();
        }
        
        @Override
        public EventHandler canHandle(TerminalEvent<?> te) {
            if (eventHandler == null) {
                return null;
            }
            if ( eventHandler.canHandle(te) != null ) {
                return this;
            }
            return null;
        }

        @Override
        public void handle(TerminalEvent<?> te) {
            if (eventHandler != null) {
                eventHandler.handle(te);
            }
        }

        @Override
        public FocusManager getParentFocusManager() {
            return parentContainer;
        }

        @Override
        public void setParentFocusManager(FocusManager focusManager) {
            Focusable.UTIL.setParentFocusManager(this, focusManager, (fm)-> this.parentContainer = fm);
        }
        
        public Component<?> getComponent() {
            return this.component;
        }
        
    }

    
    public static class FocusableFromBehaviour extends NOOPFocusable {

        FocusBehaviour behaviour;
        
        
        @Override
        public boolean hasFocus() {
            return behaviour.hasFocus();
        }

        @Override
        public void setFocus(boolean focus, EventBus eventBus) {
            behaviour.setFocus(focus, eventBus);
        }

        @Override
        public EventHandler canHandle(TerminalEvent<?> te) {
            // TODO Auto-generated method stub
            return null;
        }

        @Override
        public void handle(TerminalEvent<?> te) {
            // TODO Auto-generated method stub
            
        }

        @Override
        public FocusManager getParentFocusManager() {
            // TODO Auto-generated method stub
            return null;
        }

        @Override
        public void setParentFocusManager(FocusManager focusManager) {
            // TODO Auto-generated method stub
            
        }
        
    }
    
    
    public class FocusableDelegate implements Focusable {
        
        Focusable delegate ;
        public FocusableDelegate(Focusable delegate) {
            super();
            this.delegate = delegate;
        }
    
        @Override
        public EventHandler canHandle(TerminalEvent<?> te) {
            if ( delegate.canHandle(te) == null ) {
        	return null;
            }
            return this;
        }

        @Override
        public void handle(TerminalEvent<?> te) {
            delegate.handle(te);
        }
    
        @Override
        public boolean hasFocus() {
            return delegate.hasFocus();
        }
    
        @Override
        public void setFocus(boolean focus, EventBus eventBus) {
            delegate.setFocus(focus, eventBus);
        }

        @Override
        public FocusManager getParentFocusManager() {
            return delegate.getParentFocusManager();
        }

        @Override
        public void setParentFocusManager(FocusManager focusManager) {
            Focusable.UTIL.setParentFocusManager(this, focusManager, (fm)-> delegate.setParentFocusManager(fm));
        }

        @Override
        public boolean isEnabled() {
            return delegate.isEnabled();
        }
    
        
        
    }
    
    public static class UTIL {
        
        // default behaviour for setting parent is to remove it from old parent first (if we can and if not null)
        public static void setParentFocusManager(Focusable focusable, FocusManager parentFocusManager, Consumer<FocusManager> setParentAfterCleanUp) {
            
            // clean up
            if (focusable.getParentFocusManager() != null) {
                if (focusable.getParentFocusManager() instanceof FocusablesContainer) {
                    if (focusable.getParentFocusManager() instanceof FocusablesContainer) {
                        if (((FocusablesContainer)focusable.getParentFocusManager()).getChildren().contains(focusable)) {
                            ((FocusablesContainer)focusable.getParentFocusManager()).removeFocusable(focusable);
                        }
                    } else {
                        ((FocusablesContainer)focusable.getParentFocusManager()).removeFocusable(focusable);
                    }
                }
            }
            // now set parent
            setParentAfterCleanUp.accept(parentFocusManager);
            
        }
        
        public static void releaseFocusIfNeeded(Focusable focusable, EventBus eventBus) {
            if (focusable != null && focusable.hasFocus()) {
                focusable.clearFocus(eventBus);
            }
        }

    }


}
package mizzen.events.mouse;

import mizzen.events.TerminalEvent;
import mizzen.geom.position.Position;

class AbstractMouseEvent extends TerminalEvent<Position> {

    private static final long serialVersionUID = 4964184233422719L;

    private MOUSE_ACTION mouseAction;
    private boolean shift;              // the keys held with the click, as the terminal reported them
    private boolean alt;
    private boolean ctrl;
    
    protected AbstractMouseEvent(Object source, TYPE theType, MOUSE_ACTION action, Position eventData) {
        super(source, theType, eventData, Q_FULL_POLICY.OFFER);
        this.mouseAction = action;
        if (this.mouseAction == null) {
            throw new NullPointerException("mouseAction = null! ");
        }
    }

    /**
     * A mouse event remade from another, at a new position (relative to a component, say): the same source and the
     * same keys held as from. Every mouse event made from another goes through here, so the keys are never lost.
     */
    protected AbstractMouseEvent(AbstractMouseEvent from, TYPE theType, MOUSE_ACTION action, Position eventData) {
        this(from.getSource(), theType, action, eventData);
        this.shift = from.shift;
        this.alt = from.alt;
        this.ctrl = from.ctrl;
    }

    /**
     * Says whether Shift was held with the click. Terminals mostly keep a Shift-click for selecting text, so few apps
     * ever see one (none of VS Code, PuTTY and MobaXterm passed it on, 2026-11).
     */
    public boolean isShift() {
        return shift;
    }

    /** Says whether Alt was held with the click. VS Code passes it on; PuTTY and MobaXterm send a plain click. */
    public boolean isAlt() {
        return alt;
    }

    /**
     * Says whether Ctrl was held with the click. Every terminal tried passes it on (VS Code, PuTTY, MobaXterm), so a
     * Ctrl-click is the click with a key an app can count on.
     */
    public boolean isCtrl() {
        return ctrl;
    }

    /** Sets the keys held with the click: for the parser, which reads them from the terminal's report. */
    protected void setKeys(boolean shift, boolean alt, boolean ctrl) {
        this.shift = shift;
        this.alt = alt;
        this.ctrl = ctrl;
    }
    
    public MOUSE_ACTION getMouseAction() {
        return this.mouseAction;
    }
    
    public Position getMousePosition() {
        return (Position) this.getEventData();
    }
 
    @Override
    public String toString() {
        String keys = (shift ? "shift+" : "") + (alt ? "alt+" : "") + (ctrl ? "ctrl+" : "");
        return super.toString().replace("TerminalEvent",this.getClass().getSimpleName()).replace("eventData",( keys + mouseAction + ", eventData"));
    }
    
}

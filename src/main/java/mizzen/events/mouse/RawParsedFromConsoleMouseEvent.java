package mizzen.events.mouse;

import mizzen.geom.position.Position;

/**
 * Do not use ( or handle ) this event directly.  Instead you should handle
 * ApplicationMouseEvent's. 
 * 
 * <p/>
 * 
 * This event is meant only to be handled by MouseEventOrchestrator which
 * translates this raw mouse event to an application mouse event - which 
 * means that it maps the raw console x.y coordinates to the canvas
 * coordinates.
 */
public class RawParsedFromConsoleMouseEvent extends AbstractMouseEvent {

    private static final long serialVersionUID = 36283975010494908L;

    public RawParsedFromConsoleMouseEvent(Object source, MOUSE_ACTION action, Position eventData) {
        super(source, TYPE.RAW_MOUSE, action, eventData);
    }

    /**
     * What the terminal reported: action at eventData (row and column on the terminal, from 0), with the keys held.
     * <pre>
     *     new RawParsedFromConsoleMouseEvent(parser, MOUSE_ACTION.DOWN_LEFT, new Position.Simple(4, 9), false, false, true)   // Ctrl-click
     * </pre>
     */
    public RawParsedFromConsoleMouseEvent(Object source, MOUSE_ACTION action, Position eventData, boolean shift, boolean alt, boolean ctrl) {
        super(source, TYPE.RAW_MOUSE, action, eventData);
        setKeys(shift, alt, ctrl);
    }

}

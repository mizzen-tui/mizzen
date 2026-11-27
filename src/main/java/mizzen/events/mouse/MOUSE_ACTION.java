package mizzen.events.mouse;

/**
 * What the mouse did, as the terminal reported it: a button pressed, moved with a button held (a drag), released, or
 * the wheel turned. Which keys were held with it (Shift, Alt, Ctrl) is on the event: isShift(), isAlt(), isCtrl().
 * <p/>
 * A release doesn't say which button: the old X10 mouse format can't tell. A middle drag is not reported.
 */
public enum MOUSE_ACTION {
    DOWN_LEFT, DOWN_LEFT_DRAG, DOWN_RIGHT, DOWN_RIGHT_DRAG, UP,
    /** the middle button pressed (the wheel pressed down) */
    DOWN_MIDDLE,
    /** the wheel turned up, away from the user; MobaXterm sends Up arrow keys instead */
    WHEEL_UP,
    /** the wheel turned down, towards the user; MobaXterm sends Down arrow keys instead */
    WHEEL_DOWN
}
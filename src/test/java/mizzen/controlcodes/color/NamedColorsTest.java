package mizzen.controlcodes.color;

import junit.framework.TestCase;

public class NamedColorsTest extends TestCase {

    /** bold purple inverts to the bright purple background, as the other bold colours do (its lookup was misspelt) */
    public void testBoldPurpleInverts() {
        assertSame(Colors.On_IPur, Colors.BPur.invert());
    }
}

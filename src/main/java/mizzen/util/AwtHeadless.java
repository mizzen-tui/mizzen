package mizzen.util;

/**
 * Keeps AWT headless: Mizzen uses AWT only to read and change pictures in memory (ImageIO, BufferedImage) and draws
 * them as text, never on a display. Unless told, AWT decides for itself whether there is a display, by looking at
 * the environment: on Linux, DISPLAY set means "use X11". An ssh session from a desktop with an X server (MobaXterm,
 * ssh -X) sets DISPLAY, and AWT then loads its X11 toolkit, which a server may not have and a native binary doesn't
 * contain.
 * <p/>
 * So Mizzen sets the property AWT asks first, java.awt.headless, to true before any picture is made, unless the app
 * set it itself. AWT reads it the first time it is asked, not when its classes load, so this runs when TUIApp loads.
 * <pre>
 *     AwtHeadless.ensure();      // java.awt.headless=true, unless already set
 * </pre>
 */
public final class AwtHeadless {

    private AwtHeadless() {
    }

    /**
     * Sets java.awt.headless to true, unless it has a value already (the app's choice stands).
     */
    public static void ensure() {
        if (System.getProperty("java.awt.headless") == null) {
            System.setProperty("java.awt.headless", "true");
        }
    }
}

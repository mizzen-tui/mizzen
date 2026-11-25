package mizzen.app;

/**
 * A command-line argument Mizzen reads for every app is wrong: the user's mistake, not the developer's. For example,
 * theme=Nope names no theme.
 * <p/>
 * TUIApp catches it while reading its arguments, prints the message and exits with 2, as command-line programs do on
 * bad usage: the person who typed the argument gets one line saying what is wrong, not a stack trace. The same mistake
 * made in code (Theme.named("Nope") with no such theme) is the developer's, and is not this exception.
 * <pre>
 *     $ mdread theme=Nope README.md
 *     no theme named 'Nope' - there are [Legacy, Dark, Light, ...]
 * </pre>
 * An IllegalArgumentException, so code that called Theme.fromArgs and caught that still catches it.
 */
public class MizzenBadArgumentException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /**
     * The argument is wrong; message says how, in words for the person who typed it.
     */
    public MizzenBadArgumentException(String message) {
        super(message);
    }
}

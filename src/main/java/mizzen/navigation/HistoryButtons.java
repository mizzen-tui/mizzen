package mizzen.navigation;

import java.util.function.Function;

import mizzen.components.AbstractComponentWrappper;
import mizzen.components.composite.HorizontalPanel;
import mizzen.components.input.Button;
import mizzen.components.theme.Theme;
import mizzen.controlcodes.color.Color;

/**
 * ◀ and ▶ for a History: a click on ◀ goes Back, on ▶ Forward. An arrow with nowhere to go is dim, and a click on
 * it does nothing. Small enough for a border's top line, where it takes none of the space inside:
 * <pre>
 *     ┌ README.md ──────────────────── ◀ ▶ ┐
 *
 *     pane.setTitleRight(new HistoryButtons(history));
 * </pre>
 * It follows the History: it changes as places are gone to, whoever goes there. {@link #isNeeded} says whether
 * there is anywhere to go, so a holder can show it only then (MarkdownView.inScrollPane does).
 */
public class HistoryButtons extends AbstractComponentWrappper<HorizontalPanel> {

    final Button back = new Button("◀");                 // package: for its test
    final Button forward = new Button("▶");
    private final History<?> history;
    private final Function<Theme, Color> usual = back.getThemeColor();       // a button's own: the theme's button colour

    /** ◀ ▶ for history, in the theme's button colours. */
    public HistoryButtons(History<?> history) {
        this(null, history);
    }

    /** ◀ ▶ for history; color: null for the theme's. */
    public HistoryButtons(Color color, History<?> history) {
        super(color, new HorizontalPanel(color, 0));         // each button brings its own space: " ◀  ▶ "
        this.history = history;
        getWrappedComponent().add(back);
        getWrappedComponent().add(forward);
        back.onChange((te) -> history.back());
        forward.onChange((te) -> history.forward());
        history.onChange(this::follow);
        follow();
    }

    /** Is there anywhere to go, back or forward? With none, the holder can leave the arrows out. */
    public boolean isNeeded() {
        return history.canGoBack() || history.canGoForward();
    }

    /** Makes each arrow dim when there is nowhere to go that way, and the button colour when there is. */
    private void follow() {
        back.setThemeColor(history.canGoBack() ? usual : Theme::dimColor);
        forward.setThemeColor(history.canGoForward() ? usual : Theme::dimColor);
        markAsDirty();
    }
}

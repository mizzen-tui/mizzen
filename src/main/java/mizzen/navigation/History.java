package mizzen.navigation;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import mizzen.events.Registration;

/**
 * Back and Forward, as in a web browser, for a component that shows one place at a time: a document and where in
 * it, a page of help, a folder. It keeps the places visited and a mark at the one showing.
 * <p/>
 * The rules are a browser's. Going to a new place drops whatever was ahead of the mark; Back and Forward only move
 * the mark, so nothing is lost:
 * <pre>
 *     go(A), go(B), go(C)    A  B  C*          (* the place showing)
 *     back()                 A  B* C           forward() would show C again
 *     back()                 A* B  C
 *     forward()              A  B* C
 *     go(D)                  A  B  D*          C is gone: a new place drops what was ahead
 * </pre>
 * Each time the mark leaves a place, the place is asked for again from the component (here), so Back returns to
 * where the reader was in it, not to where they arrived.
 * <p/>
 * E is whatever the component needs to show a place again: for a MarkdownView, a document and a spot in it. The
 * component gives two functions: here, the place showing now, and show, which shows a place given. HistoryButtons
 * draws ◀ ▶ for one.
 * <pre>
 *     History&lt;Page&gt; history = new History&lt;&gt;(viewer::currentPage, viewer::showPage);
 *     history.go(page);                    // shows page; Back now returns to the page before
 * </pre>
 */
public final class History<E> {

    private final Supplier<E> here;
    private final Consumer<E> show;
    private final List<E> places = new ArrayList<E>();
    private int mark = -1;                                    // the place showing, in places; -1: none yet
    private final List<Runnable> onChange = new ArrayList<Runnable>();

    /**
     * A history for a component. here returns the place the component shows now (asked each time the mark leaves a
     * place); show shows the place given, and must not go through this History itself.
     */
    public History(Supplier<E> here, Consumer<E> show) {
        this.here = Objects.requireNonNull(here);
        this.show = Objects.requireNonNull(show);
    }

    /**
     * Shows place, as following a link does: the place showing now is kept (as here returns it), whatever was ahead
     * of it (for Forward) is dropped, and place becomes the one showing.
     */
    public void go(E place) {
        if (mark < 0) {
            places.add(here.get());
            mark = 0;
        } else {
            places.set(mark, here.get());
        }
        places.subList(mark + 1, places.size()).clear();
        places.add(place);
        mark++;
        show.accept(place);
        changed();
    }

    /** Shows the place before the one showing, where the reader was in it; false: there is none, and nothing changes. */
    public boolean back() {
        return moveMark(-1);
    }

    /** Shows the place the last back() left, where the reader was in it; false: there is none, and nothing changes. */
    public boolean forward() {
        return moveMark(+1);
    }

    /** Is there a place before the one showing, for back()? */
    public boolean canGoBack() {
        return mark > 0;
    }

    /** Is there a place Back left, for forward()? */
    public boolean canGoForward() {
        return mark >= 0 && mark < places.size() - 1;
    }

    /** Forgets every place, so there is no Back and no Forward: for a component now showing something unrelated. */
    public void clear() {
        places.clear();
        mark = -1;
        changed();
    }

    /**
     * Runs listener after each change: a place gone to, Back, Forward, clear. HistoryButtons uses it to dim an arrow
     * with nowhere to go. The Registration returned takes the listener out.
     */
    public Registration onChange(Runnable listener) {
        onChange.add(listener);
        return () -> onChange.remove(listener);
    }

    /**
     * Moves the mark by step (-1 for Back, +1 for Forward) and shows the place it lands on, after keeping the
     * reader's spot in the place it leaves. false: no place there, nothing changes.
     */
    private boolean moveMark(int step) {
        int to = mark + step;
        if (mark < 0 || to < 0 || to >= places.size()) {
            return false;
        }
        places.set(mark, here.get());
        mark = to;
        show.accept(places.get(mark));
        changed();
        return true;
    }

    /** Tells each onChange listener; a copy of the list, so a listener can take itself out. */
    private void changed() {
        for (Runnable listener : new ArrayList<Runnable>(onChange)) {
            listener.run();
        }
    }
}

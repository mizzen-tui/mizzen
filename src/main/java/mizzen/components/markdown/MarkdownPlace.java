package mizzen.components.markdown;

/**
 * A spot in a markdown document, as a MarkdownView's History keeps it: the nearest place with an id above the
 * reader (a heading, usually), and how far past it they were, counted in the document's blocks and characters.
 * <pre>
 *     README.md#quick-start +2 blocks, 140 characters    the reader was in the second paragraph under "Quick start"
 *     README.md#quick-start                              a link to the heading: on it
 * </pre>
 * Counted in characters, not rows, so the spot survives the text being wrapped again: after a resize, Back
 * returns to the same words, on whichever row they are now.
 */
public final class MarkdownPlace {

    /** the document (as the view's source names it) and the id the spot is counted from; "": the top */
    public final MarkdownAnchor anchor;
    final int blocksPast;                    // blocks after the anchor's
    final int characters;                    // characters into that block, before the reader's line
    final int blankLinesAbove;               // the reader's top row was this many blank lines above that block

    /**
     * The spot blocksPast blocks after anchor's, characters into that block; blankLinesAbove: the top row was a blank
     * line above it (between two blocks), so the view returns to that row, not the words under it.
     */
    MarkdownPlace(MarkdownAnchor anchor, int blocksPast, int characters, int blankLinesAbove) {
        this.anchor = anchor;
        this.blocksPast = blocksPast;
        this.characters = characters;
        this.blankLinesAbove = blankLinesAbove;
    }

    /** Returns where a link to anchor goes: the anchor itself, a heading on the top row. */
    static MarkdownPlace at(MarkdownAnchor anchor) {
        return new MarkdownPlace(anchor, 0, 0, 0);
    }

    /** Returns the place as words, for a log or a test: "README.md#install +1 blocks, 72 characters". */
    @Override
    public String toString() {
        return blocksPast == 0 && characters == 0 ? anchor.toString()
                : anchor + " +" + blocksPast + " blocks, " + characters + " characters";
    }
}

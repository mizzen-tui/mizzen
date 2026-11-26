package mizzen.components.markdown;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import mizzen.geom.Align;

/**
 * Markdown once it is read: a list of blocks, each with runs of styled text. Nothing here knows about
 * width or the screen - MarkdownParser makes it, MarkdownView lays it out.
 * <pre>
 *     ## Quick **start**       HEADING, level 2: "Quick " PLAIN, "start" BOLD
 *     See [the code](A.java)   PARAGRAPH: "See " PLAIN, "the code" LINK with target A.java
 * </pre>
 * <p/>
 * It also knows the places a link can go to by name, its ids, given as GitHub gives them, so links written for
 * GitHub work here too (see {@link #idOf}): each heading has one made from its words, and an {@code <a id="...">} or
 * {@code <a name="...">} in the text is one where it stands.
 */
public final class MarkdownDocument {

    public enum BlockKind { HEADING, PARAGRAPH, LIST_ITEM, QUOTE, CODE, TABLE, RULE }

    /** ANCHOR: an {@code <a id="setup">} or {@code <a name="setup">} in the text; no text of its own, its target the id */
    public enum RunStyle { PLAIN, BOLD, ITALIC, CODE, LINK, IMAGE, ANCHOR }

    /**
     * Some text in one style. target: where a LINK or IMAGE points, an ANCHOR's id, else null. image: for a LINK that
     * is an image and nothing else, the image's own name, else null:
     * <pre>
     *     [![Quick start](docs/img/quickstart.png)](QuickStart.java)   // LINK "Quick start", target QuickStart.java,
     *                                                                  // image docs/img/quickstart.png
     * </pre>
     */
    public static final class Run {
        public final String text;
        public final RunStyle style;
        public final String target;
        public final String image;

        Run(String text, RunStyle style, String target) {
            this(text, style, target, null);
        }

        Run(String text, RunStyle style, String target, String image) {
            this.text = text;
            this.style = style;
            this.target = target;
            this.image = image;
        }
    }

    /** one block; which fields count depends on its kind */
    public static final class Block {
        public final BlockKind kind;
        public int level = 0;                                                  // HEADING: 1 to 6; LIST_ITEM: how deep, from 0
        public String marker = "";                                             // LIST_ITEM: "• " or "1. "
        public String language = "";                                           // CODE: what follows the opening fence
        public List<Run> runs = new ArrayList<Run>();                          // HEADING, PARAGRAPH, LIST_ITEM, QUOTE
        public final List<String> codeLines = new ArrayList<String>();        // CODE
        public final List<List<List<Run>>> tableRows = new ArrayList<List<List<Run>>>();   // TABLE: rows of cells, the heading row first
        public final List<Align> tableAlign = new ArrayList<Align>();         // TABLE: each column's, from the --- row (---: right)
        public String alert = "";                                              // QUOTE: a GitHub alert's kind - "TIP" for > [!TIP]

        Block(BlockKind kind) {
            this.kind = kind;
        }
    }

    /**
     * A heading of the document, for a table of contents or an outline: its level, its words, and the id a link
     * uses to go to it.
     * <pre>
     *     # Mizzen              level 1, id "mizzen", no parent
     *     ## Quick start        level 2, id "quick-start", parent: Mizzen
     *     #### From source      level 4, id "from-source", parent: Quick start (writers skip levels)
     * </pre>
     */
    public static final class Heading {
        public final int level;                 // 1 to 6
        public final String text;               // its words, the styles dropped: "Quick start"
        public final String id;                 // "quick-start": a link to "#quick-start" goes here
        public final Heading parent;            // the nearest heading above it with a lower level; null: none
        final int block;                        // its place in blocks

        Heading(int level, String text, String id, Heading parent, int block) {
            this.level = level;
            this.text = text;
            this.id = id;
            this.parent = parent;
            this.block = block;
        }

        /** Returns the heading as words, for a log or a test: "2 Quick start #quick-start". */
        @Override
        public String toString() {
            return level + " " + text + " #" + id;
        }
    }

    public final List<Block> blocks = new ArrayList<Block>();

    private List<Heading> headings;                     // worked out when first asked for: see ids()
    private Map<String, Integer> blockOfId;             // each id, in lower case, and the block it is in

    /** Returns the document's headings, top to bottom, each with its level, words, id and parent. */
    public List<Heading> headings() {
        ids();
        return headings;
    }

    /**
     * Returns the block a link's id goes to: a heading's, or the block an {@code <a id>} is in. -1: the document has
     * no such id. Case doesn't count, as on GitHub: a link written as "#Quick-Start" goes to "## Quick start".
     */
    public int blockOf(String id) {
        Integer block = ids().get(id.toLowerCase(Locale.ROOT));
        return block == null ? -1 : block;
    }

    /** Returns the heading at or above block, the one a reader in that block is under; null: none above it. */
    Heading headingAtOrAbove(int block) {
        Heading found = null;
        for (Heading heading : headings()) {
            if (heading.block > block) {
                break;
            }
            found = heading;
        }
        return found;
    }

    /**
     * Returns each id in the document, in lower case, with its block: the headings' ids (made here, once, as GitHub
     * makes them) and those of {@code <a id>} tags. The first time, it also makes the list of headings. Blocks are not
     * expected to change after the document is read: MarkdownParser makes it, and new text is a new document.
     */
    private Map<String, Integer> ids() {
        if (blockOfId != null) {
            return blockOfId;
        }
        List<Heading> found = new ArrayList<Heading>();
        Map<String, Integer> ids = new HashMap<String, Integer>();
        Map<String, Integer> repeats = new HashMap<String, Integer>();
        for (int b = 0; b < blocks.size(); b++) {
            Block block = blocks.get(b);
            for (Run run : block.runs) {
                if (run.style == RunStyle.ANCHOR && !ids.containsKey(run.target.toLowerCase(Locale.ROOT))) {
                    ids.put(run.target.toLowerCase(Locale.ROOT), b);
                }
            }
            if (block.kind == BlockKind.HEADING) {
                String text = textOf(block.runs);
                String id = unique(idOf(text), repeats);
                Heading parent = found.isEmpty() ? null : found.get(found.size() - 1);
                while (parent != null && parent.level >= block.level) {
                    parent = parent.parent;
                }
                found.add(new Heading(block.level, text, id, parent, b));
                if (!ids.containsKey(id)) {
                    ids.put(id, b);
                }
            }
        }
        headings = Collections.unmodifiableList(found);
        blockOfId = ids;
        return ids;
    }

    /** Returns a block's words, the styles dropped: the runs of "Quick **start**" are "Quick start". */
    static String textOf(List<Run> runs) {
        StringBuilder text = new StringBuilder();
        for (Run run : runs) {
            if (run.style != RunStyle.ANCHOR) {
                text.append(run.text);
            }
        }
        return text.toString().trim();
    }

    /**
     * Returns the id GitHub gives a heading with these words: lower case; letters, digits, - and _ kept, every other mark
     * dropped; each space a -. Documents written for GitHub link to their headings this way.
     * <pre>
     *     Quick start            quick-start
     *     1. Yes or no           1-yes-or-no
     *     What's new?            whats-new
     * </pre>
     */
    public static String idOf(String headingText) {
        StringBuilder id = new StringBuilder();
        for (char c : headingText.toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c) || c == '-' || c == '_' || Character.getType(c) == Character.NON_SPACING_MARK) {
                id.append(c);
            } else if (c == ' ') {
                id.append('-');
            }
        }
        return id.toString();
    }

    /** Returns id the first time, then id-1, id-2 and so on, as GitHub numbers headings with the same words. */
    private static String unique(String id, Map<String, Integer> repeats) {
        Integer seen = repeats.get(id);
        repeats.put(id, seen == null ? 1 : seen + 1);
        return seen == null ? id : id + "-" + seen;
    }
}

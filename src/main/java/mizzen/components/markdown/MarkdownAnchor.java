package mizzen.components.markdown;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Where a markdown link goes: a document, and an id in it. It is the link's target as its writer typed it,
 * {@code document#id}, with either part left out:
 * <pre>
 *     MarkdownAnchor.of("docs/BUILDING.md#native")    document "docs/BUILDING.md", id "native"
 *     MarkdownAnchor.of("#quick-start")               the document showing, id "quick-start"
 *     MarkdownAnchor.of("docs/BUILDING.md")           that document, its top
 * </pre>
 * Markdown itself gives nothing an id: the renderer does. MarkdownView does it as GitHub does, so links written
 * for GitHub work (see MarkdownDocument.idOf): each heading has an id made from its words, and an {@code <a id>}
 * or {@code <a name>} in the text is one. An escape such as %20 is read as the character it stands for.
 * <p/>
 * Only markdown documents are anchors: a link to a web page or to X.java goes to the view's onLink handlers.
 */
public final class MarkdownAnchor {

    /** the document, as the link names it (relative to the one showing); "": the document showing */
    public final String document;
    /** the id in it; "": the document's top */
    public final String id;

    /** The anchor for id in document; either can be "": the document showing, its top. */
    public MarkdownAnchor(String document, String id) {
        this.document = Objects.requireNonNull(document);
        this.id = Objects.requireNonNull(id);
    }

    /** Returns a link's target as an anchor: "docs/BUILDING.md#native", "#native" or "docs/BUILDING.md". */
    public static MarkdownAnchor of(String target) {
        int hash = target.indexOf('#');
        return hash < 0 ? new MarkdownAnchor(decoded(target), "")
                        : new MarkdownAnchor(decoded(target.substring(0, hash)), decoded(target.substring(hash + 1)));
    }

    /**
     * Is target a link to a markdown document or to a place in one, that a view can open itself? A .md file that
     * isn't on the web, or "#id" alone.
     * <pre>
     *     isAnchor("docs/A.md#b")   true          isAnchor("https://x.org/A.md")   false
     *     isAnchor("#b")            true          isAnchor("X.java")               false
     * </pre>
     */
    public static boolean isAnchor(String target) {
        String file = target.contains("#") ? target.substring(0, target.indexOf('#')) : target;
        return file.isEmpty() ? target.length() > 1 : file.toLowerCase().endsWith(".md") && !file.contains("://");
    }

    /**
     * Returns text with each %XX escape read as the character it stands for, as UTF-8 bytes: "quick%20start" is
     * "quick start". A % that starts no escape stays as it is.
     */
    static String decoded(String text) {
        if (text.indexOf('%') < 0) {
            return text;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = 0; i < text.length(); ) {
            if (text.charAt(i) == '%' && i + 2 < text.length() && isHex(text.charAt(i + 1)) && isHex(text.charAt(i + 2))) {
                bytes.write(Integer.parseInt(text.substring(i + 1, i + 3), 16));
                i += 3;
            } else {
                int codePoint = text.codePointAt(i);                          // a character outside 16 bits is two chars
                byte[] utf8 = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8);
                bytes.write(utf8, 0, utf8.length);
                i += Character.charCount(codePoint);
            }
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Is c a hexadecimal digit, 0-9, a-f or A-F? */
    private static boolean isHex(char c) {
        return Character.digit(c, 16) >= 0;
    }

    /** Returns the anchor in a link's form: "docs/BUILDING.md#native". */
    @Override
    public String toString() {
        return id.isEmpty() ? document : document + "#" + id;
    }

    /** Two anchors are the same when they name the same document and id. */
    @Override
    public boolean equals(Object other) {
        return other instanceof MarkdownAnchor && toString().equals(other.toString());
    }

    /** As the link's form's, so equal anchors have equal hash codes. */
    @Override
    public int hashCode() {
        return toString().hashCode();
    }
}

package mizzen.components.markdown;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;
import java.util.function.Function;

/**
 * Where a MarkdownView fetches what a document names: the document itself, the documents its links open, and its
 * pictures. As in a browser, a name goes in and bytes come out, and the caller knows what it asked for: a link wants
 * a document's text (read), an image wants a picture. Names are as links write them, relative to the first document's
 * folder ("docs/BUILDING.md", "docs/img/arch.png").
 * <pre>
 *     MarkdownView.reading("README.md")                                       // files, from the working folder
 *     MarkdownView.reading("index.md").readFrom(DocumentSource.resources(MyApp.class, "help"))   // in the jar
 *     MarkdownView.reading("index.md").readFrom(blobs::get)                   // a Map of bytes: fits as it is
 *     MarkdownView.reading("index.md").readFrom(DocumentSource.texts(docs::get))   // a Map of text: tests
 *     MarkdownView.reading("stdin").readFrom(DocumentSource.of("stdin", piped).orElse(DocumentSource.files(folder)))
 * </pre>
 * One method, bytes, makes a source, so any function from a name to bytes is one. A function to text is not:
 * texts(..) makes it one.
 * <p/>
 * A native binary (GraalVM) keeps only the resources it was told about: an app reading its documents or pictures with
 * resources(..) must have them in its native config, listed or traced, before the binary is built (see native/).
 */
public interface DocumentSource {

    /** Returns the bytes named path ("README.md", "docs/img/arch.png"); null: there is nothing by that name. */
    byte[] bytes(String path);

    /**
     * Returns the document's text, its bytes read as UTF-8; null: there is no such document (the view then says so).
     * <pre>
     *     String text = DocumentSource.files().read("README.md");
     * </pre>
     */
    default String read(String path) {
        byte[] bytes = bytes(path);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * Returns a source that asks this one first and other only when this one has nothing by a name: one source in
     * front of another. Chains are allowed: a.orElse(b).orElse(c).
     * <pre>
     *     DocumentSource.of("stdin", piped).orElse(DocumentSource.files(folder))   // "stdin": the piped text; others: files
     * </pre>
     */
    default DocumentSource orElse(DocumentSource other) {
        Objects.requireNonNull(other);
        DocumentSource first = this;
        return new DocumentSource() {
            @Override
            public byte[] bytes(String path) {
                byte[] bytes = first.bytes(path);
                return bytes != null ? bytes : other.bytes(path);
            }

            @Override
            public String read(String path) {                           // each source's own read: a text source keeps its text
                String text = first.read(path);
                return text != null ? text : other.read(path);
            }
        };
    }

    /**
     * Returns a source of the files in folder and under it: a name is resolved against folder and the file read, a
     * document or a picture alike.
     * <pre>
     *     DocumentSource docs = DocumentSource.files(Paths.get("/home/me/project"));
     *     docs.bytes("docs/img/arch.png");     // /home/me/project/docs/img/arch.png
     * </pre>
     */
    static DocumentSource files(Path folder) {
        return (path) -> {
            try {
                return Files.readAllBytes(folder.resolve(path));
            } catch (IOException | RuntimeException unreadable) {     // no such file, a folder, a bad name
                return null;
            }
        };
    }

    /** Returns a source of the files in the working folder: MarkdownView's default. */
    static DocumentSource files() {
        return files(Paths.get(""));
    }

    /**
     * Returns a source of the app's own resources, in its jar: help bundled with it, and its pictures. dir is the
     * folder of them, beside the class near ("help" beside mizzen/examples/Demo.class is mizzen/examples/help/);
     * "/help": from the jar's top.
     */
    static DocumentSource resources(Class<?> near, String dir) {
        String folder = dir.isEmpty() || dir.endsWith("/") ? dir : dir + "/";
        return (path) -> {
            try (InputStream in = near.getResourceAsStream(folder + path)) {
                if (in == null) {
                    return null;
                }
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) != -1; ) {
                    bytes.write(buffer, 0, n);
                }
                return bytes.toByteArray();
            } catch (IOException unreadable) {
                return null;
            }
        };
    }

    /** Returns a source of one document, by its name: text the app has (stdin read, generated Markdown). No pictures. */
    static DocumentSource of(String name, String text) {
        return texts((path) -> path.equals(name) ? text : null);
    }

    /**
     * Returns a source of text only, from anything that gives a document's text for a name: a Map in a test,
     * generated Markdown. It has no pictures, so its images stay their words. (A function to bytes needs no help: it
     * is a source as it is.)
     * <pre>
     *     view.readFrom(DocumentSource.texts(docs::get));
     * </pre>
     */
    static DocumentSource texts(Function<String, String> text) {
        Objects.requireNonNull(text);
        return new DocumentSource() {
            @Override
            public byte[] bytes(String path) {                          // asked for bytes, it gives the text's
                String t = text.apply(path);
                return t == null ? null : t.getBytes(StandardCharsets.UTF_8);
            }

            @Override
            public String read(String path) {                           // the text itself: no round trip
                return text.apply(path);
            }
        };
    }
}

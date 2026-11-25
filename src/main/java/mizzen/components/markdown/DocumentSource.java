package mizzen.components.markdown;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

/**
 * Where a MarkdownView reads its documents from: a document's text from its path, the path as links name it
 * ("docs/BUILDING.md", relative to the first document's folder). One method, so any lambda is a source.
 * <pre>
 *     MarkdownView.reading("README.md")                                       // files, from the working folder
 *     MarkdownView.reading("index.md").readFrom(DocumentSource.resources(MyApp.class, "help"))   // in the jar
 *     MarkdownView.reading("index.md").readFrom(docs::get)                    // a Map: tests, generated text
 *     MarkdownView.reading("stdin").readFrom(DocumentSource.of("stdin", piped).orElse(DocumentSource.files(folder)))
 * </pre>
 * A native binary (GraalVM) keeps only the resources it was told about: an app reading its documents with
 * resources(..) must have them in its native config, listed or traced, before the binary is built (see native/).
 */
public interface DocumentSource {

    /** the document's text; null: there is no such document (the view then says so) */
    String read(String path);

    /** this source's document, or other's when this one has none */
    default DocumentSource orElse(DocumentSource other) {
        Objects.requireNonNull(other);
        return (path) -> {
            String text = read(path);
            return text != null ? text : other.read(path);
        };
    }

    /** files in folder and under it, read as UTF-8; a path is relative to folder */
    static DocumentSource files(Path folder) {
        return (path) -> {
            try {
                return new String(Files.readAllBytes(folder.resolve(path)), StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException unreadable) {     // no such file, a folder, a bad name
                return null;
            }
        };
    }

    /** files from the working folder: MarkdownView's default */
    static DocumentSource files() {
        return files(Paths.get(""));
    }

    /**
     * The app's own resources, in its jar: help bundled with it. dir is the folder of them, beside the class near
     * ("help" beside mizzen/examples/Demo.class is mizzen/examples/help/); "/help": from the jar's top.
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
                return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            } catch (IOException unreadable) {
                return null;
            }
        };
    }

    /** one document, by its name: text the app has (stdin read, generated markdown) */
    static DocumentSource of(String name, String text) {
        return (path) -> path.equals(name) ? text : null;
    }
}

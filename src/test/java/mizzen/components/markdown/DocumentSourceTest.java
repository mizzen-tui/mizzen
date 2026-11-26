package mizzen.components.markdown;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import junit.framework.TestCase;

/**
 * One fetch, as in a browser: a name in, bytes out; text is the bytes as UTF-8. Files and resources give documents
 * and pictures alike; a source of text (texts, of) has no pictures beyond its text's bytes; orElse asks one source,
 * then the next.
 */
public class DocumentSourceTest extends TestCase {

    private static final byte[] PICTURE = {(byte) 0x89, 'P', 'N', 'G', 0, (byte) 0xff};    // bytes that aren't UTF-8 text

    public void testFilesGiveBytesAndTextRelativeToTheFolder() throws Exception {
        Path folder = Files.createTempDirectory("docs");
        Files.createDirectories(folder.resolve("img"));
        Files.write(folder.resolve("img/a.png"), PICTURE);
        Files.write(folder.resolve("README.md"), "# Résumé".getBytes(StandardCharsets.UTF_8));
        DocumentSource files = DocumentSource.files(folder);
        assertTrue("the picture's bytes as they are", Arrays.equals(PICTURE, files.bytes("img/a.png")));
        assertEquals("text: the bytes as UTF-8", "# Résumé", files.read("README.md"));
        assertNull("nothing by that name", files.bytes("gone.png"));
        assertNull(files.read("gone.md"));
    }

    public void testAFunctionToBytesIsASourceAsItIs() {
        Map<String, byte[]> blobs = new HashMap<String, byte[]>();
        blobs.put("a.png", PICTURE);
        DocumentSource source = blobs::get;
        assertSame(PICTURE, source.bytes("a.png"));
    }

    public void testTextsGiveTheTextItselfAndItsBytes() {
        Map<String, String> docs = new HashMap<String, String>();
        docs.put("A.md", "# Ä");
        DocumentSource texts = DocumentSource.texts(docs::get);
        assertEquals("# Ä", texts.read("A.md"));
        assertTrue(Arrays.equals("# Ä".getBytes(StandardCharsets.UTF_8), texts.bytes("A.md")));
        assertNull(texts.bytes("B.md"));
    }

    public void testOrElseAsksTheNextOnlyWhenTheFirstHasNothing() {
        Map<String, byte[]> blobs = new HashMap<String, byte[]>();
        blobs.put("a.png", PICTURE);
        blobs.put("stdin", "from the folder".getBytes(StandardCharsets.UTF_8));
        DocumentSource source = DocumentSource.of("stdin", "piped").orElse(blobs::get);
        assertEquals("the first has it", "piped", source.read("stdin"));
        assertSame("the first has nothing by that name", PICTURE, source.bytes("a.png"));
        assertNull("neither has it", source.bytes("b.png"));
    }

    public void testResourcesGiveBytes() {
        DocumentSource jar = DocumentSource.resources(DocumentSourceTest.class, "/mizzen/components/markdown");
        assertNotNull("this test's own class file", jar.bytes("DocumentSourceTest.class"));
        assertNull(jar.bytes("NotThere.class"));
    }
}

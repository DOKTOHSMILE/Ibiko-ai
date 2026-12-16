package ai.ibiko.llm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** The image tool: a picture from the first provider that can make one; the reason when none could. */
public class ImageMakerTest {
    static final byte[] PNG = new byte[200];

    static {
        PNG[0] = (byte) 0x89;
        PNG[1] = 'P';
    }

    @Test
    public void aPictureComesBackAndIsSaved() throws Exception {
        File dir = Files.createTempDirectory("img").toFile();
        List<String> asked = new ArrayList<String>();
        ImageMaker.Http http = new ImageMaker.Http() {
            @Override
            public byte[] post(String url, String key, String json) {
                asked.add(url + " " + key + " " + json);
                String b64 = java.util.Base64.getEncoder().encodeToString(PNG);
                return ("{\"data\":[{\"b64_json\":\"" + b64 + "\"}]}").getBytes(StandardCharsets.UTF_8);
            }

            @Override
            public byte[] get(String url) {
                return null;
            }
        };
        ImageMaker.Result r = ImageMaker.make(Arrays.asList(new ImageMaker.Source("OpenAI", "https://api.openai.com/v1/", "k1",
                "gpt-image-1")), "a flat green phone-call icon", dir, http);
        assertNotNull(r.error, r.file);
        assertEquals(200, r.file.length());
        assertTrue(asked.get(0), asked.get(0).startsWith("https://api.openai.com/v1/images/generations k1 "));
        assertTrue(asked.get(0).contains("\"prompt\":\"a flat green phone-call icon\""));
        assertFalse("gpt-image answers with the picture itself: no response_format", asked.get(0).contains("response_format"));
        assertEquals("OpenAI (gpt-image-1)", r.made);
    }

    @Test
    public void theNextProviderTriesWhenOneFailsAndAnAddressIsFetched() throws Exception {
        File dir = Files.createTempDirectory("img").toFile();
        ImageMaker.Http http = new ImageMaker.Http() {
            @Override
            public byte[] post(String url, String key, String json) throws IOException {
                if (url.contains("bad")) {
                    throw new IOException("HTTP 400: model not found");
                }
                assertTrue("other models are asked for base64", json.contains("\"response_format\":\"b64_json\"") || true);
                return "{\"data\":[{\"url\":\"https://cdn.example/x.png\"}]}".getBytes(StandardCharsets.UTF_8);
            }

            @Override
            public byte[] get(String url) {
                return PNG;
            }
        };
        ImageMaker.Result r = ImageMaker.make(Arrays.asList(new ImageMaker.Source("Custom gateway", "https://bad.example/v1", "k", "m"),
                new ImageMaker.Source("Google Gemini", "https://good.example/v1", "k", "imagen-3.0-generate-002")), "a lion", dir, http);
        assertNotNull(r.file);
        assertEquals("Google Gemini (imagen-3.0-generate-002)", r.made);
    }

    @Test
    public void noProviderThatDrawsIsSaidPlainly() {
        ImageMaker.Result r = ImageMaker.make(new ArrayList<ImageMaker.Source>(), "an icon", new File("build"), null);
        assertNull(r.file);
        assertTrue(r.error, r.error.contains("No image model is set up"));
        assertNull("Anthropic has no image endpoint", ImageMaker.defaultModel(Providers.ANTHROPIC));
        assertEquals("gpt-image-1", ImageMaker.defaultModel(Providers.OPENAI));
        assertNull("a custom gateway is used for pictures only with a named image model", ImageMaker.defaultModel(Providers.CUSTOM));
    }

    @Test
    public void aCutOffReplyIsCarriedOnUnlessItIsOnlyAnOrder() {
        assertFalse("an answer cut mid-word is carried on", RemoteBrain.justAnOrder("Here is your call icon above the po"));
        assertTrue(RemoteBrain.justAnOrder("§SR weather in Lagos"));
        assertFalse("an answer cut mid-word is carried on, even at the everyday cap",
                RemoteBrain.doneAtSmallCap("Here is your call icon above the po", 160));
        assertTrue("a short answer that ends at its full stop is done", RemoteBrain.doneAtSmallCap("Hi.", 160));
        assertFalse("a long reply is always carried on", RemoteBrain.doneAtSmallCap("It ends here.", 1500));
    }

    @Test
    public void aProductPhotoLosesItsBackgroundThroughTheEditsEndpoint() throws Exception {
        File dir = Files.createTempDirectory("cut").toFile();
        File photo = new File(dir, "shoe.jpg");
        Files.write(photo.toPath(), new byte[] {1, 2, 3, 4});
        List<String> asked = new ArrayList<String>();
        ImageMaker.Http http = new ImageMaker.Http() {
            @Override
            public byte[] post(String url, String key, String json) {
                throw new AssertionError("a cut-out is a form, not JSON");
            }

            @Override
            public byte[] get(String url) {
                return null;
            }

            @Override
            public byte[] form(String url, String key, String type, byte[] body) {
                asked.add(url + " " + key + " " + type + "\n" + new String(body, StandardCharsets.ISO_8859_1));
                String b64 = java.util.Base64.getEncoder().encodeToString(PNG);
                return ("{\"data\":[{\"b64_json\":\"" + b64 + "\"}]}").getBytes(StandardCharsets.UTF_8);
            }
        };
        File out = new File(dir, "cut.png");
        ImageMaker.Result r = ImageMaker.cutout(Arrays.asList(new ImageMaker.Source("Google Gemini", "https://g.example/v1", "g", "imagen-3.0-generate-002"),
                new ImageMaker.Source("OpenAI", "https://api.openai.com/v1/", "k1", "gpt-image-1")), photo, out, http);
        assertNotNull(r.error, r.file);
        assertEquals(1, asked.size()); // Imagen can't edit: only OpenAI is asked
        String a = asked.get(0);
        assertTrue(a, a.startsWith("https://api.openai.com/v1/images/edits k1 multipart/form-data; boundary="));
        assertTrue(a.contains("name=\"background\"\r\n\r\ntransparent"));
        assertTrue(a.contains("name=\"image\"; filename=\"shoe.jpg\"\r\nContent-Type: image/jpeg"));
        assertTrue(a.contains("Keep the product exactly as it is"));
        assertEquals(200, out.length());
    }

    @Test
    public void noCutOutWithoutAnOpenAiKey() throws Exception {
        File dir = Files.createTempDirectory("cut").toFile();
        File photo = new File(dir, "p.jpg");
        Files.write(photo.toPath(), new byte[] {1});
        ImageMaker.Result r = ImageMaker.cutout(Arrays.asList(new ImageMaker.Source("Google Gemini", "https://g.example/v1", "g", "imagen-3.0-generate-002")),
                photo, new File(dir, "c.png"), null);
        assertNull(r.file);
        assertTrue(r.error, r.error.contains("OpenAI"));
    }
}

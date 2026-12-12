package ai.ibiko.llm;

import ai.ibiko.brain.MiniJson;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Animates a scene's picture into a short clip with an AI video model the pilot has a key for: OpenAI's Sora
 * ({@code /v1/videos}) or Google's Veo (the Gemini API's long-running {@code predictLongRunning}). Each job is started,
 * asked after until it is done, and the clip saved. These models charge per clip, so Ibiko only calls them when the
 * owner turned AI video on. Pure Java: the network is behind {@link Net}.
 */
public final class VideoMaker {
    private VideoMaker() {
    }

    public static final String SORA = "sora", VEO = "veo";
    static final String GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta";

    /** One provider that can animate: which kind, where, with which key and model. */
    public static final class Source {
        public final String kind, name, address, key, model;

        public Source(String kind, String name, String address, String key, String model) {
            this.kind = kind;
            this.name = name;
            this.address = address;
            this.key = key;
            this.model = model;
        }
    }

    /** A clip made (its file) or why not. */
    public static final class Result {
        public final File file;
        public final String error, made;

        Result(File file, String error, String made) {
            this.file = file;
            this.error = error;
            this.made = made;
        }
    }

    /** The network: one request (method, address, header name/value pairs, body or null) answering the body. */
    public interface Net {
        byte[] call(String method, String url, String[] headers, byte[] body) throws IOException;

        /** Waits between asking after a job. */
        void pause(long ms);
    }

    /** The providers that can animate, in the pilot's order: OpenAI (Sora) and Google Gemini (Veo). */
    public static List<Source> sources(ProviderStore store) {
        List<Source> out = new ArrayList<Source>();
        for (Providers p : store.order()) {
            String key = store.key(p);
            if (key == null || key.trim().isEmpty()) {
                continue;
            }
            if (p == Providers.OPENAI && !store.address(p).trim().isEmpty()) {
                out.add(new Source(SORA, "OpenAI Sora", store.address(p).replaceAll("/+$", ""), key.trim(), "sora-2"));
            } else if (p == Providers.GEMINI) {
                out.add(new Source(VEO, "Google Veo", GEMINI_BASE, key.trim(), "veo-3.0-fast-generate-001"));
            }
        }
        return out;
    }

    /** The motion asked for: what the scene shows, its camera, gentle natural movement, no words. */
    public static String prompt(String shows, String camera, String style) {
        String move;
        switch (camera == null ? "" : camera) {
            case "pull-out": move = "slow pull-out"; break;
            case "pan-left": move = "slow pan to the left"; break;
            case "pan-right": move = "slow pan to the right"; break;
            case "rise": move = "slow upward crane"; break;
            case "drift": move = "gentle handheld drift"; break;
            default: move = "slow push-in";
        }
        return "Animate this photograph as a cinematic commercial shot: " + (shows == null ? "" : shows.trim()) + ". Camera: " + move
                + ". Subtle, natural motion of people, light and surroundings; keep faces, places and products as they are."
                + (style == null || style.isEmpty() ? "" : " Look: " + style + ".") + " No text, no captions, no logos.";
    }

    /** Sora's size for a format: tall or wide. */
    static String soraSize(boolean tall) {
        return tall ? "720x1280" : "1280x720";
    }

    /** A multipart form: text fields and, when given, the picture as input_reference. Returns {content type, body}. */
    static Object[] form(Map<String, String> fields, byte[] picture) {
        String edge = "ibiko" + Long.toHexString(System.nanoTime());
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try {
            for (Map.Entry<String, String> f : fields.entrySet()) {
                b.write(("--" + edge + "\r\nContent-Disposition: form-data; name=\"" + f.getKey() + "\"\r\n\r\n" + f.getValue() + "\r\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
            if (picture != null) {
                b.write(("--" + edge + "\r\nContent-Disposition: form-data; name=\"input_reference\"; filename=\"scene.jpg\"\r\n"
                        + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                b.write(picture);
                b.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }
            b.write(("--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return new Object[] {"multipart/form-data; boundary=" + edge, b.toByteArray()};
    }

    /** Veo's request: the prompt, the picture to start from, the aspect. */
    static String veoBody(String prompt, byte[] picture, boolean tall) {
        Map<String, Object> inst = new LinkedHashMap<String, Object>();
        inst.put("prompt", prompt);
        if (picture != null) {
            Map<String, Object> img = new LinkedHashMap<String, Object>();
            img.put("bytesBase64Encoded", java.util.Base64.getEncoder().encodeToString(picture));
            img.put("mimeType", "image/jpeg");
            inst.put("image", img);
        }
        Map<String, Object> params = new LinkedHashMap<String, Object>();
        params.put("aspectRatio", tall ? "9:16" : "16:9");
        Map<String, Object> req = new LinkedHashMap<String, Object>();
        List<Object> list = new ArrayList<Object>();
        list.add(inst);
        req.put("instances", list);
        req.put("parameters", params);
        return MiniJson.write(req);
    }

    static Map<String, Object> json(byte[] b) throws IOException {
        try {
            return MiniJson.obj(MiniJson.parse(new String(b, StandardCharsets.UTF_8)));
        } catch (RuntimeException e) {
            throw new IOException("the answer couldn't be read");
        }
    }

    static String error(Map<String, Object> m, String otherwise) {
        Object e = m.get("error");
        if (e instanceof Map) {
            return MiniJson.str(MiniJson.obj(e).get("message"), otherwise);
        }
        return e instanceof String ? (String) e : otherwise;
    }

    /**
     * Animates {@code picture} (a JPEG sized for the format: 720×1280 tall or 1280×720 wide) into a clip of about
     * {@code seconds}, trying each source in turn, and saves it as {@code out}. Gives up on a job after
     * {@code waitMs}. The reply names what went wrong when none could.
     */
    public static Result animate(List<Source> sources, byte[] picture, String prompt, int seconds, boolean tall, File out, Net net,
            long waitMs) {
        if (sources.isEmpty()) {
            return new Result(null, "No video model is set up: add an OpenAI or Google Gemini key in AI providers.", null);
        }
        StringBuilder why = new StringBuilder();
        for (Source s : sources) {
            try {
                byte[] clip = VEO.equals(s.kind) ? veo(s, picture, prompt, tall, net, waitMs) : sora(s, picture, prompt, seconds, tall, net, waitMs);
                if (clip == null || clip.length < 1024) {
                    throw new IOException("the clip came back empty");
                }
                out.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(out)) {
                    o.write(clip);
                }
                return new Result(out, null, s.name + " (" + s.model + ")");
            } catch (IOException | RuntimeException e) {
                why.append(why.length() == 0 ? "" : "; ").append(s.name).append(": ")
                        .append(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
        }
        return new Result(null, "The clip couldn't be made (" + why + ").", null);
    }

    static byte[] sora(Source s, byte[] picture, String prompt, int seconds, boolean tall, Net net, long waitMs) throws IOException {
        Map<String, String> f = new LinkedHashMap<String, String>();
        f.put("model", s.model);
        f.put("prompt", prompt);
        f.put("seconds", seconds <= 4 ? "4" : seconds <= 8 ? "8" : "12");
        f.put("size", soraSize(tall));
        Object[] form = form(f, picture);
        String[] auth = {"Authorization", "Bearer " + s.key};
        Map<String, Object> job = json(net.call("POST", s.address + "/videos",
                new String[] {"Authorization", "Bearer " + s.key, "Content-Type", (String) form[0]}, (byte[]) form[1]));
        String id = MiniJson.str(job.get("id"), "");
        if (id.isEmpty()) {
            throw new IOException(error(job, "no job was started"));
        }
        long until = System.currentTimeMillis() + waitMs;
        while (true) {
            String status = MiniJson.str(job.get("status"), "");
            if ("completed".equals(status)) {
                return net.call("GET", s.address + "/videos/" + id + "/content", auth, null);
            }
            if ("failed".equals(status) || "cancelled".equals(status)) {
                throw new IOException(error(job, "the job " + status));
            }
            if (System.currentTimeMillis() > until) {
                throw new IOException("it took too long");
            }
            net.pause(10_000);
            job = json(net.call("GET", s.address + "/videos/" + id, auth, null));
        }
    }

    static byte[] veo(Source s, byte[] picture, String prompt, boolean tall, Net net, long waitMs) throws IOException {
        String[] auth = {"x-goog-api-key", s.key};
        Map<String, Object> op = json(net.call("POST", s.address + "/models/" + s.model + ":predictLongRunning",
                new String[] {"x-goog-api-key", s.key, "Content-Type", "application/json"},
                veoBody(prompt, picture, tall).getBytes(StandardCharsets.UTF_8)));
        String name = MiniJson.str(op.get("name"), "");
        if (name.isEmpty()) {
            throw new IOException(error(op, "no job was started"));
        }
        long until = System.currentTimeMillis() + waitMs;
        while (!Boolean.TRUE.equals(op.get("done"))) {
            if (System.currentTimeMillis() > until) {
                throw new IOException("it took too long");
            }
            net.pause(10_000);
            op = json(net.call("GET", s.address + "/" + name, auth, null));
        }
        if (op.get("error") != null) {
            throw new IOException(error(op, "the job failed"));
        }
        Map<String, Object> resp = MiniJson.obj(MiniJson.obj(op.get("response")).get("generateVideoResponse"));
        List<Object> samples = MiniJson.list(resp.get("generatedSamples"));
        if (samples.isEmpty()) {
            throw new IOException("no clip came back (it may have been held back by the provider's safety check)");
        }
        String uri = MiniJson.str(MiniJson.obj(MiniJson.obj(samples.get(0)).get("video")).get("uri"), "");
        if (uri.isEmpty()) {
            throw new IOException("no clip address came back");
        }
        return net.call("GET", uri, auth, null);
    }

    /** The web, for the app: https only, so a key never travels in the clear. */
    public static final Net WEB = new Net() {
        @Override
        public byte[] call(String method, String url, String[] headers, byte[] body) throws IOException {
            if (url == null || !url.toLowerCase(java.util.Locale.US).startsWith("https://")) {
                throw new IOException("the address must start with https://, so your key isn't sent in the clear");
            }
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(180000);
            c.setRequestMethod(method);
            c.setInstanceFollowRedirects(true);
            for (int i = 0; i + 1 < headers.length; i += 2) {
                c.setRequestProperty(headers[i], headers[i + 1]);
            }
            if (body != null) {
                c.setDoOutput(true);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(body);
                }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            byte[] b = ImageMaker.read(in);
            if (code >= 400) {
                String said = new String(b, StandardCharsets.UTF_8);
                try {
                    said = error(json(b), said);
                } catch (IOException ignored) {
                    // not JSON
                }
                throw new IOException("HTTP " + code + ": " + (said.length() > 200 ? said.substring(0, 200) : said));
            }
            return b;
        }

        @Override
        public void pause(long ms) {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    };
}

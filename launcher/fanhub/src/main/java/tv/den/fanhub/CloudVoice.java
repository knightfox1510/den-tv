package tv.den.fanhub;

import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * The same voices as Gemini's (Charon, Orus, Kore...), from Google Cloud Text-to-Speech, its "Chirp 3 HD" voices:
 * quicker, and with a monthly free allowance instead of Gemini's few lines a minute. Needs a Google Cloud key with
 * the Text-to-Speech API switched on (phone: TV → Keys). The key stays here, like the Gemini key.
 */
final class CloudVoice {
    static final String API = "https://texttospeech.googleapis.com/v1/";

    private CloudVoice() {}

    /** The Chirp 3 HD voice for a Gemini voice's name and a language: "en-IN-Chirp3-HD-Charon". */
    static String voiceName(String voice, String lang) {
        String code = lang != null && lang.startsWith("hi") ? "hi-IN" : "en-IN";
        return code + "-Chirp3-HD-" + voice;
    }

    static String body(String text, String voice, String lang) throws JSONException {
        String code = lang != null && lang.startsWith("hi") ? "hi-IN" : "en-IN";
        return new JSONObject()
                .put("input", new JSONObject().put("text", text))
                .put("voice", new JSONObject().put("languageCode", code).put("name", voiceName(voice, lang)))
                .put("audioConfig", new JSONObject().put("audioEncoding", "LINEAR16").put("sampleRateHertz", GeminiVoice.RATE))
                .toString();
    }

    /** 16-bit mono PCM at 24 kHz. */
    static byte[] speak(String key, String text, String voice, String lang) throws IOException, JSONException {
        JSONObject r = post(API + "text:synthesize?key=" + URLEncoder.encode(key, "UTF-8"), body(text, voice, lang));
        GeminiUse.cloud(text.length());
        String audio = r.optString("audioContent");
        if (audio.isEmpty()) throw new IOException("Text-to-Speech sent no audio");
        return pcm(Base64.decode(audio, Base64.DEFAULT));
    }

    /** LINEAR16 comes as a WAV file: the samples are its "data" chunk. */
    static byte[] pcm(byte[] wav) {
        if (wav.length < 12 || wav[0] != 'R' || wav[1] != 'I' || wav[2] != 'F' || wav[3] != 'F') return wav;
        int i = 12;
        while (i + 8 <= wav.length) {
            int size = (wav[i + 4] & 0xff) | (wav[i + 5] & 0xff) << 8 | (wav[i + 6] & 0xff) << 16 | (wav[i + 7] & 0xff) << 24;
            if (wav[i] == 'd' && wav[i + 1] == 'a' && wav[i + 2] == 't' && wav[i + 3] == 'a') {
                int from = i + 8, n = Math.min(size < 0 ? Integer.MAX_VALUE : size, wav.length - from);
                byte[] out = new byte[n];
                System.arraycopy(wav, from, out, 0, n);
                return out;
            }
            i += 8 + Math.max(0, size) + (size & 1);
        }
        return wav;
    }

    /** Whether the key works (lists the Indian English voices). */
    static void check(String key) throws IOException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL(API + "voices?languageCode=en-IN&key=" + URLEncoder.encode(key, "UTF-8")).openConnection();
        c.setConnectTimeout(8_000);
        c.setReadTimeout(10_000);
        try {
            int code = c.getResponseCode();
            if (code / 100 != 2) throw new IOException("Text-to-Speech answered HTTP " + code + why(c));
        } finally { c.disconnect(); }
    }

    private static JSONObject post(String url, String body) throws IOException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8_000);
        c.setReadTimeout(15_000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        try {
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            if (code / 100 != 2) throw new IOException("Text-to-Speech answered HTTP " + code + why(c));
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) { b.write(buf, 0, n); if (b.size() > 8_000_000) throw new IOException("too long"); }
                return new JSONObject(b.toString("UTF-8"));
            }
        } finally {
            c.disconnect();
        }
    }

    /** Google's own reason, shortened ("API has not been used in project..." and the like). */
    private static String why(HttpURLConnection c) {
        try (InputStream e = c.getErrorStream()) {
            if (e == null) return "";
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = e.read(buf)) > 0 && b.size() < 20_000) b.write(buf, 0, n);
            String s = b.toString("UTF-8");
            String m = new JSONObject(s).optJSONObject("error") == null ? "" : new JSONObject(s).optJSONObject("error").optString("message");
            return m.isEmpty() ? "" : ": " + (m.length() > 160 ? m.substring(0, 160) + "…" : m);
        } catch (Exception x) { return ""; }
    }
}

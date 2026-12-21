package tv.den.fanhub;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Gemini's own voices for the voice assistant: a line of text becomes speech (16-bit mono PCM at 24 kHz) in one of
 * Gemini's voices, in an Indian English accent or Hindi. Home asks for it (VoiceProvider) and plays it; when there's
 * no key or no internet, Home uses the TV's own voice instead. The key stays here and is never handed to Home.
 */
final class GeminiVoice {
    static final int RATE = 24_000;
    /** Text-to-speech models, newest first; a model the key can't use moves on to the next. */
    static final String[] MODELS = {"gemini-2.5-flash-preview-tts", "gemini-2.5-flash-tts", "gemini-2.5-pro-preview-tts"};
    /** The voices offered on the phone: {name, how it sounds}. */
    static final String[][] VOICES = {
            {"Charon", "male · deep and calm"}, {"Orus", "male · firm"}, {"Iapetus", "male · clear"}, {"Algenib", "male · gravelly"},
            {"Puck", "male · upbeat"}, {"Fenrir", "male · lively"}, {"Kore", "female · firm"}, {"Aoede", "female · light"}};

    private GeminiVoice() {}

    private static volatile int working;

    static boolean known(String voice) {
        for (String[] v : VOICES) if (v[0].equals(voice)) return true;
        return false;
    }

    /** How to say it: the accent or language, then the words. */
    static String prompt(String text, String lang) {
        String how = lang != null && lang.startsWith("hi") ? "Say this in natural Hindi, warmly and clearly"
                : lang != null && !lang.isEmpty() && !lang.startsWith("en") ? "Say this naturally, in the language it's written in"
                : "Say this in a calm, warm Indian English accent, like a polite butler";
        return how + ": " + text;
    }

    static byte[] speak(String key, String text, String voice, String lang) throws IOException, JSONException {
        JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", prompt(text, lang))))))
                .put("generationConfig", new JSONObject().put("responseModalities", new JSONArray().put("AUDIO"))
                        .put("speechConfig", new JSONObject().put("voiceConfig", new JSONObject().put("prebuiltVoiceConfig", new JSONObject().put("voiceName", voice)))));
        IOException last = null;
        for (int k = 0; k < MODELS.length; k++) {
            int i = (working + k) % MODELS.length;   // the model that worked last time first: no waiting on one the key can't use
            String m = MODELS[i];
            try {
                byte[] out = pcm(post("https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent", body.toString(), key));
                working = i;
                return out;
            } catch (IOException e) {
                last = e;
                if (!String.valueOf(e.getMessage()).contains("HTTP 404") && !String.valueOf(e.getMessage()).contains("HTTP 400")) throw e;
            }
        }
        throw last == null ? new IOException("no voice model") : last;
    }

    /** The audio in Gemini's answer (base64 PCM in inlineData). */
    static byte[] pcm(JSONObject r) throws IOException {
        JSONArray cands = r.optJSONArray("candidates");
        JSONObject content = cands == null || cands.length() == 0 ? null : cands.optJSONObject(0).optJSONObject("content");
        JSONArray parts = content == null ? null : content.optJSONArray("parts");
        for (int i = 0; parts != null && i < parts.length(); i++) {
            JSONObject in = parts.optJSONObject(i) == null ? null : parts.optJSONObject(i).optJSONObject("inlineData");
            if (in != null && !in.optString("data").isEmpty()) return Base64.decode(in.optString("data"), Base64.DEFAULT);
        }
        throw new IOException("Gemini sent no audio");
    }

    private static JSONObject post(String url, String body, String key) throws IOException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8_000);
        c.setReadTimeout(20_000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("x-goog-api-key", key);
        try {
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            GeminiUse.add("speech", code == 429);
            if (code / 100 != 2) throw new IOException("Gemini voice answered HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) { b.write(buf, 0, n); if (b.size() > 6_000_000) throw new IOException("too long"); }
                JSONObject answer = new JSONObject(b.toString("UTF-8"));
                GeminiUse.used(url, null, answer);
                return answer;
            }
        } finally {
            c.disconnect();
        }
    }

    static List<String[]> voices() { return java.util.Arrays.asList(VOICES); }
}

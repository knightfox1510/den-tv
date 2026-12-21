package tv.den.fanhub;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

/**
 * Speech in Gemini's voices for den-tv's Home (its DenVoice): call "tts" with the text, and extras voice and lang;
 * the answer's "pcm" is 16-bit mono at "rate" Hz, or "error". Only an app with den-tv's key may call it, so no other
 * app can spend the Gemini key, which never leaves the Fan Hub.
 */
public final class VoiceProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    private boolean ours() {
        int uid = Binder.getCallingUid();
        return uid == Process.myUid() || getContext().getPackageManager().checkSignatures(uid, Process.myUid()) == PackageManager.SIGNATURE_MATCH;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        GeminiUse.init(getContext());
        if (ours() && "brief".equals(method)) {   // the morning or evening brief, for Home to say and show
            try { out.putString("json", Brief.make(getContext(), System.currentTimeMillis()).toString()); } catch (Exception e) { out.putString("error", String.valueOf(e.getMessage())); }
            return out;
        }
        if (ours() && "engine".equals(method)) {   // which voice will speak: "cloud", "gemini", "resting" (Gemini's limit) or "none"
            out.putString("engine", engine(getContext()));
            return out;
        }
        if (!ours() || !"tts".equals(method) || arg == null || arg.trim().isEmpty() || arg.length() > 1500) { out.putString("error", "refused"); return out; }
        String voice = extras == null ? "" : extras.getString("voice", "");
        String lang = extras == null ? "" : extras.getString("lang", "");
        if (!GeminiVoice.known(voice)) { out.putString("error", "unknown voice"); return out; }
        byte[] pcm = null;
        String cloud = Keys.key(getContext(), "tts");
        String key0 = Store.geminiKey(getContext());
        boolean hd = extras != null && extras.getBoolean("hd", false);
        if (hd && !key0.isEmpty() && System.currentTimeMillis() >= restingUntil) {   // the brief in Gemini's own voice, when chosen
            try { pcm = GeminiVoice.speak(key0, arg, voice, lang); }
            catch (Exception e) { if (String.valueOf(e.getMessage()).contains("429")) restingUntil = System.currentTimeMillis() + 10 * 60_000L; }
        }
        if (pcm == null && !cloud.isEmpty()) {
            try { pcm = CloudVoice.speak(cloud, arg, voice, lang); }
            catch (Exception e) { out.putString("error", String.valueOf(e.getMessage())); }
        }
        String key = Store.geminiKey(getContext());
        if (pcm == null && !key.isEmpty() && System.currentTimeMillis() >= restingUntil) {
            try { pcm = GeminiVoice.speak(key, arg, voice, lang); }
            catch (Exception e) {
                out.putString("error", String.valueOf(e.getMessage()));
                // Over Gemini's limit (a few lines a minute, a few dozen a day): rest it a while, so Home uses the TV's
                // own voice at once instead of waiting on a refusal every time.
                if (String.valueOf(e.getMessage()).contains("429")) restingUntil = System.currentTimeMillis() + 10 * 60_000L;
            }
        }
        if (pcm == null) { if (!out.containsKey("error")) out.putString("error", key.isEmpty() && cloud.isEmpty() ? "no key" : "resting"); return out; }
        out.remove("error");
        out.putInt("rate", GeminiVoice.RATE);
        if (pcm.length < 400_000) { out.putByteArray("pcm", pcm); return out; }
        // A long line is more than one call between apps can carry: it goes through a pipe instead.
        try {
            android.os.ParcelFileDescriptor[] pipe = android.os.ParcelFileDescriptor.createPipe();
            byte[] all = pcm;
            new Thread(() -> {
                try (java.io.OutputStream o = new android.os.ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) { o.write(all); }
                catch (java.io.IOException ignored) { }
            }).start();
            out.putParcelable("pipe", pipe[0]);
            out.putInt("length", pcm.length);
        } catch (java.io.IOException e) { out.putString("error", "pipe"); }
        return out;
    }

    private static volatile long restingUntil;

    static String engine(android.content.Context ctx) {
        if (!Keys.key(ctx, "tts").isEmpty()) return "cloud";
        if (Store.geminiKey(ctx).isEmpty()) return "none";
        return System.currentTimeMillis() < restingUntil ? "resting" : "gemini";
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}

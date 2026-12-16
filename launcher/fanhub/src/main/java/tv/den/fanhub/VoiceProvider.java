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
        if (!ours() || !"tts".equals(method) || arg == null || arg.trim().isEmpty() || arg.length() > 600) { out.putString("error", "refused"); return out; }
        String key = Store.geminiKey(getContext());
        String voice = extras == null ? "" : extras.getString("voice", "");
        if (key.isEmpty()) { out.putString("error", "no key"); return out; }
        if (!GeminiVoice.known(voice)) { out.putString("error", "unknown voice"); return out; }
        try {
            out.putByteArray("pcm", GeminiVoice.speak(key, arg, voice, extras.getString("lang", "")));
            out.putInt("rate", GeminiVoice.RATE);
        } catch (Exception e) {
            out.putString("error", String.valueOf(e.getMessage()));
        }
        return out;
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}

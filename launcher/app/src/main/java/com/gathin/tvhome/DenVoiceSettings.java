package com.gathin.tvhome;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.media.AudioManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * The voice's choices for the phone (DenLooksProvider "voice"): read as (key, value) rows, saved from ContentValues.
 * person is one person's own choices as JSON {id, address, lang, simple, tiles}; lines are the Fan Hub's fresh lines.
 */
final class DenVoiceSettings {
    private DenVoiceSettings() {}

    static final List<String> ADDRESSES = List.of("", "sir", "ma'am", "name", "boss");
    static final List<String> LANGS = List.of("en-IN", "en-GB", "en-US", "hi-IN", "mr-IN", "ta-IN", "te-IN", "bn-IN", "gu-IN", "kn-IN", "ml-IN");

    static Cursor query(Context ctx) {
        SharedPreferences p = DenVoice.prefs(ctx);
        MatrixCursor c = new MatrixCursor(new String[]{"key", "value"});
        c.addRow(new Object[]{"on", p.getBoolean(DenVoice.ON, false) ? "1" : "0"});
        c.addRow(new Object[]{"name", p.getString(DenVoice.NAME, "")});
        c.addRow(new Object[]{"chat", DenVoice.chat(ctx)});
        c.addRow(new Object[]{"vol_day", String.valueOf(p.getInt(DenVoice.VOL_DAY, DenVoice.DEFAULT_DAY))});
        c.addRow(new Object[]{"vol_night", String.valueOf(p.getInt(DenVoice.VOL_NIGHT, DenVoice.DEFAULT_NIGHT))});
        c.addRow(new Object[]{"night_from", p.getString(DenVoice.NIGHT_FROM, "23:00")});
        c.addRow(new Object[]{"night_to", p.getString(DenVoice.NIGHT_TO, "07:00")});
        c.addRow(new Object[]{"night_mode", p.getString(DenVoice.NIGHT_MODE, "quiet")});
        c.addRow(new Object[]{"lang", p.getString(DenVoice.LANG, "en-IN")});
        c.addRow(new Object[]{"voice", p.getString(DenVoice.VOICE, "")});
        c.addRow(new Object[]{"brief", p.getString(DenVoice.BRIEF, "both")});
        c.addRow(new Object[]{"brief_hd", p.getBoolean(DenVoice.BRIEF_HD, false) ? "1" : "0"});
        c.addRow(new Object[]{"people", p.getString(DenVoice.PEOPLE, "{}")});
        try { c.addRow(new Object[]{"lines_at", String.valueOf(new JSONObject(p.getString(DenVoice.LINES, "{}")).optLong("at", 0))}); }
        catch (JSONException e) { c.addRow(new Object[]{"lines_at", "0"}); }
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        c.addRow(new Object[]{"max_volume", am == null ? "15" : String.valueOf(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))});
        c.addRow(new Object[]{"volume", am == null ? "-1" : String.valueOf(am.getStreamVolume(AudioManager.STREAM_MUSIC))});
        c.addRow(new Object[]{"fixed_volume", am != null && am.isVolumeFixed() ? "1" : "0"});
        c.addRow(new Object[]{"engine", DenVoice.engineOk() ? "1" : "0"});
        c.addRow(new Object[]{"night_now", DenVoice.nightNow(ctx) ? "1" : "0"});
        return c;
    }

    static int save(Context ctx, ContentValues v) {
        SharedPreferences.Editor e = DenVoice.prefs(ctx).edit();
        int n = 0;
        if (v.containsKey("on")) { e.putBoolean(DenVoice.ON, "1".equals(v.getAsString("on"))); n++; }
        if (v.containsKey("name")) { e.putString(DenVoice.NAME, clip(v.getAsString("name"), 20)); n++; }
        if (v.containsKey("chat") && DenVoice.CHATS.contains(v.getAsString("chat"))) { e.putString(DenVoice.CHAT, v.getAsString("chat")); n++; }
        for (String[] k : new String[][]{{"vol_day", DenVoice.VOL_DAY}, {"vol_night", DenVoice.VOL_NIGHT}}) {
            if (!v.containsKey(k[0])) continue;
            try { e.putInt(k[1], Math.max(1, Math.min(100, Integer.parseInt(v.getAsString(k[0]))))); n++; } catch (NumberFormatException ignored) { }
        }
        for (String[] k : new String[][]{{"night_from", DenVoice.NIGHT_FROM}, {"night_to", DenVoice.NIGHT_TO}}) {
            if (!v.containsKey(k[0]) || DenVoice.minutes(v.getAsString(k[0]), -1) < 0) continue;
            int m = DenVoice.minutes(v.getAsString(k[0]), 0);
            e.putString(k[1], String.format(java.util.Locale.ROOT, "%02d:%02d", m / 60, m % 60));
            n++;
        }
        if (v.containsKey("night_mode") && List.of("quiet", "silent").contains(v.getAsString("night_mode"))) { e.putString(DenVoice.NIGHT_MODE, v.getAsString("night_mode")); n++; }
        if (v.containsKey("lang") && LANGS.contains(v.getAsString("lang"))) { e.putString(DenVoice.LANG, v.getAsString("lang")); n++; }
        if (v.containsKey("voice")) { e.putString(DenVoice.VOICE, clip(v.getAsString("voice"), 80)); n++; }
        if (v.containsKey("brief") && List.of("both", "morning", "evening", "off").contains(v.getAsString("brief"))) { e.putString(DenVoice.BRIEF, v.getAsString("brief")); n++; }
        if (v.containsKey("brief_hd")) { e.putBoolean(DenVoice.BRIEF_HD, "1".equals(v.getAsString("brief_hd")) || "true".equals(v.getAsString("brief_hd"))); n++; }
        if (v.containsKey("lines")) {
            try { e.putString(DenVoice.LINES, new JSONObject(v.getAsString("lines")).put("at", System.currentTimeMillis()).toString()); n++; }
            catch (JSONException | NullPointerException ignored) { }
        }
        e.apply();
        if (v.containsKey("person")) n += person(ctx, v.getAsString("person")) ? 1 : 0;
        return n;
    }

    /** One person's own choices: address (sir, ma'am, name, boss or none), lang, simple (Big & simple Home) and tiles. */
    static boolean person(Context ctx, String json) {
        try {
            JSONObject in = new JSONObject(json);
            String id = in.optString("id", "");
            if (!id.isEmpty() && DenPeople.byId(ctx, id) == null) return false;
            JSONObject all = new JSONObject(DenVoice.prefs(ctx).getString(DenVoice.PEOPLE, "{}"));
            JSONObject me = all.optJSONObject(id) == null ? new JSONObject() : all.getJSONObject(id);
            if (in.has("address") && ADDRESSES.contains(in.optString("address"))) me.put("address", in.optString("address"));
            if (in.has("lang") && (in.optString("lang").isEmpty() || LANGS.contains(in.optString("lang")))) me.put("lang", in.optString("lang"));
            boolean wasSimple = me.optBoolean("simple", false);
            if (in.has("simple")) me.put("simple", in.optBoolean("simple"));
            if (in.has("tiles")) me.put("tiles", DenSimple.cleanTiles(in.optJSONArray("tiles")));
            all.put(id, me);
            DenVoice.prefs(ctx).edit().putString(DenVoice.PEOPLE, all.toString()).apply();
            if (wasSimple != me.optBoolean("simple", false) || in.has("tiles")) {
                SharedPreferences choices = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
                choices.edit().putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
            }
            return true;
        } catch (JSONException | NullPointerException e) {
            return false;
        }
    }

    private static String clip(String s, int max) {
        String t = s == null ? "" : s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}

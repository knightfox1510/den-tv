package tv.den.fanhub;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The people on this TV, as Home keeps them (who's watching, from the launcher), for Jarvis: whose habits, list and
 * name to use. A phone can belong to someone (phone: TV → Paired phones), so a command from that phone is theirs.
 */
final class People {
    static final Uri URI = Uri.parse("content://tv.den.launcher.looks/people");

    static final class P {
        final String id, name;
        final boolean guest, priv, on;

        P(String id, String name, boolean guest, boolean priv, boolean on) {
            this.id = id; this.name = name; this.guest = guest; this.priv = priv; this.on = on;
        }
    }

    private People() {}

    private static volatile List<P> cache;
    private static volatile long cacheAt;

    /** Everyone, asked of Home at most every 30 seconds; empty without the launcher. */
    static List<P> all(Context ctx) {
        long now = System.currentTimeMillis();
        List<P> c = cache;
        if (c != null && now - cacheAt < 30_000L) return c;
        List<P> out = new ArrayList<>();
        try (Cursor cur = ctx.getContentResolver().query(URI, null, null, null, null)) {
            while (cur != null && cur.moveToNext()) {
                out.add(new P(cur.getString(0), cur.getString(1), "1".equals(cur.getString(4)), cur.getColumnCount() > 6 && "1".equals(cur.getString(6)),
                        "1".equals(cur.getString(5))));
            }
        } catch (RuntimeException ignored) { }
        cache = out;
        cacheAt = now;
        return out;
    }

    static void forget() { cache = null; }

    /** Whoever is watching (Home's choice), or null. */
    static P current(Context ctx) {
        List<P> all = all(ctx);
        for (P p : all) if (p.on) return p;
        return all.isEmpty() ? null : all.get(0);
    }

    static P byId(Context ctx, String id) {
        if (id == null || id.isEmpty()) return null;
        for (P p : all(ctx)) if (p.id.equals(id)) return p;
        return null;
    }

    /** By name as said: exactly, then the start of a name ("Ri" is Riya); null when no one or more than one fits. */
    static P byName(List<P> all, String said) {
        String s = said == null ? "" : said.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return null;
        for (P p : all) if (p.name.toLowerCase(Locale.ROOT).equals(s)) return p;
        P found = null;
        for (P p : all) {
            String n = p.name.toLowerCase(Locale.ROOT);
            if (n.startsWith(s) || n.split(" ")[0].equals(s)) { if (found != null) return null; found = p; }
        }
        return found;
    }

    /** Switches Home to someone (not the private person: that takes their PIN, from the phone). */
    static boolean use(Context ctx, String id) {
        P p = byId(ctx, id);
        if (p == null || p.priv) return false;
        if (p.on) return true;
        ContentValues v = new ContentValues();
        v.put("use", id);
        try { return ctx.getContentResolver().update(URI, v, null, null) > 0; }
        catch (RuntimeException e) { return false; }
        finally { forget(); }
    }

    // ---- who is asking ----------------------------------------------------------------------------------------------

    private static final ThreadLocal<String> ASKER = new ThreadLocal<>();

    /** The person the phone asking belongs to, for this request ("" for nobody in particular). */
    static void asking(String id) { if (id == null || id.isEmpty()) ASKER.remove(); else ASKER.set(id); }

    /** The person this is for: the phone's owner while one asks, else whoever is watching. Null without the launcher. */
    static P who(Context ctx) {
        P p = byId(ctx, ASKER.get());
        return p != null ? p : current(ctx);
    }

    /** The id to keep things under: "" for a guest or nobody (a guest's watching isn't anyone's habit). */
    static String key(P p) { return p == null || p.guest ? "" : p.id; }
}

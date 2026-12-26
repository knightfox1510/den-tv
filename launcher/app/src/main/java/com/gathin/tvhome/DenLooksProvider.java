package com.gathin.tvhome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import java.util.List;

/**
 * den-tv: the looks for the phone settings page, which the Fan Hub add-on serves. Only apps signed with den-tv's
 * own key may use it (the tv.den.permission.LOOKS signature permission in the manifest). query looks: every look,
 * the one on Home marked; update current with look = an id or "rotate": puts it on, as the Looks screen does.
 */
public final class DenLooksProvider extends ContentProvider {
    static final String[] COLUMNS = {"id", "name", "category", "on", "changed", "fav", "words", "accent"};

    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        String path = uri.getPathSegments().isEmpty() ? "" : uri.getPathSegments().get(0);
        if ("settings".equals(uri.getLastPathSegment())) return settings();
        if ("apps".equals(path)) return apps();
        if ("override".equals(path)) return override();
        if ("photos".equals(path)) return photos();
        if ("people".equals(path)) return people();
        if ("characters".equals(path)) return characters();
        if ("mine".equals(path)) return mine();
        if ("current".equals(path)) return current();
        if ("voice".equals(path)) return DenVoiceSettings.query(getContext());
        if (!"looks".equals(uri.getLastPathSegment())) return null;
        DenTheme.ensure(getContext());
        List<DenLooks.Look> looks = DenLooks.load(getContext());
        DenLooks.Look on = DenLooks.current(getContext(), looks);
        MatrixCursor c = new MatrixCursor(COLUMNS);
        java.util.Set<String> favs = DenApps.favourites(getContext());
        c.addRow(new Object[]{DenLooks.ROTATE, "Rotate every look", "", on == null ? 1 : 0, 0, 0, "", ""});
        for (DenLooks.Look l : looks) c.addRow(new Object[]{l.id, l.name, l.category, l == on ? 1 : 0, DenLooks.changed(getContext(), l.id) ? 1 : 0, favs.contains(l.id) ? 1 : 0, l.words, l.accent == null ? "" : l.accent});
        return c;
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        if ("settings".equals(uri.getLastPathSegment()) && values != null) return saveSettings(values);
        String path = uri.getPathSegments().isEmpty() ? "" : uri.getPathSegments().get(0);
        if ("apps".equals(path) && values != null) return saveApp(values);
        if ("fav".equals(path) && values != null) { int n = DenApps.favourite(getContext(), values.getAsString("id"), "1".equals(values.getAsString("on"))) ? 1 : 0; bump(); return n; }
        if ("order".equals(path) && values != null) { int n = smartOrder(values.getAsString("order")); bump(); return n; }
        if ("override".equals(path) && values != null) return saveOverride(values);
        if ("photos".equals(path) && values != null) return photo(values);
        if ("people".equals(path) && values != null) return person(values);
        if ("voice".equals(path) && values != null) return DenVoiceSettings.save(getContext(), values);
        if ("characters".equals(path) && values != null) return character(values);
        if ("mine".equals(path) && values != null) {
            int n = 0;
            if (values.containsKey("delete")) n = DenLooks.deleteMine(getContext(), values.getAsString("delete")) ? 1 : 0;
            else try {
                String id = DenLooks.saveMine(getContext(), new org.json.JSONObject(values.getAsString("json")));
                if (id != null) {
                    n = 1;
                    DenLooks.Look l = DenLooks.byId(DenLooks.load(getContext()), id);
                    if (l != null) DenLooks.apply(getContext(), l);
                }
            } catch (org.json.JSONException | NullPointerException ignored) { }
            bump();
            return n;
        }
        if ("moment".equals(path) && values != null) {
            Integer colour = values.getAsInteger("colour");
            DenMoments.post(values.getAsString("type"), values.getAsString("title"), values.getAsString("line"), colour == null ? 0 : colour);
            return 1;
        }
        if (!"current".equals(uri.getLastPathSegment()) || values == null) return 0;
        String id = values.getAsString("look");
        if (id == null) return 0;
        if (DenLooks.ROTATE.equals(id)) { DenLooks.apply(getContext(), null); return 1; }
        DenLooks.Look look = DenLooks.byId(DenLooks.load(getContext()), id);
        if (look == null) return 0;
        DenLooks.apply(getContext(), look);
        return 1;
    }

    /** settings: one row per choice (key, value), the values as text; booleans are "1" or "0". */
    private Cursor settings() {
        android.content.SharedPreferences p = DenSettings.prefs(getContext());
        MatrixCursor c = new MatrixCursor(new String[]{"key", "value"});
        c.addRow(new Object[]{DenSettings.NAME, p.getString(DenSettings.NAME, "")});
        c.addRow(new Object[]{DenSettings.GREETING, p.getBoolean(DenSettings.GREETING, true) ? "1" : "0"});
        c.addRow(new Object[]{DenSettings.PANEL, p.getBoolean(DenSettings.PANEL, true) ? "1" : "0"});
        c.addRow(new Object[]{DenSettings.WATCHER, p.getBoolean(DenSettings.WATCHER, true) ? "1" : "0"});
        c.addRow(new Object[]{DenSettings.SETUP_DONE, p.getBoolean(DenSettings.SETUP_DONE, false) ? "1" : "0"});
        c.addRow(new Object[]{DenSettings.WAKE, p.getBoolean(DenSettings.WAKE, true) ? "1" : "0"});
        c.addRow(new Object[]{DenSettings.REDUCED_MOTION, p.getBoolean(DenSettings.REDUCED_MOTION, false) ? "1" : "0"});
        c.addRow(new Object[]{DenSettings.IDLE_CLOCK, String.valueOf(p.getInt(DenSettings.IDLE_CLOCK, -1))});
        android.content.SharedPreferences choices = getContext().getSharedPreferences(Config.SETTINGS_NAME, android.content.Context.MODE_PRIVATE);
        c.addRow(new Object[]{"animations", choices.getBoolean("animations", true) ? "1" : "0"});
        c.addRow(new Object[]{"facts", p.getBoolean("facts", false) ? "1" : "0"});
        c.addRow(new Object[]{"stats", p.getBoolean("stats", false) ? "1" : "0"});
        c.addRow(new Object[]{"hud", p.getBoolean("hud", false) ? "1" : "0"});
        c.addRow(new Object[]{DenSettings.MOTION, p.getString(DenSettings.MOTION, "")});
        c.addRow(new Object[]{DenContrast.KEY, p.getString(DenContrast.KEY, "")});
        c.addRow(new Object[]{DenSettings.ROW_POS, p.getString(DenSettings.ROW_POS, "")});
        int cols = getContext().getSharedPreferences(Config.SETTINGS_NAME, android.content.Context.MODE_PRIVATE).getInt("columns", 0);
        c.addRow(new Object[]{"app_size", cols == 5 ? "large" : cols == 4 ? "larger" : ""});
        c.addRow(new Object[]{DenLaunch.OPEN_KEY, p.getString(DenLaunch.OPEN_KEY, "look")});
        c.addRow(new Object[]{DenLaunch.BACK_KEY, p.getString(DenLaunch.BACK_KEY, "look")});
        c.addRow(new Object[]{"screen_care", p.getBoolean("screen_care", false) ? "1" : "0"});
        c.addRow(new Object[]{DenHoloView.CALM, p.getBoolean(DenHoloView.CALM, false) ? "1" : "0"});
        c.addRow(new Object[]{DenQuiet.KEY, p.getBoolean(DenQuiet.KEY, true) ? "1" : "0"});
        c.addRow(new Object[]{DenScenes.SCENE, DenScenes.chosen(getContext())});
        c.addRow(new Object[]{DenScenes.ROTATE, p.getBoolean(DenScenes.ROTATE, false) ? "1" : "0"});
        c.addRow(new Object[]{DenSettings.TILE_CONTINUE, p.getBoolean(DenSettings.TILE_CONTINUE, true) ? "1" : "0"});
        c.addRow(new Object[]{DenSettings.TILE_TIME, p.getBoolean(DenSettings.TILE_TIME, false) ? "1" : "0"});
        return c;
    }

    /** Saves the choices it knows and asks Home to rebuild (Home picks the change up when it is back in front). */
    private int saveSettings(ContentValues v) {
        android.content.SharedPreferences.Editor e = DenSettings.prefs(getContext()).edit();
        int n = 0;
        if (v.containsKey(DenSettings.NAME)) {
            String name = v.getAsString(DenSettings.NAME);
            name = name == null ? "" : name.trim();
            e.putString(DenSettings.NAME, name.length() > 24 ? name.substring(0, 24) : name);
            n++;
        }
        if (v.containsKey(DenSettings.IDLE_CLOCK)) {
            try {
                int m = Integer.parseInt(v.getAsString(DenSettings.IDLE_CLOCK));
                if (m < 0) e.remove(DenSettings.IDLE_CLOCK); else e.putInt(DenSettings.IDLE_CLOCK, Math.min(240, m));
                n++;
            } catch (NumberFormatException ignored) { }
        }
        if (v.containsKey("app_size")) {   // bigger tiles: fewer of them across the screen (the launcher's own columns choice)
            String size = v.getAsString("app_size");
            android.content.SharedPreferences.Editor ce = getContext().getSharedPreferences(Config.SETTINGS_NAME, android.content.Context.MODE_PRIVATE).edit();
            if ("large".equals(size)) ce.putInt("columns", 5); else if ("larger".equals(size)) ce.putInt("columns", 4); else ce.remove("columns");
            ce.apply();
            n++;
        }
        if (v.containsKey("animations")) {
            getContext().getSharedPreferences(Config.SETTINGS_NAME, android.content.Context.MODE_PRIVATE).edit()
                    .putBoolean("animations", "1".equals(v.getAsString("animations"))).apply();
            n++;
        }
        for (String k : new String[]{DenSettings.GREETING, DenSettings.PANEL, DenSettings.WATCHER, DenSettings.SETUP_DONE,
                DenSettings.WAKE, DenSettings.REDUCED_MOTION, "facts", "stats", "hud", "screen_care", DenHoloView.CALM, DenQuiet.KEY, DenScenes.ROTATE, DenSettings.TILE_CONTINUE, DenSettings.TILE_TIME}) {
            if (!v.containsKey(k)) continue;
            e.putBoolean(k, "1".equals(v.getAsString(k)) || Boolean.TRUE.equals(v.getAsBoolean(k)));
            n++;
        }
        // Choices by name: motion (full, calm or "" for the TV's default), the opening and back animations.
        String[][] named = {{DenSettings.MOTION, "|full|calm"}, {DenContrast.KEY, "|strong|off"}, {DenSettings.ROW_POS, "|middle|high"}, {DenLaunch.OPEN_KEY, "look|random|off|" + String.join("|", DenLaunch.OPEN)},
                {DenLaunch.BACK_KEY, "look|random|off|" + String.join("|", DenLaunch.BACK)}, {DenScenes.SCENE, String.join("|", DenScenes.SCENES)}};
        for (String[] k : named) {
            if (!v.containsKey(k[0])) continue;
            String val = v.getAsString(k[0]);
            if (val != null && java.util.Arrays.asList(k[1].split("\\|", -1)).contains(val)) { e.putString(k[0], val); n++; }
        }
        e.apply();
        android.content.SharedPreferences choices = getContext().getSharedPreferences(Config.SETTINGS_NAME, android.content.Context.MODE_PRIVATE);
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
        return n;
    }

    private void bump() {
        android.content.SharedPreferences choices = getContext().getSharedPreferences(Config.SETTINGS_NAME, android.content.Context.MODE_PRIVATE);
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    // ---- apps: hide, show and rename ------------------------------------------------------------------------------

    /** Every TV app (package, its name on Home, hidden "1"/"0", the phone's own name for it or ""). */
    private Cursor apps() {
        android.content.pm.PackageManager pm = getContext().getPackageManager();
        java.util.Set<String> removed = LibraryApps.loadRemoved(getContext());
        org.json.JSONObject names = labelsJson();
        MatrixCursor c = new MatrixCursor(new String[]{"package", "label", "hidden", "renamed", "folder", "picture", "hidden_me"});
        java.util.Set<String> mine = DenApps.hiddenNow(getContext());
        java.util.List<String> folder = DenFolderActivity.members(getContext());
        java.util.Set<String> seen = new java.util.HashSet<>();
        android.content.Intent tv = new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(tv, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (!seen.add(pkg) || pkg.equals(getContext().getPackageName())) continue;
            String renamed = names.optString(pkg, "");
            c.addRow(new Object[]{pkg, renamed.isEmpty() ? String.valueOf(ri.loadLabel(pm)) : renamed, removed.contains(pkg) && !folder.contains(pkg) ? "1" : "0",
                    renamed, folder.contains(pkg) ? "1" : "0", DenApps.hasPicture(getContext(), pkg) ? "1" : "0", mine.contains(pkg) ? "1" : "0"});
        }
        return c;
    }

    private org.json.JSONObject labelsJson() {
        try { return new org.json.JSONObject(DenSettings.prefs(getContext()).getString(DenSettings.LABELS, "{}")); }
        catch (org.json.JSONException e) { return new org.json.JSONObject(); }
    }

    /** package plus hidden "1"/"0" and/or label (empty puts the app's own name back). */
    private int saveApp(ContentValues v) {
        String pkg = v.getAsString("package");
        if (pkg == null || !pkg.matches("[A-Za-z0-9_.]{1,200}")) return 0;
        int n = 0;
        if (v.containsKey("hidden") && LibraryApps.save(getContext(), pkg, !"1".equals(v.getAsString("hidden")))) n++;
        if (v.containsKey("folder")) { DenFolderActivity.set(getContext(), pkg, "1".equals(v.getAsString("folder"))); n++; }
        if (v.containsKey("hide_me") && DenApps.hideForNow(getContext(), pkg, "1".equals(v.getAsString("hide_me")))) n++;
        if (v.containsKey("picture")) {
            // "0" takes your picture off (the app's own banner comes back); "1" says a new one was just written.
            java.io.File f = DenApps.pictureFile(getContext(), pkg);
            if ("0".equals(v.getAsString("picture")) && f != null) //noinspection ResultOfMethodCallIgnored
                f.delete();
            n++;
        }
        if (v.containsKey("label")) {
            org.json.JSONObject names = labelsJson();
            String label = v.getAsString("label");
            label = label == null ? "" : label.trim();
            try {
                if (label.isEmpty()) names.remove(pkg); else names.put(pkg, label.length() > 30 ? label.substring(0, 30) : label);
            } catch (org.json.JSONException ignored) { }
            DenSettings.prefs(getContext()).edit().putString(DenSettings.LABELS, names.toString()).apply();
            n++;
        }
        bump();
        return n;
    }

    /**
     * Smart order: the apps you watch most first (the Fan Hub counts it), saved as the launcher's own tile order
     * (Order), as if you had moved them; apps not in the list keep their place after them.
     */
    private int smartOrder(String packages) {
        if (packages == null) return 0;
        android.content.pm.PackageManager pm = getContext().getPackageManager();
        java.util.List<String> keys = new java.util.ArrayList<>();
        for (String pkg : packages.split(",")) {
            android.content.Intent i = pm.getLeanbackLaunchIntentForPackage(pkg.trim());
            if (i == null || i.getComponent() == null) continue;
            String key = i.getComponent().flattenToShortString();
            if (!keys.contains(key)) keys.add(key);
        }
        Order old = Order.load(Order.file(getContext()));
        if (old != null) for (String k : old.keys) if (!keys.contains(k)) keys.add(k);
        java.util.List<String> dock = Config.load(getContext()).dockApps;
        return Order.save(Order.file(getContext()), new Order(Order.dockKey(dock), keys)) ? 1 : 0;
    }

    // ---- the current look's watcher, clock, icons and colour -----------------------------------------------------

    /**
     * One row per part: part, the look's own value, the phone's change ("" for none), and the choices. The look is
     * the one on Home; none while looks rotate or a photo is on.
     */
    private Cursor override() {
        MatrixCursor c = new MatrixCursor(new String[]{"part", "look", "value", "choices", "look_id", "look_name"});
        java.util.List<DenLooks.Look> looks = DenLooks.load(getContext());
        DenLooks.Look look = DenLooks.current(getContext(), looks);
        if (look == null) return c;
        org.json.JSONObject o = overrideJson(look.id);
        java.util.List<String> watchers = new java.util.ArrayList<>(DenLooks.EYES);
        watchers.addAll(DenWatcherView.KINDS);
            watchers.addAll(DenBallWatcher.KINDS);
            watchers.addAll(DenWizardWatcher.KINDS);
        watchers.add(0, "none");
        c.addRow(new Object[]{"watcher", look.watcher, o.optString("watcher"), String.join(",", watchers), look.id, look.name});
        c.addRow(new Object[]{"clock", look.clock, o.optString("clock"), String.join(",", DenClockView.STYLES), look.id, look.name});
        java.util.List<String> icons = new java.util.ArrayList<>(DenIcons.STYLES);
        icons.add(0, "tiles");
        c.addRow(new Object[]{"icons", look.icons, o.optString("icons"), String.join(",", icons), look.id, look.name});
        c.addRow(new Object[]{"accent", look.accent, o.optString("accent"), "", look.id, look.name});
        c.addRow(new Object[]{"layout", look.iconLayout, o.optString("layout"), String.join(",", DenLayouts.LAYOUTS), look.id, look.name});
        c.addRow(new Object[]{"wake", look.wake, o.optString("wake"), String.join(",", DenWake.STYLES), look.id, look.name});
        c.addRow(new Object[]{"extras", look.extras, o.optString("extras"), String.join(",", DenExtras.KINDS), look.id, look.name});
        c.addRow(new Object[]{"focus", look.focus, o.optString("focus"), String.join(",", DenFocusFx.KINDS), look.id, look.name});
        return c;
    }

    private org.json.JSONObject overrideJson(String id) {
        try { return new org.json.JSONObject(DenSettings.prefs(getContext()).getString(DenLooks.OVERRIDE + id, "{}")); }
        catch (org.json.JSONException e) { return new org.json.JSONObject(); }
    }

    /** part and value for the look on Home ("" puts the look's own back); reset=1 drops all of its changes. */
    private int saveOverride(ContentValues v) {
        // Restore to default look: any look by its id (the phone's Looks list), or the one on Home.
        String resetId = v.getAsString("id");
        if ("1".equals(v.getAsString("reset")) && resetId != null && resetId.matches("[a-z0-9-]{1,40}")) {
            DenSettings.prefs(getContext()).edit().remove(DenLooks.OVERRIDE + resetId).apply();
            bump();
            return 1;
        }
        DenLooks.Look look = DenLooks.current(getContext(), DenLooks.load(getContext()));
        if (look == null) return 0;
        String key = DenLooks.OVERRIDE + look.id;
        if ("1".equals(v.getAsString("reset"))) {
            DenSettings.prefs(getContext()).edit().remove(key).apply();
            bump();
            return 1;
        }
        String part = v.getAsString("part"), value = v.getAsString("value");
        if (part == null || !part.matches("watcher|clock|icons|accent|layout|wake|extras|focus")) return 0;
        value = value == null ? "" : value.trim();
        if (part.equals("accent") && !value.isEmpty() && !value.matches("#[0-9a-fA-F]{6}")) return 0;
        if (!part.equals("accent") && !value.matches("[a-z0-9]{0,20}")) return 0;
        org.json.JSONObject o = overrideJson(look.id);
        try { if (value.isEmpty()) o.remove(part); else o.put(part, value); } catch (org.json.JSONException ignored) { }
        DenSettings.prefs(getContext()).edit().putString(key, o.toString()).apply();
        bump();
        return 1;
    }

    // ---- photos --------------------------------------------------------------------------------------------------

    private Cursor photos() {
        MatrixCursor c = new MatrixCursor(new String[]{"name", "on"});
        String on = DenSettings.prefs(getContext()).getString("photo_name", "");
        for (java.io.File f : DenPhotos.list(getContext())) c.addRow(new Object[]{f.getName(), f.getName().equals(on) ? 1 : 0});
        return c;
    }

    /** use=name puts a photo on Home; delete=name removes it. */
    private int photo(ContentValues v) {
        try {
            if (v.containsKey("use")) return DenPhotos.use(getContext(), v.getAsString("use")) ? 1 : 0;
            if (v.containsKey("delete")) { boolean ok = DenPhotos.delete(getContext(), v.getAsString("delete")); bump(); return ok ? 1 : 0; }
        } catch (java.io.IOException e) {
            return 0;
        }
        return 0;
    }

    /** photos/new opens a fresh photo file to write (the Fan Hub saves a resized JPEG); photos/NAME reads one. */
    @Override public android.os.ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        java.util.List<String> seg = uri.getPathSegments();
        if (seg.size() == 2 && "characters".equals(seg.get(0))) return characterFile(seg.get(1), mode);
        if (seg.size() == 2 && "icons".equals(seg.get(0)) && mode.startsWith("w")) {
            // Your picture for an app's tile, written by the Fan Hub from the phone; update apps picture=1 then shows it.
            java.io.File f = DenApps.pictureFile(getContext(), seg.get(1));
            if (f == null || (!f.getParentFile().isDirectory() && !f.getParentFile().mkdirs())) throw new java.io.FileNotFoundException(uri.toString());
            return android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_WRITE_ONLY
                    | android.os.ParcelFileDescriptor.MODE_CREATE | android.os.ParcelFileDescriptor.MODE_TRUNCATE);
        }
        if (seg.size() == 2 && "wallpaper".equals(seg.get(0)) && "r".equals(mode)) {   // a look's own wallpaper, for the phone's previews
            java.io.File f = wallpaper(DenLooks.byId(DenLooks.load(getContext()), seg.get(1)));
            if (f == null) throw new java.io.FileNotFoundException("no wallpaper");
            return android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
        }
        if (seg.size() == 1 && "wallpaper".equals(seg.get(0)) && "r".equals(mode)) {
            java.io.File f = wallpaper();
            if (f == null) throw new java.io.FileNotFoundException("no look on");
            return android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
        }
        if (seg.size() != 2 || !"photos".equals(seg.get(0))) throw new java.io.FileNotFoundException(uri.toString());
        try {
            if ("new".equals(seg.get(1)) && mode.startsWith("w")) {
                java.io.File f = DenPhotos.create(getContext());
                return android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_WRITE_ONLY
                        | android.os.ParcelFileDescriptor.MODE_CREATE | android.os.ParcelFileDescriptor.MODE_TRUNCATE);
            }
            String name = seg.get(1);
            java.io.File d = DenPhotos.dir(getContext());
            if (d != null && name.matches(DenPhotos.NAME) && (!name.endsWith("-p.jpg") || DenPeople.privateNow(getContext())) && "r".equals(mode)) {
                return android.os.ParcelFileDescriptor.open(new java.io.File(d, name), android.os.ParcelFileDescriptor.MODE_READ_ONLY);
            }
        } catch (java.io.IOException e) {
            throw new java.io.FileNotFoundException(e.getMessage());
        }
        throw new java.io.FileNotFoundException(uri.toString());
    }

    // ---- the look on Home, for the Fan Hub's own screen ---------------------------------------------------------

    /** One row: the look on Home (empty while looks rotate), its name, accent and category. */
    private Cursor current() {
        DenTheme.ensure(getContext());
        DenLooks.Look on = DenLooks.current(getContext(), DenLooks.load(getContext()));
        MatrixCursor c = new MatrixCursor(new String[]{"id", "name", "accent", "category"});
        c.addRow(on == null ? new Object[]{"", "Rotate every look", "#ff4d6d", ""} : new Object[]{on.id, on.name, on.accent, on.category});
        return c;
    }

    /** The look's wallpaper file (never a photo of yours), or null while looks rotate. */
    private java.io.File wallpaper() { return wallpaper(DenLooks.current(getContext(), DenLooks.load(getContext()))); }

    private java.io.File wallpaper(DenLooks.Look on) {
        java.io.File dir = getContext().getExternalFilesDir(null);
        if (on == null || dir == null || on.wallpaper == null || on.wallpaper.isEmpty()) return null;
        java.io.File f = new java.io.File(new java.io.File(dir, "wallpapers"), on.wallpaper);
        return f.isFile() ? f : null;
    }

    // ---- your own looks ------------------------------------------------------------------------------------------

    /** One row per own look (id, its recipe as JSON), then a "parts" row with every part's choices. */
    private Cursor mine() {
        MatrixCursor c = new MatrixCursor(new String[]{"id", "json"});
        try {
            org.json.JSONArray a = new org.json.JSONArray(DenSettings.prefs(getContext()).getString(DenLooks.MINE, "[]"));
            for (int i = 0; i < a.length(); i++) c.addRow(new Object[]{a.getJSONObject(i).optString("id"), a.getJSONObject(i).toString()});
            java.util.List<String> watchers = new java.util.ArrayList<>(DenLooks.EYES);
            watchers.addAll(DenWatcherView.KINDS);
            watchers.addAll(DenBallWatcher.KINDS);
            watchers.addAll(DenWizardWatcher.KINDS);
            watchers.add(0, "none");
            java.util.List<String> icons = new java.util.ArrayList<>(DenIcons.STYLES);
            icons.add(0, "tiles");
            org.json.JSONObject parts = new org.json.JSONObject()
                    .put("watcher", new org.json.JSONArray(watchers)).put("clock", new org.json.JSONArray(DenClockView.STYLES))
                    .put("icons", new org.json.JSONArray(icons)).put("icon_layout", new org.json.JSONArray(DenLayouts.LAYOUTS))
                    .put("focus", new org.json.JSONArray(DenFocusFx.KINDS)).put("wake", new org.json.JSONArray(DenWake.STYLES))
                    .put("extras", new org.json.JSONArray(DenExtras.KINDS));
            c.addRow(new Object[]{"parts", parts.toString()});
        } catch (org.json.JSONException ignored) { }
        return c;
    }

    // ---- people ----------------------------------------------------------------------------------------------------

    private Cursor people() {
        MatrixCursor c = new MatrixCursor(new String[]{"id", "name", "colour", "look", "guest", "on", "private"});
        DenPeople.Person cur = DenPeople.current(getContext());
        for (DenPeople.Person p : DenPeople.all(getContext())) {
            c.addRow(new Object[]{p.id, p.name, p.colour, p.look, p.guest ? "1" : "0", cur != null && cur.id.equals(p.id) ? "1" : "0", p.isPrivate() ? "1" : "0"});
        }
        return c;
    }

    /** use=id switches; id with name/colour/guest edits (a new id adds); remove=id removes. */
    private int person(ContentValues v) {
        if (v.containsKey("use")) return DenPeople.use(getContext(), v.getAsString("use"), v.getAsString("pin")) ? 1 : 0;
        if (v.containsKey("private")) return DenPeople.makePrivate(getContext(), v.getAsString("name"), v.getAsString("pin"), v.getAsString("old")) ? 1 : 0;
        if (v.containsKey("remove")) return DenPeople.edit(getContext(), v.getAsString("remove"), null, null, null, true) ? 1 : 0;
        String id = v.getAsString("id");
        Boolean guest = v.containsKey("guest") ? "1".equals(v.getAsString("guest")) : null;
        return DenPeople.edit(getContext(), id == null ? "" : id, v.getAsString("name"), v.getAsString("colour"), guest, false) ? 1 : 0;
    }

    // ---- characters ----------------------------------------------------------------------------------------------

    private Cursor characters() {
        MatrixCursor c = new MatrixCursor(new String[]{"id", "name", "closed", "on", "mode"});
        String on = DenCharacters.inUse(getContext()), mode = DenCharacters.mode(getContext());
        for (DenCharacters.Character ch : DenCharacters.all(getContext())) c.addRow(new Object[]{ch.id, ch.name, ch.closed ? "1" : "0", ch.id.equals(on) ? "1" : "0", mode});
        return c;
    }

    /** add=id with name (after its picture was written); use=id with mode figure/walker/off; delete=id. */
    private int character(ContentValues v) {
        int n = 0;
        if (v.containsKey("add")) n = DenCharacters.add(getContext(), v.getAsString("add"), v.getAsString("name") == null ? "My character" : v.getAsString("name")) ? 1 : 0;
        else if (v.containsKey("use")) { DenCharacters.use(getContext(), v.getAsString("use"), v.getAsString("mode")); n = 1; }
        else if (v.containsKey("delete")) n = DenCharacters.delete(getContext(), v.getAsString("delete")) ? 1 : 0;
        bump();
        return n;
    }

    /** characters/c123.png or c123-closed.png: written by the Fan Hub ("w"), read back for the phone ("r"). */
    private android.os.ParcelFileDescriptor characterFile(String name, String mode) throws java.io.FileNotFoundException {
        if (!name.matches("c\\d{1,16}(-closed)?\\.png")) throw new java.io.FileNotFoundException(name);
        java.io.File d = DenCharacters.dir(getContext());
        if (d == null || (!d.isDirectory() && !d.mkdirs())) throw new java.io.FileNotFoundException("storage not ready");
        java.io.File f = new java.io.File(d, name);
        if (mode.startsWith("w")) return android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_WRITE_ONLY
                | android.os.ParcelFileDescriptor.MODE_CREATE | android.os.ParcelFileDescriptor.MODE_TRUNCATE);
        return android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
    }

    /**
     * The voice: "say" (arg the text; extras lang and kind), "goodnight" (returns ms, about how long it speaks) and
     * "simple" (whether the person watching has Big & simple on). Callers hold tv.den.permission.LOOKS, as for the rest.
     */
    @Override public android.os.Bundle call(String method, String arg, android.os.Bundle extras) {
        android.os.Bundle out = new android.os.Bundle();
        // call() isn't covered by the provider's permission in the manifest, so it is checked here.
        if (getContext().checkCallingPermission("tv.den.permission.LOOKS") != android.content.pm.PackageManager.PERMISSION_GRANTED
                && android.os.Binder.getCallingUid() != android.os.Process.myUid()) return out;
        if ("say".equals(method)) {
            DenVoice.say(getContext(), arg, extras == null ? "" : extras.getString("lang", ""), extras == null ? "reply" : extras.getString("kind", "reply"),
                    extras == null ? null : extras.getString("voice", null));
            out.putBoolean("ok", true);
        } else if ("voices".equals(method)) {
            out.putString("json", DenVoice.voices(getContext(), arg));
        } else if ("heard".equals(method)) {
            DenVoice.heard(arg);   // the Holo Home's reactor lights up and its card shows what was heard
            out.putBoolean("ok", true);
        } else if ("brief_panels".equals(method)) {
            DenVoice.showBrief(arg == null ? "[]" : arg);
            out.putBoolean("ok", true);
        } else if ("welcome".equals(method)) {
            DenVoice.welcome();   // the Fan Hub is about to wake the TV for someone who just came home
            out.putBoolean("ok", true);
        } else if ("done".equals(method)) {
            DenVoice.done(arg);
            out.putBoolean("ok", true);
        } else if ("goodnight".equals(method)) {
            out.putLong("ms", DenVoice.goodnight(getContext()));
        }
        return out;
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
}

package tv.den.fanhub;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.List;
import java.util.Locale;

/** Which app on this TV shows a match or an episode: the same choice the phone's Watch now makes. */
final class Watch {
    private Watch() {}

    /** The app to open (its launch intent), or null when none of them is on the TV. sport: cricket, football or show. */
    static Intent appFor(Context ctx, String sport) {
        String[] want = "show".equals(sport) ? new String[]{"crunchyroll", "netflix", "prime video"}
                : "cricket".equals(sport) ? new String[]{"hotstar", "fancode", "jiocinema", "sonyliv", "willow"}
                : new String[]{"fancode", "jiocinema", "hotstar", "sonyliv"};
        PackageManager pm = ctx.getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0);
        for (String w : want) {
            for (ResolveInfo ri : apps) {
                String l = String.valueOf(ri.loadLabel(pm)).toLowerCase(Locale.ROOT).replace(" ", "");
                if (!l.contains(w.replace(" ", ""))) continue;
                Intent i = pm.getLeanbackLaunchIntentForPackage(ri.activityInfo.packageName);
                if (i == null) i = pm.getLaunchIntentForPackage(ri.activityInfo.packageName);
                if (i != null) return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
        }
        return null;
    }

    /** The sport of a followed source ("team:<id>" or "show:<name>"), from the Fan Hub's settings. */
    static String sportOf(Context ctx, String source) {
        if (source.startsWith("show:")) return "show";
        for (FanHub.Team t : Store.config(ctx).teams) if (source.equals("team:" + t.sportsdb)) return t.sport;
        return "football";
    }
}

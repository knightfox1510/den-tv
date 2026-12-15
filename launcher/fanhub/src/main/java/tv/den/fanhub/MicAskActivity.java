package tv.den.fanhub;

import android.Manifest;
import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * The TV's side of the mic test: asks once to allow the microphone, then says "Listening" for five seconds while
 * MicTest records (in front, where Android lets an app listen), plays it back and goes away.
 */
public final class MicAskActivity extends Activity {
    private TextView text;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        text = new TextView(this);
        text.setTextColor(Color.WHITE);
        text.setBackgroundColor(0xee030a10);
        text.setGravity(Gravity.CENTER);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        text.setText("Mic test");
        setContentView(text);
        if (MicTest.allowed(this)) listen();
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (MicTest.allowed(this)) listen();
        else {
            try { MicTest.done(MicTest.status(this).put("ok", false).put("error", "The microphone wasn't allowed on the TV.")); } catch (JSONException ignored) { }
            finish();
        }
    }

    private void listen() {
        text.setText("Listening for 5 seconds…\nSay \"Hello\" from where you sit.");
        new Thread(() -> {
            JSONObject r;
            try { r = MicTest.record(this); } catch (JSONException e) { r = new JSONObject(); }
            MicTest.done(r);
            String v = r.optString("verdict", r.optString("error", ""));
            runOnUiThread(() -> text.setText("Playing back what it heard…\n" + v));
            text.postDelayed(this::finish, 5500);
        }).start();
    }
}

package tv.den.fanhub;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The mic test (phone: Remote → Voice assistant → Mic test), for a USB microphone before hands-free listening:
 * which microphones the TV sees, then five seconds of sound with its level every tenth of a second, played back on
 * the TV so you hear what it heard. Nothing is kept or sent anywhere. The first time, the TV asks to allow the mic.
 */
final class MicTest {
    private static final int RATE = 16_000;
    private static volatile boolean busy;

    private MicTest() {}

    static boolean allowed(Context ctx) {
        return ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** The microphones the TV sees: built-in, USB, Bluetooth or a remote's. */
    static JSONObject status(Context ctx) throws JSONException {
        JSONArray mics = new JSONArray();
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        boolean usb = false;
        if (am != null) for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            String kind = kind(d.getType());
            if (kind.equals("usb")) usb = true;
            mics.put(new JSONObject().put("name", String.valueOf(d.getProductName())).put("kind", kind));
        }
        return new JSONObject().put("ok", true).put("allowed", allowed(ctx)).put("mics", mics).put("usb", usb);
    }

    static String kind(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_USB_DEVICE: case AudioDeviceInfo.TYPE_USB_HEADSET: case AudioDeviceInfo.TYPE_USB_ACCESSORY: return "usb";
            case AudioDeviceInfo.TYPE_BUILTIN_MIC: return "built-in";
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO: case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP: case 26 /* BLE headset */: return "bluetooth";
            case AudioDeviceInfo.TYPE_REMOTE_SUBMIX: return "remote";
            case AudioDeviceInfo.TYPE_TELEPHONY: return "telephony";
            default: return "other";
        }
    }

    private static volatile JSONObject result;
    private static volatile long startedAt;

    /**
     * From the phone: opens the TV's mic test screen (MicAskActivity), which asks for the mic the first time and
     * records in front, where Android lets an app listen. Waits for its result, up to 12 seconds.
     */
    static JSONObject run(Context ctx) throws JSONException {
        if (busy) return status(ctx).put("ok", false).put("error", "A test is already running.");
        result = null;
        startedAt = System.currentTimeMillis();
        Timers.open(ctx, new Intent(ctx, MicAskActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        for (int i = 0; i < 120 && result == null; i++) android.os.SystemClock.sleep(100);
        if (result != null) return result;
        if (!allowed(ctx)) return status(ctx).put("ok", false).put("error", "The TV is asking to allow the microphone: press OK on Allow, then test again.");
        return status(ctx).put("ok", false).put("error", "The test didn't finish. Is the Fan Hub allowed to open on the TV?");
    }

    static void done(JSONObject r) { result = r; }

    /** Records 5 seconds (preferring a USB mic), works out the levels and plays it back. Call off the main thread. */
    static JSONObject record(Context ctx) throws JSONException {
        if (busy) return status(ctx).put("ok", false).put("error", "A test is already running.");
        busy = true;
        AudioRecord rec = null;
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE));
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            String used = "";
            if (am != null) for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                if ("usb".equals(kind(d.getType()))) { rec.setPreferredDevice(d); used = String.valueOf(d.getProductName()); break; }
            }
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) return status(ctx).put("ok", false).put("error", "The TV couldn't open a microphone.");
            short[] all = new short[RATE * 5];
            rec.startRecording();
            int got = 0;
            while (got < all.length) {
                int n = rec.read(all, got, Math.min(1600, all.length - got));
                if (n <= 0) break;
                got += n;
            }
            rec.stop();
            JSONArray levels = new JSONArray();
            int peak = 0;
            for (int i = 0; i + 1600 <= got; i += 1600) {
                double sum = 0;
                for (int j = i; j < i + 1600; j++) { sum += (double) all[j] * all[j]; peak = Math.max(peak, Math.abs(all[j])); }
                levels.put(level(sum / 1600));
            }
            playBack(all, got);
            return status(ctx).put("levels", levels).put("peak", Math.round(peak / 327.68)).put("verdict", verdict(peak))
                    .put("used", used.isEmpty() ? "the TV's default microphone" : used);
        } catch (RuntimeException e) {
            return status(ctx).put("ok", false).put("error", "The microphone test failed: " + e.getMessage());
        } finally {
            if (rec != null) rec.release();
            busy = false;
        }
    }

    /** 0-100 from a tenth of a second's mean square (16-bit samples), scaled so speech sits in the middle. */
    static long level(double meanSquare) { return Math.round(Math.min(100, Math.sqrt(meanSquare) / 32768 * 400)); }

    static String verdict(int peak) {
        return peak < 300 ? "Silence: it heard nothing. Is the mic plugged in and its own mute off?"
                : peak < 3000 ? "Faint: it heard you, but quietly. Move the mic closer to where you sit."
                : "Good: it heard you clearly.";
    }

    private static void playBack(short[] pcm, int n) {
        try {
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(n * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
            t.write(pcm, 0, n);
            t.setNotificationMarkerPosition(Math.max(1, n - 1));
            t.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
                @Override public void onMarkerReached(AudioTrack track) { track.release(); }
                @Override public void onPeriodicNotification(AudioTrack track) { }
            });
            t.play();
        } catch (RuntimeException ignored) { }
    }
}

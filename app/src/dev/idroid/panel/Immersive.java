// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/**
 * The system bars (the status bar at the top, the navigation bar at the bottom) stay out
 * of the way of the iOS screen. The app hides them itself, but Android brings them back
 * when a finger comes in from the top or from the bottom: that gesture belongs to the
 * system, and an app cannot keep it away on its own.
 *
 * Only a privileged app can. The setting policy_control tells the system that this
 * app's windows are immersive, and then the bars do not come back at all. Writing it
 * takes WRITE_SECURE_SETTINGS, which root has and which Shizuku has as well (it runs as
 * the shell user). The command is the same for both, so it is given to the user to run
 * when there is no root.
 *
 * Another way in is the system's own: holding both volume keys at once enters and leaves
 * the immersive mode. The system reads that before the app sees the keys, so the app
 * only keeps them away from iOS while both are held (see MainActivity).
 */
final class Immersive {
    private static final String TAG = "iDroid";
    private static final String PREFS = "panel";
    private static final String KEY = "immersive";

    private Immersive() {}

    /** Whether this device has root: su answers. */
    static boolean hasRoot() {
        try {
            Process p = new ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start();
            String out = read(p);
            if (!p.waitFor(8, TimeUnit.SECONDS)) {
                p.destroy();
                return false;
            }
            return out.contains("uid=0");
        } catch (Exception e) {
            Log.i(TAG, "no root here: " + e);
            return false;
        }
    }

    /**
     * The command that sets it, for Shizuku or ADB: both run as the shell user, which
     * may write this setting. The confirmation of the immersive mode (the toast that
     * says how to leave it) goes with it.
     */
    static String command(Context c, boolean on) {
        String policy = on ? "immersive.full=" + c.getPackageName() : "null";
        if (!on) return "settings put global policy_control " + policy;
        return "settings put secure immersive_mode_confirmations confirmed; "
                + "settings put global policy_control " + policy;
    }

    /** Sets it with root. False when there is no root, or the setting did not take. */
    static boolean applyWithRoot(Context c, boolean on) {
        try {
            Process p = new ProcessBuilder("su", "-c", command(c, on)).redirectErrorStream(true).start();
            String out = read(p);
            if (!p.waitFor(15, TimeUnit.SECONDS)) {
                p.destroy();
                return false;
            }
            if (p.exitValue() != 0) {
                Log.w(TAG, "root said: " + out);
                return false;
            }
            set(c, on);
            // What the system says now: the setting is written, but a phone whose
            // System UI does not read it will not keep the bars away whatever we
            // write, so what it says afterwards is worth having in the log.
            Log.i(TAG, "the immersive mode is " + (on ? "on" : "off") + ", the system says: " + policy(c));
            return true;
        } catch (Exception e) {
            Log.w(TAG, "root says no: " + e);
            return false;
        }
    }

    /** What the system's own policy says, in full: it is what says whether it took. */
    static String policy(Context c) {
        try {
            String v = Settings.Global.getString(c.getContentResolver(), "policy_control");
            return v == null ? "(none)" : v;
        } catch (RuntimeException e) {
            return "(cannot read it: " + e + ")";
        }
    }

    /** Whether the bars are kept away from this app now. */
    static boolean isOn(Context c) {
        try {
            String v = Settings.Global.getString(c.getContentResolver(), "policy_control");
            if (v != null && v.contains(c.getPackageName())) return true;
        } catch (RuntimeException e) {
            Log.i(TAG, "cannot read the policy: " + e);
        }
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    /** What the app remembers about it (the system may also be told by other means). */
    static void set(Context c, boolean on) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply();
    }

    /** What the system says about it, for the settings' line. */
    static String state(Context c) {
        try {
            String v = Settings.Global.getString(c.getContentResolver(), "policy_control");
            if (v != null && v.contains(c.getPackageName())) return "policy_control";
        } catch (RuntimeException ignored) {
        }
        return isOn(c) ? "policy_control" : "";
    }

    private static String read(Process p) {
        StringBuilder s = new StringBuilder();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            String line;
            while ((line = in.readLine()) != null) s.append(line).append('\n');
        } catch (Exception e) {
            Log.i(TAG, "cannot read what su said: " + e);
        }
        return s.toString();
    }
}

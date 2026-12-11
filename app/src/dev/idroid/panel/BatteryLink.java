// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * The client end of ikernel's battery link (kernel/hostlink.h): Android's BatteryManager is
 * the phone's fuel gauge, and what it says becomes the battery iOS's powerd reads
 * (kernel/battery.h). The link is up with the panel's; this reconnects for as long as the
 * app process lives, since iOS goes on running in the background and the battery goes on
 * changing there.
 *
 * The same record carries the phone's own state (the Wi-Fi, the Bluetooth, the brightness,
 * the operator): the guest's frameworks ask for those by name, and what they ask for is
 * only known by asking, so the kernel writes down every name that is asked for and not
 * found (kernel/iokit.cpp). What the phone says is in the log as well.
 */
final class BatteryLink {
    private static final String TAG = "iDroid";
    private static final int MAGIC = 0x54424449;  // 'IDBT'
    /** The record: the magic, the battery (nine numbers), the state (six numbers, two names). */
    private static final int RECORD = 4 + 36 + 24 + 64;
    private static BatteryLink instance;

    private final Context app;
    private final Object lock = new Object();
    private byte[] last;    // the latest report
    private boolean fresh;  // `last` is not yet sent over the connection there is
    private LocalSocket socket;  // the connection, under `lock`
    private boolean started;
    private volatile String rootSsid = "";  // the Wi-Fi's name, as the root reads it
    private volatile int rootRssi;  // and its signal, in dBm

    private BatteryLink(Context c) {
        app = c;
    }

    static File socketPath(Context c) {
        return new File(Kernel.home(c), "battery.sock");
    }

    static synchronized void start(Context c) {
        if (instance == null) instance = new BatteryLink(c.getApplicationContext());
        instance.begin();
    }

    private void begin() {
        if (started) return;
        started = true;
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                publish(intent);
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        if (Build.VERSION.SDK_INT >= 33)
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else
            app.registerReceiver(receiver, filter);
        // The sticky broadcast holds the state as it is now; registering gives it to no
        // receiver.
        Intent now = app.registerReceiver(null, filter);
        if (now != null) publish(now);
        new Thread(this::run, "battery-link").start();
        new Thread(this::watchWifi, "wifi-name").start();
    }

    /**
     * A watch is on a wrist, not on its charger, whatever this phone is plugged into: a watch
     * that charges goes to Nightstand mode whenever it is left alone. So the watch is told the
     * battery's level and that it discharges, unless Settings says it is on its charger (a file
     * `watch-on-charger` in the app's files).
     */
    static boolean watchOnCharger(Context c) {
        return new File(c.getFilesDir(), "watch-on-charger").exists();
    }

    static void setWatchOnCharger(Context c, boolean on) {
        File f = new File(c.getFilesDir(), "watch-on-charger");
        try {
            if (on) f.createNewFile(); else f.delete();
        } catch (java.io.IOException e) {
            android.util.Log.w("iDroid", "cannot keep the watch's charger setting", e);
        }
        synchronized (BatteryLink.class) {
            if (instance != null && instance.lastIntent != null) instance.publish(instance.lastIntent);
        }
    }

    private volatile Intent lastIntent;

    /** One reading, as kernel/hostlink.h says: the values Android gives, little-endian. */
    private void publish(Intent i) {
        lastIntent = i;
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level < 0 || scale <= 0) return;
        int percent = Math.max(0, Math.min(100, level * 100 / scale));
        int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        int plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if (Device.current(app) == Device.WATCH && !watchOnCharger(app)) {
            status = BatteryManager.BATTERY_STATUS_DISCHARGING;
            plugged = 0;
        }
        BatteryManager bm = app.getSystemService(BatteryManager.class);
        // Microamperes, by the documentation; the sign is not the same from one vendor to
        // the next, the charging status is: into the battery while it charges, out otherwise.
        int microamps = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        int current = microamps == Integer.MIN_VALUE ? 0 : Math.abs(microamps / 1000);
        if (status != BatteryManager.BATTERY_STATUS_CHARGING) current = -current;
        int microampHours = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        int charge = microampHours == Integer.MIN_VALUE || microampHours <= 0 ? -1 : microampHours / 1000;
        int cycles = Build.VERSION.SDK_INT >= 34 ? i.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1) : -1;
        ByteBuffer b = ByteBuffer.allocate(RECORD).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(MAGIC);
        b.putInt(percent);
        b.putInt(status);
        b.putInt(plugged);
        b.putInt(i.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) ? 1 : 0);
        b.putInt(i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0));
        b.putInt(i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0));
        b.putInt(current);
        b.putInt(charge);
        b.putInt(cycles);
        phoneState(b);
        synchronized (lock) {
            last = b.array();
            fresh = true;
            lock.notifyAll();
        }
    }

    /**
     * The phone's own state, in the order kernel/battery.h says: the Wi-Fi (its state, its
     * signal in dBm, how many bars of it, its name), the Bluetooth, the brightness in
     * percent, the cellular signal in bars, and the operator's name.
     *
     * What Android tells an ordinary app is what it can: the name of the Wi-Fi and the
     * operator's need permissions this app does not ask for, and the cellular signal needs
     * one that is not worth asking for. The operator's name is read with root when there
     * is root, and the rest is left as it is.
     */
    private void phoneState(ByteBuffer b) {
        int wifi = 2, rssi = 0, link = 0, bluetooth = 2, brightness = 0, signal = -1;
        String ssid = "", carrier = "";
        try {
            WifiManager wm = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                int s = wm.getWifiState();
                wifi = s == WifiManager.WIFI_STATE_DISABLED ? 0 : s == WifiManager.WIFI_STATE_ENABLED ? 1 : 2;
                WifiInfo info = wm.getConnectionInfo();
                if (info != null) {
                    rssi = info.getRssi();
                    String n = info.getSSID();
                    // Without the location permission Android hides the name.
                    if (n != null && !n.startsWith("<unknown")) ssid = n.replace("\"", "");
                }
                // The name is hidden from an app that has no location permission, and the
                // root can read it: the phone's own tools do.
                if (ssid.isEmpty() && !rootSsid.isEmpty()) {
                    ssid = rootSsid;
                    if (rssi < -90) rssi = rootRssi;
                }
                link = Math.max(0, Math.min(4, (rssi + 100) / 12));
            }
        } catch (Throwable e) {
            Log.i(TAG, "no wifi state: " + e);
        }
        try {
            BluetoothAdapter ba = (BluetoothAdapter) app.getSystemService(Context.BLUETOOTH_SERVICE);
            if (ba != null) {
                int s = ba.getState();
                bluetooth = s == BluetoothAdapter.STATE_OFF ? 0 : s == BluetoothAdapter.STATE_ON ? 1 : 2;
            }
        } catch (Throwable e) {
            Log.i(TAG, "no bluetooth state: " + e);
        }
        try {
            int v = Settings.System.getInt(app.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 255);
            brightness = Math.max(0, Math.min(100, v * 100 / 255));
        } catch (Throwable e) {
            Log.i(TAG, "no brightness: " + e);
        }
        try {
            TelephonyManager tm = (TelephonyManager) app.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) {
                String n = tm.getNetworkOperatorName();
                if (n != null) carrier = n.trim();
            }
        } catch (Throwable e) {
            Log.i(TAG, "no operator: " + e);
        }
        if (carrier.isEmpty()) carrier = withRoot("gsm.operator.alpha");
        b.putInt(wifi);
        b.putInt(rssi);
        b.putInt(link);
        b.putInt(bluetooth);
        b.putInt(brightness);
        b.putInt(signal);
        name(b, ssid);
        name(b, carrier);
    }

    /** A name, in the room the record gives it: bytes, then zeros to the end. */
    private void name(ByteBuffer b, String s) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 31) {
            byte[] cut = new byte[31];
            System.arraycopy(bytes, 0, cut, 0, 31);
            bytes = cut;
        }
        b.put(bytes);
        for (int i = bytes.length; i < 32; ++i) b.put((byte) 0);
    }

    /**
     * A property of the system, with root: the operator's name is one this app may not
     * read, and the root can. Empty when there is no root or it says no.
     */
    private String withRoot(String property) {
        return root("getprop " + property);
    }

    /**
     * A command with root, and what it says. The root can read what an ordinary app may
     * not: the name of the Wi-Fi is one of those.
     */
    private String root(String command) {
        try {
            Process p = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            StringBuilder s = new StringBuilder();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = in.readLine()) != null) s.append(line).append('\n');
            }
            if (!p.waitFor(8, TimeUnit.SECONDS)) {
                p.destroy();
                return "";
            }
            return s.toString().trim();
        } catch (Throwable e) {
            return "";
        }
    }

    /**
     * The name of the Wi-Fi and its signal, with root: "iw dev wlan0 link" says the network
     * the chip is on and how strong it is; when that tool is not there, "cmd wifi status"
     * and "dumpsys wifi" say the same in other forms.
     *
     * The name is what iOS is told the phone's network is (the guest's CurrentNetworkInfo
     * gives it as "SSID_STR"), and Android hides it from an app that has no location
     * permission.
     */
    private String[] rootWifi() {
        String ssid = "", rssi = "";
        String out = root("iw dev wlan0 link");
        for (String line : out.split("\n")) {
            line = line.trim();
            // The name is the rest of the line here: a name may have a comma in it.
            if (line.startsWith("SSID:") && ssid.isEmpty()) ssid = line.substring(5).trim();
            else if (line.startsWith("signal:") && rssi.isEmpty()) {
                String v = line.substring(7).trim();
                int space = v.indexOf(' ');
                rssi = space > 0 ? v.substring(0, space) : v;
            }
        }
        if (ssid.isEmpty()) {
            out = root("cmd wifi status");
            for (String line : out.split("\n")) {
                int at = line.indexOf("SSID:");
                if (at < 0) continue;
                ssid = clean(line.substring(at + 5));
                break;
            }
        }
        if (ssid.isEmpty()) {
            out = root("dumpsys wifi");
            for (String line : out.split("\n")) {
                int at = line.indexOf("SSID:");
                if (at < 0) continue;
                ssid = clean(line.substring(at + 5));
                if (!ssid.isEmpty()) break;
            }
        }
        return new String[] {ssid, rssi};
    }

    /** A name as the tools write it: no quotes, no tail after a comma, not the placeholder. */
    private String clean(String v) {
        v = v.trim();
        if (v.startsWith("\"")) {
            int end = v.indexOf('"', 1);
            if (end > 0) v = v.substring(1, end);
        } else {
            int comma = v.indexOf(',');
            if (comma >= 0) v = v.substring(0, comma);
            v = v.trim();
        }
        if (v.startsWith("<") || v.equals("null")) return "";
        return v;
    }

    /**
     * The name of the Wi-Fi, read with root, on its own thread: the answer is there when
     * the battery's record is made, and the asking does not hold the app's own.
     */
    private void watchWifi() {
        while (true) {
            try {
                String[] w = rootWifi();
                rootSsid = w[0];
                try {
                    rootRssi = Integer.parseInt(w[1]);
                } catch (Throwable e) {
                    rootRssi = 0;
                }
                if (!rootSsid.isEmpty()) Log.i(TAG, "the wifi is " + rootSsid + " (" + rootRssi + " dBm)");
                Thread.sleep(30000);
            } catch (InterruptedException e) {
                return;
            } catch (Throwable e) {
                Log.i(TAG, "no wifi name: " + e);
                try {
                    Thread.sleep(30000);
                } catch (InterruptedException x) {
                    return;
                }
            }
        }
    }

    /**
     * Sends the latest report whenever there is a newer one, and over every new connection:
     * an iOS booted again in this app process has a new gauge, which reads nothing until
     * the first report, and must have it before its processes ask whether there is a battery.
     */
    private void run() {
        while (true) {
            byte[] report;
            LocalSocket s;
            synchronized (lock) {
                while (!fresh) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                report = last;
                fresh = false;
                s = socket;
            }
            try {
                if (s == null) s = connect();
                OutputStream out = s.getOutputStream();
                out.write(report);
                out.flush();
            } catch (IOException e) {
                lost(s);
                // The kernel's socket is there from the start, so the first attempt is
                // soon after the app starts: the gauge's first reading must not wait long.
                try {
                    Thread.sleep(200);
                } catch (InterruptedException x) {
                    return;
                }
            }
        }
    }

    private LocalSocket connect() throws IOException {
        LocalSocket s = new LocalSocket();
        try {
            s.connect(new LocalSocketAddress(socketPath(app).getPath(), LocalSocketAddress.Namespace.FILESYSTEM));
            if (s.getPeerCredentials().getUid() != android.os.Process.myUid())
                throw new IOException("unexpected battery socket peer");
        } catch (IOException e) {
            s.close();
            throw e;
        }
        synchronized (lock) {
            socket = s;
        }
        // ikernel never writes: the end of the stream is the end of the system that served it
        // (a write to it would be lost without an error), and the next one is connected to.
        new Thread(() -> {
            try {
                while (s.getInputStream().read() >= 0) {
                }
            } catch (IOException ignored) {
            }
            lost(s);
        }, "battery-link-watch").start();
        return s;
    }

    /** The connection `s` (or none yet) is gone: the latest report goes over the next. */
    private void lost(LocalSocket s) {
        synchronized (lock) {
            if (socket != s) return;  // an older one's
            socket = null;
            fresh = true;
            lock.notifyAll();
        }
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }
}

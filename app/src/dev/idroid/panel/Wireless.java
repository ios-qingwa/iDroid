// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The phone's radios, and the guest's wireless frameworks.
 *
 * The guest's iOS has no wireless driver of its own: Apple's WLAN and Bluetooth drivers
 * are kexts, and this guest loads no kext (everything iDroid puts into the guest is
 * user space: the DNS daemon, the audio driver, the camera's provider). So the guest's
 * frameworks find no controller, and the settings' Wi-Fi switch has nothing to talk to.
 *
 * What those frameworks call the controller is Apple's own name, and it is in the
 * frameworks themselves: the app reads it out of them (the strings of the frameworks that
 * speak to a radio) and writes it beside the root, where the kernel reads it
 * (kernel/iokit.cpp, add_wireless) and publishes a controller under that name. What the
 * guest does with it is written down in the log, and the names it asks for and does not
 * find are written down too, so that the next names are measured rather than guessed.
 *
 * The radios themselves are the phone's: they are read and set here, and what they say
 * goes to the guest with the battery (BatteryLink).
 */
final class Wireless {
    private static final String TAG = "iDroid";
    /** How many controllers are published at most: each is a service in the registry. */
    private static final int MAX_CONTROLLERS = 16;
    /** How much of a framework is read: the names of the controllers are in its strings. */
    private static final long MAX_SCAN = 16L << 20;
    /** Whether the thread that watches the networks near the phone is already running. */
    private static final AtomicBoolean watching = new AtomicBoolean(false);

    private Wireless() {}

    // ---- the phone's own radios ----

    /** Whether the phone's Wi-Fi is on (1), off (0), or is not known (2). */
    static int wifiState(Context c) {
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return 2;
            int s = wm.getWifiState();
            return s == WifiManager.WIFI_STATE_DISABLED ? 0 : s == WifiManager.WIFI_STATE_ENABLED ? 1 : 2;
        } catch (Throwable e) {
            return 2;
        }
    }

    /** Whether the phone's Bluetooth is on (1), off (0), or is not known (2). */
    static int bluetoothState(Context c) {
        try {
            BluetoothAdapter ba = (BluetoothAdapter) c.getApplicationContext().getSystemService(Context.BLUETOOTH_SERVICE);
            if (ba == null) return 2;
            int s = ba.getState();
            return s == BluetoothAdapter.STATE_OFF ? 0 : s == BluetoothAdapter.STATE_ON ? 1 : 2;
        } catch (Throwable e) {
            return 2;
        }
    }

    /**
     * Turns the phone's Wi-Fi on or off. Android's own switch needs a permission this app
     * does not ask for, and the root's tools do it: "svc wifi enable" and "svc wifi
     * disable" are what the phone's own settings use.
     */
    static void setWifi(Context c, boolean on) {
        root("svc wifi " + (on ? "enable" : "disable"));
    }

    /** Turns the phone's Bluetooth on or off, the same way. */
    static void setBluetooth(Context c, boolean on) {
        root("cmd bluetooth_manager " + (on ? "enable" : "disable"));
    }

    /**
     * A command with the root, and what it says. The root can do what an ordinary app may
     * not: switch a radio, and read the name of the network the phone is on.
     */
    static String root(String command) {
        try {
            Process p = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            StringBuilder s = new StringBuilder();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = in.readLine()) != null) s.append(line).append('\n');
            }
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroy();
                return "";
            }
            return s.toString().trim();
        } catch (Throwable e) {
            return "";
        }
    }

    // ---- the guest's frameworks, and the names of their controllers ----

    /**
     * The frameworks of the guest that speak to a radio, and which radio each of them is
     * for: the kind, and the framework's binary in the guest's root.
     */
    private static List<String[]> frameworks(File root) {
        List<String[]> out = new ArrayList<>();
        String[] dirs = {"System/Library/PrivateFrameworks", "System/Library/Frameworks"};
        for (String dir : dirs) {
            File[] fs = new File(root, dir).listFiles();
            if (fs == null) continue;
            Arrays.sort(fs);
            for (File f : fs) {
                if (!f.isDirectory()) continue;
                String kind = kindOf(f.getName());
                if (kind == null) continue;
                File binary = binary(f);
                if (binary == null) continue;
                // The path is the binary's own: it is already under the root, and making
                // it absolute again would put it under the root twice, where there is
                // nothing to read (that is what the 0.4-4 package did: the scan read
                // nothing and no controller was found).
                out.add(new String[] {kind, binary.getPath()});
            }
        }
        return out;
    }

    /** Which radio a framework is for, from its name; null when it is neither. */
    private static String kindOf(String name) {
        if (name.contains("80211") || name.contains("WLAN") || name.contains("WiFi") || name.contains("AirPort")
                || name.contains("CoreWLAN") || name.contains("WirelessRadio"))
            return "wifi";
        if (name.contains("Bluetooth") || name.contains("HCI") || name.contains("CoreBluetooth"))
            return "bluetooth";
        return null;
    }

    /**
     * The binary of a framework: the file of its own name, or the largest file there
     * without an extension. A Mach-O binary has no extension; the plists and the asset
     * catalogs have, and they hold no class names.
     */
    private static File binary(File framework) {
        File own = new File(framework, framework.getName());
        if (own.isFile()) return own;
        File[] inside = framework.listFiles();
        if (inside == null) return null;
        Arrays.sort(inside);
        File best = null;
        for (File f : inside) {
            if (!f.isFile()) continue;
            if (f.getName().indexOf('.') >= 0) continue;
            if (best == null || f.length() > best.length()) best = f;
        }
        if (best != null) return best;
        for (File f : inside)
            if (f.isFile()) return f;
        return null;
    }

    /**
     * A name of a service, as the frameworks' strings have it: it starts with IO or
     * Apple, and it says what it is (a controller, a chip, an HCI, an 80211). The
     * interface is not one of them: that is the network interface, which the registry
     * has already (the guest's en0).
     */
    private static boolean isController(String s) {
        if (s.length() < 8 || s.length() > 48) return false;
        if (!s.startsWith("IO") && !s.startsWith("Apple")) return false;
        if (s.contains("Interface")) return false;
        return s.contains("Controller") || s.contains("Chip") || s.contains("HCI") || s.contains("80211");
    }

    /** The printable strings of a binary, of six characters and more. */
    private static List<String> strings(File f) {
        List<String> out = new ArrayList<>();
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long len = Math.min(r.length(), MAX_SCAN);
            byte[] buf = new byte[1 << 16];
            StringBuilder cur = new StringBuilder();
            for (long off = 0; off < len; ) {
                int n = r.read(buf);
                if (n <= 0) break;
                for (int i = 0; i < n; i++) {
                    int c = buf[i] & 0xff;
                    if (c >= 0x20 && c < 0x7f) cur.append((char) c);
                    else {
                        if (cur.length() >= 6) out.add(cur.toString());
                        cur.setLength(0);
                    }
                }
                off += n;
            }
            if (cur.length() >= 6) out.add(cur.toString());
        } catch (IOException | SecurityException e) {
            Log.i(TAG, "cannot read " + f + ": " + e);
        }
        return out;
    }

    /**
     * The names of the controllers the guest's frameworks look up, one per line: the kind
     * (wifi or bluetooth) and the name. This is what the kernel publishes a controller
     * under (kernel/iokit.cpp, add_wireless).
     *
     * The names that say "controller" come first: that is what the controller's own class
     * is called, and the other names are the ones around it.
     */
    static List<String> controllers(File root) {
        List<String> lines = new ArrayList<>();
        for (String[] fw : frameworks(root)) {
            List<String> found = new ArrayList<>();
            for (String s : strings(new File(fw[1]))) {
                if (!isController(s)) continue;
                String line = fw[0] + " " + s;
                if (!lines.contains(line) && !found.contains(line)) found.add(line);
            }
            found.sort((a, b) -> Integer.compare(rank(a), rank(b)));
            for (String line : found) {
                if (!lines.contains(line)) lines.add(line);
                if (lines.size() >= MAX_CONTROLLERS) return lines;
            }
        }
        return lines;
    }

    /** The names that say "controller" come first. */
    private static int rank(String line) {
        String name = line.substring(line.indexOf(' ') + 1);
        if (name.contains("Controller")) return 0;
        if (name.contains("Chip") || name.contains("HCI")) return 1;
        return 2;
    }

    /**
     * Writes the names out, where the kernel reads them: beside the root, in the app's own
     * directory, which it can write without the root's help.
     *
     * Reading the frameworks is a walk over tens of megabytes, so what it finds is kept,
     * and read again when the firmware is prepared anew (the root is newer than the file).
     * The file is written even when nothing was found: that is what keeps the walk from
     * happening at every boot.
     */
    static void writeForKernel(Context c) {
        File home = Kernel.home(c);
        File root = new File(home, "root");
        File out = new File(home, "wireless.txt");
        if (out.isFile() && out.lastModified() >= root.lastModified()) return;
        List<String> lines = controllers(root);
        try (FileWriter w = new FileWriter(out)) {
            for (String line : lines) w.write(line + "\n");
            Log.i(TAG, "the radio controllers' names: " + lines);
        } catch (IOException e) {
            Log.w(TAG, "cannot write the radio controllers' names", e);
        }
    }

    /**
     * The networks near the phone, and where the kernel reads them: "iw dev wlan0 scan"
     * says them, with the root's help. The guest's Wi-Fi list is the phone's list, so
     * the two have to be the same.
     *
     * One line per network: the name, the address, the signal and the channel.
     */
    static void writeNetworks(Context c) {
        File home = Kernel.home(c);
        File out = new File(home, "networks.txt");
        List<String> lines = networks();
        try (FileWriter w = new FileWriter(out)) {
            for (String line : lines) w.write(line + "\n");
            Log.i(TAG, "the networks near the phone: " + lines.size());
        } catch (IOException e) {
            Log.w(TAG, "cannot write the networks", e);
        }
    }

    /**
     * Keeps the list of the networks near the phone up to date. The guest asks for it
     * when its Wi-Fi page is opened, and the phone's list is a minute old at most.
     */
    static void watchNetworks(Context c) {
        if (!watching.compareAndSet(false, true)) return;
        new Thread(() -> {
            while (true) {
                try {
                    writeNetworks(c);
                    Thread.sleep(60000);
                } catch (InterruptedException e) {
                    return;
                } catch (Throwable e) {
                    Log.w(TAG, "the networks are not read", e);
                    try {
                        Thread.sleep(60000);
                    } catch (InterruptedException x) {
                        return;
                    }
                }
            }
        }, "wifi-networks").start();
    }

    /** The networks near the phone: "iw dev wlan0 scan", with the root's help. */
    private static List<String> networks() {
        List<String> out = new ArrayList<>();
        String scan = root("iw dev wlan0 scan");
        String bssid = "", ssid = "";
        int rssi = 0, freq = 0;
        for (String line : scan.split("\n")) {
            line = line.trim();
            if (line.startsWith("BSS ")) {
                if (!bssid.isEmpty()) add(out, ssid, bssid, rssi, freq);
                bssid = "";
                ssid = "";
                rssi = 0;
                freq = 0;
                String rest = line.substring(4).trim();
                int space = rest.indexOf(' ');
                bssid = space > 0 ? rest.substring(0, space) : rest;
            } else if (line.startsWith("SSID:")) {
                ssid = line.substring(5).trim();
            } else if (line.startsWith("signal:")) {
                String v = line.substring(7).trim();
                int space = v.indexOf(' ');
                try {
                    rssi = (int) Double.parseDouble(space > 0 ? v.substring(0, space) : v);
                } catch (Throwable e) {
                    rssi = 0;
                }
            } else if (line.startsWith("freq:")) {
                try {
                    freq = Integer.parseInt(line.substring(5).trim());
                } catch (Throwable e) {
                    freq = 0;
                }
            }
        }
        if (!bssid.isEmpty()) add(out, ssid, bssid, rssi, freq);
        if (out.isEmpty()) out.addAll(networksFromDumpsys());
        return out;
    }

    /** The networks near the phone, as Android says it: "dumpsys wifi" lists them. */
    private static List<String> networksFromDumpsys() {
        List<String> out = new ArrayList<>();
        String dump = root("dumpsys wifi");
        String bssid = "", ssid = "";
        int rssi = 0;
        for (String line : dump.split("\n")) {
            String t = line.trim();
            int at = t.indexOf("BSSID:");
            if (at >= 0) {
                if (!bssid.isEmpty()) add(out, ssid, bssid, rssi, 0);
                bssid = "";
                ssid = "";
                rssi = 0;
                String rest = t.substring(at + 6).trim();
                int space = rest.indexOf(' ');
                bssid = space > 0 ? rest.substring(0, space) : rest;
                continue;
            }
            at = t.indexOf("SSID:");
            if (at >= 0) {
                ssid = t.substring(at + 5).trim();
                continue;
            }
            at = t.indexOf("RSSI:");
            if (at >= 0) {
                String rest = t.substring(at + 5).trim();
                int space = rest.indexOf(' ');
                try {
                    rssi = Integer.parseInt(space > 0 ? rest.substring(0, space) : rest);
                } catch (Throwable e) {
                    rssi = 0;
                }
            }
        }
        if (!bssid.isEmpty()) add(out, ssid, bssid, rssi, 0);
        return out;
    }

    /** One line of the list: the name, the address, the signal and the channel. */
    private static void add(List<String> out, String ssid, String bssid, int rssi, int freq) {
        if (ssid.isEmpty() || bssid.isEmpty()) return;  // a hidden network
        out.add(ssid + "|" + bssid + "|" + rssi + "|" + channel(freq));
    }

    /** The channel of a frequency in MHz. */
    private static int channel(int freq) {
        if (freq >= 2412 && freq <= 2472) return (freq - 2407) / 5;
        if (freq >= 5180 && freq <= 5825) return (freq - 5000) / 5;
        return 0;
    }

    /**
     * What the guest's wireless frameworks have to say about a radio: the strings of the
     * frameworks that speak to it. This is what the names are read out of, and it is in
     * the logs so that it can be read without the device.
     */
    static String frameworkStrings(File root) {
        StringBuilder s = new StringBuilder();
        for (String[] fw : frameworks(root)) {
            s.append("== ").append(fw[0]).append(": ").append(fw[1]).append('\n');
            for (String line : strings(new File(fw[1]))) {
                if (line.length() > 96) continue;
                if (!isController(line) && !line.contains("80211") && !line.contains("WLAN")
                        && !line.contains("AirPort") && !line.contains("Bluetooth") && !line.contains("HCI"))
                    continue;
                s.append(line).append('\n');
            }
        }
        return s.toString();
    }

    /** What the guest's kexts are: the drivers a real iPhone has, and this guest has none. */
    static String extensions(File root) {
        StringBuilder s = new StringBuilder();
        File[] fs = new File(root, "System/Library/Extensions").listFiles();
        if (fs == null) return "(no Extensions)\n";
        Arrays.sort(fs);
        for (File f : fs) s.append(f.getName()).append(f.isDirectory() ? "/" : "").append('\n');
        return s.toString();
    }
}

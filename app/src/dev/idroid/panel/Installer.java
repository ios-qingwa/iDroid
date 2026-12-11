// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.OpenableColumns;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Puts IPA files into iOS (InstallActivity hands them to MainActivity, which calls this).
 * The app's part is unpacking: an IPA's Payload/ goes into iOS's inbox,
 * /private/var/mobile/Media/iDroidInbox/NAME (written as NAME.part, renamed when whole), and
 * a byte into the FIFO .wake there wakes the installer daemon in iOS
 * (guest/installer/idroid-installd.m), which installs it: its icon appears on the Home
 * Screen, or iOS says why not. While iOS is not running nobody reads the FIFO: the daemon
 * looks into the inbox when it starts.
 */
final class Installer {
    private static final String TAG = "iDroid";
    static final String ACTION = "dev.idroid.panel.INSTALL";
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();

    private Installer() { }

    /** The name a content provider gives the file, or null. */
    static String displayName(Context c, Uri u) {
        if ("file".equals(u.getScheme())) return u.getLastPathSegment();
        try (Cursor cur = c.getContentResolver().query(u, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getString(0);
        } catch (RuntimeException e) {
            Log.w(TAG, "no name for " + u, e);
        }
        return null;
    }

    /** Installs the files of an ACTION intent (in its clip), one after the other. */
    static void handle(Context c, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction()) || intent.getClipData() == null) return;
        Context app = c.getApplicationContext();
        // The iPhone's inbox, whatever device the app is by the time a file is unpacked: the
        // installer daemon is the iPhone's (InstallActivity takes no file as another device).
        File home = Device.PHONE.home(app);
        ClipData clip = intent.getClipData();
        for (int i = 0; i < clip.getItemCount(); i++) {
            Uri u = clip.getItemAt(i).getUri();
            if (u != null) worker.execute(() -> install(app, home, u, c));
        }
    }

    /** Installs one IPA file: the settings' file picker hands one over. */
    static void installFile(Context c, Uri u) {
        if (u == null) return;
        worker.execute(() -> install(c.getApplicationContext(), Kernel.home(c), u, c));
    }

    private static void install(Context c, File home, Uri uri, Context ui) {
        File inbox = new File(home, "root/private/var/mobile/Media/iDroidInbox");
        String name = displayName(c, uri);
        if (name == null) name = String.valueOf(uri.getLastPathSegment());
        String entry = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date());
        File part = new File(inbox, entry + ".part");
        try {
            if (!inbox.isDirectory() && !inbox.mkdirs()) throw new IOException("cannot make " + inbox);
            long size = size(c, uri), free = new StatFs(inbox.getPath()).getAvailableBytes();
            if (size > 0 && size * 2 > free) {  // the app unpacked is about as big again
                toast(c, c.getString(R.string.ipa_no_space, Setup.bytes(size * 2), Setup.bytes(free)));
                return;
            }
            int[] why = {0};
            String[] culprit = {null};
            int found = unpack(c, uri, part, why, culprit);
            if (found != 0) {
                deleteAll(part);
                if (found == 2 && culprit[0] != null && why[0] == R.string.ipa_encrypted)
                    // A message this long does not fit in a toast: it says why the app
                    // cannot run here and what to do about it, and it has to be read.
                    say(ui, c.getString(R.string.ipa_encrypted_title),
                        c.getString(R.string.ipa_encrypted_in, name, culprit[0]));
                else if (found == 2) toast(c, c.getString(why[0], name));
                else toast(c, c.getString(found < 0 ? R.string.ipa_not_zip : R.string.ipa_no_payload, name));
                return;
            }
            if (!part.renameTo(new File(inbox, entry))) throw new IOException("cannot rename " + part);
        } catch (IOException | SecurityException e) {
            Log.e(TAG, "cannot unpack " + uri, e);
            deleteAll(part);
            toast(c, c.getString(R.string.ipa_read_failed, name));
            return;
        }
        wake(new File(inbox, ".wake"));
        watchGuest(c, name);  // what iOS makes of it is said in its log
    }

    /**
     * What iOS made of the app: the installer daemon in it says so in its log (the app is
     * installed, or why it is not). The log is the app's own (files/ikernel.log), so the line
     * can be read and shown here too.
     */
    private static void watchGuest(Context c, String name) {
        new Thread(() -> {
            File log = new File(Kernel.home(c), "ikernel.log");
            long from = log.length();
            long until = android.os.SystemClock.uptimeMillis() + 180000;
            while (android.os.SystemClock.uptimeMillis() < until) {
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    return;
                }
                long to = log.length();
                if (to <= from) continue;
                String text = read(log, from, to);
                from = to;
                for (String line : text.split("\n")) {
                    if (line.contains("Cannot install")) {
                        toast(c, c.getString(R.string.ipa_guest_says, line.trim()));
                        return;
                    }
                    if (line.contains("installed, LaunchServices rebuilt")) {
                        toast(c, c.getString(R.string.ipa_installed, name));
                        return;
                    }
                }
            }
        }, "guest-says").start();
    }

    /** The bytes of the file from `from` to `to`. */
    private static String read(File f, long from, long to) {
        try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "r")) {
            int n = (int) Math.min(to - from, 1 << 16);
            byte[] b = new byte[n];
            r.seek(from);
            r.readFully(b);
            return new String(b, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    /**
     * The head of the entry, when it is a file right in the .app folder (the app's own
     * executable is one; the frameworks and resources are in folders below it): null for
     * everything else, and then nothing of the entry is read. What is read is consumed, so
     * the caller writes it out before the rest of the entry.
     */
    private static byte[] readHead(ZipInputStream zip, String name) throws IOException {
        String rest = name.substring("Payload/".length());
        int first = rest.indexOf('/');
        if (first < 0 || rest.indexOf('/', first + 1) >= 0) return null;
        byte[] head = new byte[MachO.HEAD_BYTES];
        int n = 0;
        while (n < head.length) {
            int r = zip.read(head, n, head.length - n);
            if (r <= 0) break;
            n += r;
        }
        if (n < 8) return null;
        byte[] out = new byte[n];
        System.arraycopy(head, 0, out, 0, n);
        return out;
    }

    /** Payload/ of the IPA into `to`. 0: done; -1: not a ZIP archive; 1: no Payload/ in it; 2: an app iOS cannot take. */
    private static int unpack(Context c, Uri uri, File to, int[] why, String[] culprit) throws IOException {
        try (InputStream raw = c.getContentResolver().openInputStream(uri)) {
            if (raw == null) throw new IOException("no stream");
            ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw, 1 << 16));
            boolean any = false, payload = false;
            byte[] buf = new byte[1 << 16];
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                any = true;
                if (!e.getName().startsWith("Payload/")) continue;  // iTunesMetadata, SwiftSupport, Symbols
                payload = true;
                File f = new File(to, e.getName());
                if (!f.getCanonicalPath().startsWith(to.getCanonicalPath() + File.separator)) continue;
                if (e.isDirectory()) {
                    f.mkdirs();
                    continue;
                }
                f.getParentFile().mkdirs();
                try (OutputStream out = new FileOutputStream(f)) {
                    // The app's own executable (the file right in the .app folder) is looked at
                    // on the way: what iOS cannot take of it is said before anything is sent.
                    byte[] head = readHead(zip, e.getName());
                    if (head != null) {
                        out.write(head, 0, head.length);
                        if (MachO.isMachO(head)) {
                            int problem = MachO.problem(head);
                            if (problem != 0) {
                                why[0] = problem;
                                culprit[0] = e.getName();  // which executable it is
                                return 2;
                            }
                        }
                    }
                    for (int n; (n = zip.read(buf)) > 0; ) out.write(buf, 0, n);
                }
            }
            return !any ? -1 : payload ? 0 : 1;
        }
    }

    private static long size(Context c, Uri u) {
        try (Cursor cur = c.getContentResolver().query(u, new String[] {OpenableColumns.SIZE}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getLong(0);
        } catch (RuntimeException e) {
            Log.w(TAG, "no size for " + u, e);
        }
        return -1;
    }

    /** A byte into the daemon's FIFO; nothing if nobody reads it (iOS not running yet). */
    private static void wake(File fifo) {
        try {
            FileDescriptor fd = Os.open(fifo.getPath(), OsConstants.O_WRONLY | OsConstants.O_NONBLOCK, 0);
            try {
                Os.write(fd, new byte[] {'\n'}, 0, 1);
            } finally {
                Os.close(fd);
            }
        } catch (ErrnoException | IOException e) {
            Log.i(TAG, "installer not running (" + e.getMessage() + "): it looks when iOS starts");
        }
    }

    private static void toast(Context c, String text) {
        Log.w(TAG, text);
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(c, text, Toast.LENGTH_LONG).show());
    }

    /**
     * A message that is too long for a toast: a dialog, so that it can be read and
     * copied. A toast that long is gone before it is read, and this is the message
     * that says why the app cannot run here and what to do about it.
     */
    private static void say(Context ui, String title, String text) {
        Log.w(TAG, title + ": " + text);
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                new android.app.AlertDialog.Builder(ui)
                        .setTitle(title)
                        .setMessage(text)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
            } catch (Exception e) {
                // No window to put a dialog in: the toast is what is left.
                Toast.makeText(ui, text, Toast.LENGTH_LONG).show();
            }
        });
    }

    private static void deleteAll(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File ch : children) deleteAll(ch);
        f.delete();
    }
}

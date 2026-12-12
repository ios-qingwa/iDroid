// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.app.Activity;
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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Puts IPA files into iOS (InstallActivity hands them to MainActivity, which calls this).
 * The app's part is unpacking: an IPA's Payload/ goes into iOS's inbox,
 * /private/var/mobile/Media/iDroidInbox/NAME (written as NAME.part, renamed when whole), and
 * a byte into the FIFO .wake there wakes the installer daemon in iOS
 * (guest/installer/idroid-installd.m), which installs it: the Android history reads the job receipt. While iOS is not running nobody reads the FIFO: the daemon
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

    /** Installs one IPA file: the settings' file picker hands one over. */
    static void installFile(Activity ui, Uri u) {
        if (u == null) return;
        Context app = ui.getApplicationContext();
        Device device = Device.current(app);
        if (!device.ios()) return;
        final File home = device.home(app);
        worker.execute(() -> {
            try {
                InstallJobs store = new InstallJobs(home);
                String name = displayName(app, u);
                InstallJobs.Job j = new InstallJobs.Job(InstallJobs.newId(),
                        name != null ? name : String.valueOf(u.getLastPathSegment()));
                store.save(j, "queued", "");
                try {
                    install(app, store, j, u, ui);
                } catch (IOException | RuntimeException e) {
                    Log.e(TAG, "Cannot save IPA result", e);
                    toast(app, app.getString(R.string.ipa_status_error));
                }
                store.recover();
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "IPA queue unavailable", e);
                toast(app, app.getString(R.string.ipa_status_error));
            }
        });
    }

    static void recover(Context c) {
        Device device = Device.current(c);
        if (!device.ios()) return;
        File home = device.home(c);
        worker.execute(() -> {
            try { new InstallJobs(home).recover(); }
            catch (IOException e) { Log.w(TAG, "Cannot recover IPA jobs", e); }
        });
    }

    /** Serialize extraction and cleanup on the same worker, even for multi-file shares. */
    static void handle(Activity activity, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction()) || intent.getClipData() == null) return;
        Context app = activity.getApplicationContext();
        // 固定选择时的系统目录。排队期间切换设备不会把安装包投递给另一个系统。
        Device device = Device.current(app);
        if (!device.ios()) return;
        File home = device.home(app);
        ClipData clip = intent.getClipData();
        worker.execute(() -> {
            try {
                InstallJobs store = new InstallJobs(home);
                try { store.recover(); }
                catch (IOException e) { Log.w(TAG, "Cannot recover earlier IPA jobs", e); }
                Map<InstallJobs.Job, Uri> queue = new LinkedHashMap<>();
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u == null) continue;
                    String name = displayName(app, u);
                    InstallJobs.Job j = new InstallJobs.Job(InstallJobs.newId(),
                            name != null ? name : String.valueOf(u.getLastPathSegment()));
                    try {
                        store.save(j, "queued", "");
                        queue.put(j, u);
                    } catch (IOException | RuntimeException e) {
                        Log.e(TAG, "Cannot queue IPA", e);
                        toast(app, app.getString(R.string.ipa_status_error));
                    }
                }
                for (Map.Entry<InstallJobs.Job, Uri> item : queue.entrySet()) {
                    try {
                        install(app, store, item.getKey(), item.getValue(), activity);
                    } catch (IOException | RuntimeException e) {
                        Log.e(TAG, "Cannot save IPA result", e);
                        toast(app, app.getString(R.string.ipa_status_error));
                    }
                }
                store.recover();
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "IPA queue unavailable", e);
                toast(app, app.getString(R.string.ipa_status_error));
            }
        });
        InstallHistory.show(activity);
    }

    private static void install(Context c, InstallJobs store, InstallJobs.Job job, Uri uri, Context ui) throws IOException {
        File inbox = store.inbox, part = new File(inbox, job.id + ".part");
        File staging = null;
        String failure = null;
        int[] why = {0};
        String[] culprit = {null};
        try {
            if (!inbox.isDirectory() && !inbox.mkdirs()) throw new IOException("Cannot create inbox");
            long size = size(c, uri), free = new StatFs(inbox.getPath()).getAvailableBytes();
            if (size > free / 2) {
                failure = c.getString(R.string.ipa_no_space,
                        Setup.bytes(size > Long.MAX_VALUE / 2 ? Long.MAX_VALUE : size * 2), Setup.bytes(free));
            } else {
                store.save(job, "unpacking", "");
                if (!part.mkdir()) throw new IOException("Cannot create staging directory");
                staging = part;
                int found = unpack(c, uri, part, store, job, why, culprit);
                if (found != 0) {
                    if (found == 2 && culprit[0] != null && why[0] == R.string.ipa_encrypted)
                        // A message this long does not fit in a toast: it says why the app
                        // cannot run here and what to do about it, and it has to be read.
                        failure = c.getString(R.string.ipa_encrypted_in, job.name, culprit[0]);
                    else if (found == 2) failure = c.getString(why[0], job.name);
                    else failure = c.getString(found < 0 ? R.string.ipa_not_zip : R.string.ipa_no_payload, job.name);
                } else {
                    // 先记录等待状态再发布完整目录，避免覆盖客体刚写回的结果。
                    store.save(job, "waiting", "");
                    if (!part.renameTo(new File(inbox, job.id))) throw new IOException("Cannot publish IPA");
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Cannot unpack IPA", e);
            failure = c.getString(R.string.ipa_read_failed, job.name) +
                    (e.getMessage() != null ? " " + e.getMessage() : "");
        }
        if (failure != null) {
            store.fail(job, staging, failure);
            if (why[0] != 0) say(ui, c.getString(R.string.ipa_encrypted_title), failure);
        } else {
            wake(new File(inbox, ".wake"));
            watchGuest(c, job.name);  // what iOS makes of it is said in its log
        }
    }

    static void installClip(Context context) {
        Context c = context.getApplicationContext();
        worker.execute(() -> {
            File inbox = new InstallJobs(Device.PHONE.home(c)).inbox;
            // Use the IPA worker's staging names so recovery can reclaim interrupted copies.
            // No job record: Clip is bundled with the app and keeps the guest's error alerts.
            File entry = new File(inbox, InstallJobs.newId());
            File stage = new File(entry + ".part");
            try {
                if (GuestFiles.copy(c, "assets/clip/", stage) < 2 || !stage.renameTo(entry))
                    throw new IOException("Could not stage Clip");
                wake(new File(inbox, ".wake"));
                toast(c, c.getString(R.string.clip_pending));
            } catch (IOException e) {
                InstallJobs.deletePart(stage);
                toast(c, c.getString(R.string.clip_failed));
            }
        });
    }

    /** Payload/ of the IPA into `to`. 0: done; -1: not a ZIP archive; 1: no Payload/ in it; 2: an app iOS cannot take. */
    private static int unpack(Context c, Uri uri, File to, InstallJobs store, InstallJobs.Job job,
            int[] why, String[] culprit) throws IOException {
        try (InputStream raw = c.getContentResolver().openInputStream(uri)) {
            if (raw == null) throw new IOException("no stream");
            ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw, 1 << 16));
            boolean any = false, payload = false;
            long last = android.os.SystemClock.elapsedRealtime();
            byte[] buf = new byte[1 << 16];
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                any = true;
                File f = InstallJobs.payloadFile(to, e.getName());
                if (f == null) continue;
                payload = true;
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
                    for (int n; (n = zip.read(buf)) > 0; ) {
                        out.write(buf, 0, n);
                        job.bytes += n;
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (now - last >= 350) {
                            store.save(job, "unpacking", "");
                            last = now;
                        }
                    }
                }
            }
            return !any ? -1 : payload ? 0 : 1;
        }
    }

    /**
     * The head of the entry, when it is a file right in the .app folder (the app's own
     * executable is one; the frameworks and resources are in folders below it): null for
     * everything else, and then nothing of the entry is read. What is read is consumed, so
     * the caller writes it out before the rest of the entry.
     */
    private static byte[] readHead(ZipInputStream zip, String name) throws IOException {
        if (!name.startsWith("Payload/")) return null;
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

    /**
     * A message that is too long for a toast: a dialog, so that it can be read and
     * copied. A toast that long is gone before it is read, and this is the message
     * that says why the app cannot run here and what to do about it.
     */
    private static void say(Context ui, String title, String text) {
        if (ui == null) return;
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
                        toast(c, c.getString(R.string.ipa_guest_installed, name));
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
        signal(fifo, (byte)'\n');
    }

    static boolean quickAction(Context c, byte command) {
        return signal(new File(Device.PHONE.home(c), "quick-actions.fifo"), command);
    }

    private static boolean signal(File fifo, byte command) {
        try {
            FileDescriptor fd = Os.open(fifo.getPath(), OsConstants.O_WRONLY | OsConstants.O_NONBLOCK | OsConstants.O_NOFOLLOW, 0);
            try { return OsConstants.S_ISFIFO(Os.fstat(fd).st_mode) && Os.write(fd, new byte[]{command}, 0, 1) == 1; }
            finally { Os.close(fd); }
        } catch (ErrnoException | IOException e) {
            Log.i(TAG, "Guest FIFO unavailable: " + e.getMessage());
            return false;
        }
    }

    private static void toast(Context c, String text) {
        Log.w(TAG, text);
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(c, text, Toast.LENGTH_LONG).show());
    }
}

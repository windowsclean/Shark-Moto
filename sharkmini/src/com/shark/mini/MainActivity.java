package com.shark.mini;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import rikka.shizuku.Shizuku;

/**
 * Shark Mini - minimal two-button wrapper around the Shark-Neo plant.
 *
 * Button 1: request Shizuku (uid=2000) permission.
 * Button 2: run the bundled plant (lib/arm64-v8a/libk66127.so run) as shell
 *           via Shizuku, using the same argv / cwd / environment as the
 *           official Shark-Neo app. The plant performs the kernel exploit,
 *           one-shot ksud late-load, waits for su and runs manager setup.
 *           Afterwards SELinux is restored to Enforcing and FinaSU is opened.
 *
 * The app never re-implements the exploit; it only execve()s the shipped ELF
 * from nativeLibraryDir, exactly like the full Shark-Neo app does.
 */
public class MainActivity extends Activity {

    private static final int    REQ_SHIZUKU = 1001;
    private static final String MANAGER_PKG = "me.yuki.fina";   // root manager to late-load into
    private static final String MANAGER_NAME= "finasu";         // label the plant expects
    private static final String PLANT_NAME  = "libk66127.so";   // 6.6.127 plant
    private static final String KMI         = "android15-6.6";  // kernel module interface
    private static final String LOGFILE     = "/data/local/tmp/shark-run.log";
    private static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";
    private static final String[] SHELL_ENV = {
            "PATH=/system/bin:/system/xbin:/data/adb/ksu/bin",
            "HOME=/"
    };

    // Shizuku pushes its binder asynchronously when the process starts, and the
    // server may be started after this activity is already on screen (or the
    // binder may be killed by battery optimization). Poll briefly + listen.
    private static final long POLL_INTERVAL_MS = 500;
    private static final int  MAX_POLLS        = 60;   // 30 s

    private final Handler ui = new Handler(Looper.getMainLooper());

    private TextView out;
    private Button   bShizuku;
    private Button   bRoot;

    private int     pollCount;
    private boolean pollScheduled;
    private String  lastState;
    private boolean loggedManager;

    private final Runnable pollTask = new Runnable() {
        @Override public void run() {
            pollScheduled = false;
            if (isFinishing() || isDestroyed()) return;
            if (isBinderUp()) {
                refresh();
                return;
            }
            if (pollCount++ < MAX_POLLS) {
                refresh();
                pollScheduled = true;
                ui.postDelayed(this, POLL_INTERVAL_MS);
            }
        }
    };

    private final Shizuku.OnRequestPermissionResultListener permListener =
            new Shizuku.OnRequestPermissionResultListener() {
                @Override public void onRequestPermissionResult(int requestCode, int grantResult) {
                    log("permission result: code=" + requestCode + " grant=" + grantResult
                            + (grantResult == PackageManager.PERMISSION_GRANTED ? " (GRANTED)" : " (DENIED)"));
                    refresh();
                }
            };

    private final Shizuku.OnBinderReceivedListener binderReceivedListener =
            new Shizuku.OnBinderReceivedListener() {
                @Override public void onBinderReceived() {
                    log("binder received from Shizuku");
                    refresh();
                }
            };

    private final Shizuku.OnBinderDeadListener binderDeadListener =
            new Shizuku.OnBinderDeadListener() {
                @Override public void onBinderDead() {
                    log("Shizuku binder died (server stopped, or killed by battery optimization)");
                    refresh();
                    startPolling();
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        try {
            Shizuku.addRequestPermissionResultListener(permListener);
        } catch (Throwable t) {
            log("perm listener register failed: " + t);
        }
        try {
            Shizuku.addBinderReceivedListener(binderReceivedListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
        } catch (Throwable t) {
            log("binder listener register failed: " + t);
        }
        logManagerInfo();
        refresh();
        startPolling();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Coming back from the Shizuku app (after starting the service) must
        // re-check instead of showing the stale state from launch.
        refresh();
        startPolling();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(pollTask);
        try { Shizuku.removeRequestPermissionResultListener(permListener); } catch (Throwable ignored) { }
        try { Shizuku.removeBinderReceivedListener(binderReceivedListener); } catch (Throwable ignored) { }
        try { Shizuku.removeBinderDeadListener(binderDeadListener); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    // ---------------------------------------------------------------- UI
    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        root.setPadding(p, p, p, p);

        TextView title = new TextView(this);
        title.setText("Shark Mini\nkernel " + System.getProperty("os.version"));
        title.setTextSize(15);
        root.addView(title);

        bShizuku = new Button(this);
        bShizuku.setText("1. Request Shizuku access");
        bShizuku.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { requestShizuku(); }
        });
        root.addView(bShizuku);

        bRoot = new Button(this);
        bRoot.setText("2. Root phone (clean boot only)");
        bRoot.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doRoot(); }
        });
        root.addView(bRoot);

        out = new TextView(this);
        out.setTextSize(11);
        out.setTypeface(Typeface.MONOSPACE);
        out.setTextIsSelectable(true);
        out.setText("ready. Tap Root phone only after a fresh reboot,\n"
                + "once the system has settled (about 5 minutes uptime).\n");

        ScrollView sv = new ScrollView(this);
        sv.addView(out);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private void log(final String s) {
        appendPersistent(s);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (out != null) out.append(s + "\n");
        } else {
            ui.post(new Runnable() {
                @Override public void run() {
                    if (out != null) out.append(s + "\n");
                }
            });
        }
    }

    /** Append to a file that survives app death / device reboot for post-mortem diagnosis. */
    private synchronized void appendPersistent(String s) {
        try {
            File dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            if (dir == null) return;
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "shark-mini.log");
            String stamp = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                    .format(new Date());
            FileOutputStream fos = new FileOutputStream(f, true);
            try {
                fos.write((stamp + " " + s + "\n").getBytes("UTF-8"));
            } finally {
                fos.close();
            }
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------- state
    private boolean isBinderUp() {
        try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; }
    }

    private void startPolling() {
        if (pollScheduled || isBinderUp()) return;   // listener handles arrival
        pollCount = 0;
        pollScheduled = true;
        ui.postDelayed(pollTask, POLL_INTERVAL_MS);
    }

    private void refresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ui.post(new Runnable() {
                @Override public void run() { refresh(); }
            });
            return;
        }
        boolean binder = isBinderUp();
        boolean granted = false;
        int shizukuVersion = 0;
        if (binder) {
            try { shizukuVersion = Shizuku.getVersion(); } catch (Throwable ignored) { }
            try { granted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; }
            catch (Throwable ignored) { }
        }
        bShizuku.setEnabled(!granted);
        bRoot.setEnabled(granted);

        String state = (binder ? "up(v" + shizukuVersion + ")" : "down") + " granted=" + granted;
        if (!state.equals(lastState)) {
            lastState = state;
            log("state: shizuku=" + state);
            if (!binder) {
                log("Shizuku not detected. Start Shizuku (Wireless ADB) and keep it");
                log("unrestricted: Settings > Apps > Shizuku > Battery > Unrestricted");
                log("(same for Shark Mini), then return to this screen.");
            }
        }
    }

    private void logManagerInfo() {
        if (loggedManager) return;
        loggedManager = true;
        try {
            String ver = getPackageManager().getPackageInfo(SHIZUKU_PKG, 0).versionName;
            log("Shizuku app installed: v" + ver);
        } catch (Throwable t) {
            log("Shizuku app (" + SHIZUKU_PKG + ") NOT installed: " + t);
        }
    }

    // ----------------------------------------------------------- actions
    private void requestShizuku() {
        try {
            if (!Shizuku.pingBinder()) {
                log("Shizuku server not running - start it via Wireless ADB first, then retry.");
                startPolling();
                return;
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                log("already granted.");
                refresh();
                return;
            }
            Shizuku.requestPermission(REQ_SHIZUKU);
            log("permission dialog requested...");
        } catch (Throwable t) {
            log("request failed: " + t);
        }
    }

    private void doRoot() {
        try {
            if (!Shizuku.pingBinder()) { log("no Shizuku binder."); startPolling(); return; }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                log("grant Shizuku first (button 1).");
                return;
            }
        } catch (Throwable t) { log("check failed: " + t); return; }
        new Thread(new Runnable() { @Override public void run() { runRootFlow(); } }).start();
    }

    private void runRootFlow() {
        try {
            getFilesDir();   // make sure PYB110_FILES_DIR exists for the root child
            if (isKernelsuLive()) {
                log("already rooted: kernelsu module is live");
                log("skipping exploit/plant in this boot");
                postRoot();
                openManager();
                return;
            }
            log("kernelsu not live -> starting plant (run mode)");
            runPlant();
        } catch (Throwable t) {
            log("root flow error: " + t);
        }
    }

    /** Same argv, cwd and environment layout as the official Shark-Neo run. */
    private void runPlant() {
        try {
            final String nativeDir = getApplicationInfo().nativeLibraryDir;
            final String plant = nativeDir + "/" + PLANT_NAME;
            final String[] env = buildEnv(nativeDir);
            final String[] cmd = new String[] { plant, "run" };

            log("exec " + plant + " run  (uid=2000 via Shizuku)");
            log("cwd=" + nativeDir);
            log("filesDir=" + getFilesDir().getAbsolutePath());
            final Process p = spawn(cmd, env, nativeDir);

            Thread errPump = new Thread(new Runnable() {
                @Override public void run() { pump(p.getErrorStream()); }
            });
            errPump.setDaemon(true);
            errPump.start();
            pump(p.getInputStream());
            int rc = p.waitFor();
            try { errPump.join(2000); } catch (InterruptedException ignored) { }
            log("exploit exit=" + rc);

            if (rc == 0) {
                postRoot();
                openManager();
            } else {
                log("plant failed. Reboot and retry on a clean boot.");
            }
        } catch (Throwable t) {
            log("plant error: " + t);
        }
    }

    /** Matches JailbreakCore.buildEnv() for the CVE66127 / finasu profile. */
    private String[] buildEnv(String nativeDir) {
        String filesDir = getFilesDir().getAbsolutePath();
        java.util.ArrayList<String> e = new java.util.ArrayList<String>();
        e.add("PATH=/system/bin:/system/xbin:/data/adb/ksu/bin");
        e.add("HOME=/");
        e.add("PYB110_DIR=" + nativeDir);
        e.add("PYB110_KMI=" + KMI);
        e.add("PYB110_MANAGER=" + MANAGER_NAME);
        e.add("PYB110_MANAGER_PKG=" + MANAGER_PKG);
        e.add("PYB110_LATE_LOAD=1");
        e.add("PYB110_UNLOAD_GUARD=1");
        e.add("PYB110_GATE=1");
        e.add("PYB110_DISABLE_ANTIROOT=1");
        e.add("PYB110_SUSFS=0");
        e.add("PYB110_VFS=0");
        e.add("PYB110_CHASE=1");
        e.add("PYB110_UNIVERSAL=0");
        e.add("PYB110_UNIVERSAL_KSUD=" + nativeDir + "/libksud_universal.so");
        e.add("PYB110_FILES_DIR=" + filesDir);
        e.add("PYB110_SUSFS_KO=" + nativeDir + "/libsusfs_guard_lkm_612.so");
        e.add("PYB110_VFS_KO=" + nativeDir + "/libhybridmount.so");
        e.add("PYB110_SAFE_MODE=0");
        e.add("PYB110_LOGFILE=" + LOGFILE);
        // The plant's built-in default is 3 attempts in the same boot. A failed
        // attempt has already zeroed SELinux/kptr/hook state, and an immediate
        // retry can panic the kernel (seen 2026-12-20 03:08). Stop after one
        // attempt and require a clean boot before trying again.
        e.add("PYB110_PLANT_ATTEMPTS=1");
        return e.toArray(new String[0]);
    }

    /** Detect a live KernelSU/FinaSU load via Shizuku shell before touching the exploit. */
    private boolean isKernelsuLive() {
        try {
            String script = "if grep -q '^kernelsu .* Live ' /proc/modules 2>/dev/null; "
                    + "then echo YES; "
                    + "elif timeout 3 su -c 'id -u' 2>/dev/null | grep -qx 0; then echo YES; "
                    + "else echo NO; fi";
            Process p = spawn(new String[] { "sh", "-c", script }, SHELL_ENV, "/");
            String out = readAll(p.getInputStream());
            readAll(p.getErrorStream());
            p.waitFor();
            return out.contains("YES");
        } catch (Throwable t) {
            log("root pre-check failed: " + t);
            return false;
        }
    }

    /** Wait for su, restore SELinux to Enforcing (as official post-root does). */
    private void postRoot() {
        try {
            String script = "i=0; while [ $i -lt 20 ]; do "
                    + "out=$(timeout 4 su -c 'echo ROOT_UID=$(id -u); setenforce 1; "
                    + "echo SETENFORCE_RC=$?; echo STATE=$(getenforce)' 2>&1); "
                    + "if echo \"$out\" | grep -q 'ROOT_UID=0' && "
                    + "echo \"$out\" | grep -q 'SETENFORCE_RC=0' && "
                    + "echo \"$out\" | grep -q 'STATE=Enforcing'; then "
                    + "echo \"$out\"; echo POST_ROOT=OK; exit 0; fi; "
                    + "i=$((i+1)); sleep 0.5; done; "
                    + "echo \"$out\"; echo POST_ROOT=FAIL; exit 1";
            int rc = runShellLogged(script);
            log(rc == 0 ? "POST_ROOT=OK selinux=Enforcing" : "POST_ROOT=FAIL rc=" + rc);
        } catch (Throwable t) {
            log("post-root check error: " + t);
        }
    }

    private int runShellLogged(String script) throws Exception {
        Process p = spawn(new String[] { "sh", "-c", script }, SHELL_ENV, "/");
        final Process fp = p;
        Thread errPump = new Thread(new Runnable() {
            @Override public void run() { pump(fp.getErrorStream()); }
        });
        errPump.setDaemon(true);
        errPump.start();
        pump(p.getInputStream());
        int rc = p.waitFor();
        try { errPump.join(2000); } catch (InterruptedException ignored) { }
        return rc;
    }

    private void openManager() {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(MANAGER_PKG);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                log("opened manager " + MANAGER_PKG);
            } else {
                log("manager launch intent unavailable for " + MANAGER_PKG);
            }
        } catch (Throwable t) {
            log("open manager failed: " + t);
        }
    }

    /**
     * The Shizuku 13.x public API does not expose a shell-exec helper; the
     * library uses a private static Shizuku.newProcess(...). We call that same
     * method reflectively so behaviour matches the official SDK exactly.
     */
    private Process spawn(String[] cmd, String[] env, String dir) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod(
                "newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, cmd, env, dir);
    }

    private void pump(InputStream in) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(in));
            String line;
            while ((line = r.readLine()) != null) log(line);
        } catch (Throwable t) {
            log("pump: " + t);
        }
    }

    private String readAll(InputStream in) {
        StringBuilder sb = new StringBuilder();
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(in));
            String line;
            while ((line = r.readLine()) != null) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(line);
            }
        } catch (Throwable t) {
            log("read: " + t);
        }
        return sb.toString();
    }
}

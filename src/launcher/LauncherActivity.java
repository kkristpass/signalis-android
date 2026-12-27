package local.signalisport.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.util.List;

/** The only screen of the launcher: choose the PC game, convert it, play. */
public final class LauncherActivity extends Activity {
    static final String TAG = "SignalisLauncher";
    private static final int PICK = 1;
    private static final String STEAM = "https://store.steampowered.com/app/1262350/";
    private static final String ISSUES = "https://github.com/kkristpass/signalis-android/issues";
    private static final String[] STEPS = {"Checking your game files", "Converting the game", "Final check", "Copying music and sound"};
    /** Rough share of the whole time of each step, for one bar from 0 to 1000. */
    private static final int[] FROM = {0, 100, 850, 900, 1000};

    /** The running work. Static, so it goes on when Android builds the screen anew. */
    private static final class Job implements SignalisConverter.Progress {
        volatile int step, percent;
        volatile boolean stop, finished;
        volatile String error, details;
        @Override public void at(int s, int p) { step = s; percent = p; }
        @Override public boolean cancelled() { return stop; }
    }
    private static Job job;
    private static boolean visible;

    /** For the notification: 0 to 1000 while the work runs, else -1. */
    static int progress() {
        Job j = job;
        if (j == null || j.finished) return -1;
        int s = j.step;
        return FROM[s] + (FROM[s + 1] - FROM[s]) * j.percent / 100;
    }

    /** For the notification after the work, when the player is somewhere else. */
    static String endText() {
        Job j = job;
        return visible || j == null || j.stop ? null : j.error == null ? "The game is ready. Tap to play." : "The game could not be converted. Tap to see why.";
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout page;
    private TextView stepText;
    private ProgressBar bar;
    private final Runnable tick = new Runnable() { @Override public void run() { update(); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout middle = new LinearLayout(this);
        middle.setGravity(Gravity.CENTER);
        middle.addView(page, new LinearLayout.LayoutParams(Math.min(dp(560), getResources().getDisplayMetrics().widthPixels), -2));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(middle);
        setContentView(scroll);
    }

    @Override protected void onResume() { super.onResume(); visible = true; getSystemService(android.app.NotificationManager.class).cancel(2); show(); }
    @Override protected void onPause() { visible = false; handler.removeCallbacks(tick); super.onPause(); }

    @Override public void onBackPressed() {
        if (job != null && !job.finished) moveTaskToBack(true); else super.onBackPressed();
    }

    // ---- screens

    private void show() {
        handler.removeCallbacks(tick);
        if (job != null) { if (job.finished) { Job j = job; if (j.error != null) { failed(j.error, j.details); return; } job = null; } else { working(); return; } }
        boolean ready = false;
        try { ready = installer().ready(banks()); } catch (Exception e) { Log.e(TAG, "state", e); }
        if (ready) readyScreen(); else startScreen();
    }

    private void head() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        page.removeAllViews();
        int p = dp(24);
        page.setPadding(p, dp(40), p, dp(40));
        text("SIGNALIS", 30, Color.WHITE);
        text("Unofficial Android port", 16, 0xFFB0B0B0);
    }

    private void foot() {
        text("SIGNALIS is made by rose-engine. This is a free fan project. It is not made or supported by rose-engine or the publisher, so please do not ask them for help.", 13, 0xFF909090);
        button("SIGNALIS on Steam", false, new Runnable() { @Override public void run() { open(STEAM); } });
        button("Report a problem", false, new Runnable() { @Override public void run() { open(ISSUES); } });
        button("Credits and licences", false, new Runnable() { @Override public void run() { licences(); } });
        text("Made using FMOD Studio by Firelight Technologies Pty Ltd.", 12, 0xFF909090);
    }

    private void licences() {
        StringBuilder s = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("launcher/licences.txt"), "UTF-8"))) {
            for (String l; (l = r.readLine()) != null; ) s.append(l).append('\n');
        } catch (IOException e) { Log.e(TAG, "licences", e); return; }
        message(s.toString());
    }

    private void startScreen() {
        head();
        text("You need your own PC version of the game from Steam. No game files are included in this app.", 16, Color.WHITE);
        text("1. On your PC, open the game folder in Steam: right-click SIGNALIS, Manage, Browse local files.\n\n"
                + "2. Copy the folder SIGNALIS_Data to your phone. Put it inside a new folder, for example Documents/SIGNALIS. Android does not let apps open the Download folder itself.\n\n"
                + "3. Tap the button and choose that folder.\n\n"
                + "Your PC files are only read, never changed. The game needs about 1.1 GB of free space.", 15, 0xFFD0D0D0);
        button("Choose game folder", true, new Runnable() { @Override public void run() { pick(); } });
        foot();
    }

    private void readyScreen() {
        head();
        text("The game is ready.", 16, Color.WHITE);
        button("Play", true, new Runnable() { @Override public void run() { play(); } });
        text("You can now delete the copied PC folder from your phone. Keep the game on your PC: some app updates need the files again.", 14, 0xFFB0B0B0);
        button("Convert again", false, new Runnable() { @Override public void run() { again(); } });
        foot();
    }

    private void working() {
        head();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        stepText = text("", 16, Color.WHITE);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(16);
        page.addView(bar, l);
        text("This takes a few minutes. You can use other apps meanwhile.", 14, 0xFFB0B0B0);
        button("Cancel", false, new Runnable() { @Override public void run() { if (job != null) job.stop = true; } });
        update();
    }

    private void update() {
        Job j = job;
        if (j == null || j.finished) { show(); return; }
        int s = j.step, p = j.percent;
        stepText.setText(j.stop ? "Stopping…" : STEPS[s] + "…  " + p + "%");
        bar.setProgress(FROM[s] + (FROM[s + 1] - FROM[s]) * p / 100);
        handler.postDelayed(tick, 250);
    }

    private void failed(String message, final String details) {
        head();
        text(message, 16, Color.WHITE);
        button("OK", true, new Runnable() { @Override public void run() { job = null; show(); } });
        if (details != null) {
            button("Copy details for a report", false, new Runnable() { @Override public void run() {
                ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("details", details));
            } });
            text(details, 12, 0xFF909090).setTextIsSelectable(true);
        }
    }

    // ---- actions

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try { startActivityForResult(i, PICK); } catch (RuntimeException e) { message("This phone has no file picker."); }
    }

    private void again() {
        new AlertDialog.Builder(this).setMessage("Convert the game again? Your save games are kept. You need the PC folder on your phone.")
                .setPositiveButton("Choose folder", new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) { pick(); } })
                .setNegativeButton("Cancel", null).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null || job != null) return;
        final Uri tree = data.getData();
        final Context app = getApplicationContext();
        final Job j = new Job();
        final Installer in;
        try { in = installer(); } catch (Exception e) { j.error = "The app could not prepare its folders."; j.details = details(app, e); j.finished = true; job = j; show(); return; }
        job = j;
        new Thread("convert") { @Override public void run() { work(app, j, in, tree); } }.start();
        WorkService.begin(this);
        show();
    }

    private static void work(Context app, Job j, Installer in, Uri tree) {
        try {
            GameFolder g = new GameFolder(app, tree);
            if (!g.find()) { j.error = "The PC game was not found in this folder.\n\nChoose the folder SIGNALIS_Data, or the folder that contains it. It must hold the file data.unity3d and the folder StreamingAssets."; return; }
            in.install(g, j, Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors())));
        } catch (InterruptedIOException e) {
            j.error = "Stopped. Nothing was installed.";
        } catch (SignalisConverter.WrongFile e) {
            j.error = "These game files do not fit this app.\n\nOnly the current Steam version for Windows works, without mods. In Steam, update the game or use Verify integrity of game files, then copy the folder again.";
            j.details = details(app, e);
        } catch (Installer.NoSpace e) {
            j.error = "There is not enough free space on your phone. The game " + e.getMessage() + ".";
        } catch (Throwable e) {
            Log.e(TAG, "convert", e);
            j.error = in.obbDir.getUsableSpace() < 64L << 20 ? "There is not enough free space on your phone." : "Something went wrong. Nothing was installed.";
            j.details = details(app, e);
        } finally { j.finished = true; }
    }

    private void play() {
        try {
            boolean written = ProgramFiles.prepare(new ProgramFiles.App() { @Override public java.io.InputStream open(String n) throws IOException { return getAssets().open("bin/Data/" + n); } },
                    Installer.bankList(getAssets().open("launcher/program.txt")), installer().filesDir);
            Log.i(TAG, written ? "program files written" : "program files in place");
        } catch (Exception e) {
            Log.e(TAG, "program files", e);
            failed("The game could not be prepared. Check that your phone has free space, then try again.", details(getApplicationContext(), e));
            return;
        }
        startActivity(new Intent().setClassName(this, "com.unity3d.player.UnityPlayerActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (RuntimeException e) { message(url); }
    }

    private void message(String s) { new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK", null).show(); }

    // ---- helpers

    private Installer installer() throws Exception {
        PackageManager m = getPackageManager();
        int version = m.getPackageInfo(getPackageName(), 0).versionCode;
        String build = m.getApplicationInfo(getPackageName(), PackageManager.GET_META_DATA).metaData.getString("unity.build-id");
        File obb = getObbDir(), files = getExternalFilesDir(null);
        if (obb == null || files == null) throw new IOException("the phone storage is not available");
        String recipe;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("launcher/recipe.id"), "UTF-8"))) { recipe = r.readLine(); }
        return new Installer(getPackageName(), version, build, recipe, obb, files);
    }

    private List<Installer.Bank> banks() throws IOException { return Installer.bankList(getAssets().open("launcher/banks.txt")); }

    /** Technical text for a report. Holds no personal data: no folder names of the player and no account names. */
    private static String details(Context app, Throwable e) {
        String v = "?";
        try { v = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException x) { /* own package */ }
        StringBuilder s = new StringBuilder("App " + v + ", Android " + Build.VERSION.RELEASE + ", " + Build.MANUFACTURER + " " + Build.MODEL + "\n");
        File d = app.getObbDir();
        if (d != null) try { s.append("Free space ").append(new StatFs(d.getPath()).getAvailableBytes() >> 20).append(" MB\n"); } catch (RuntimeException x) { /* folder missing */ }
        for (Throwable t = e; t != null; t = t.getCause()) {
            s.append(t.getClass().getSimpleName());
            if (t instanceof SignalisConverter.WrongFile || t instanceof IllegalStateException) s.append(": ").append(t.getMessage());
            for (int i = 0; i < Math.min(6, t.getStackTrace().length); i++) s.append("\n  ").append(t.getStackTrace()[i]);
            s.append("\n");
        }
        return s.toString();
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(14);
        page.addView(t, l);
        return t;
    }

    private void button(String s, boolean main, final Runnable r) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextSize(16); b.setTextColor(Color.WHITE); b.setMinHeight(dp(52));
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(main ? 0xFFB3261E : 0xFF2A2E33));
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(main ? 20 : 8);
        page.addView(b, l);
        if (main) b.requestFocus();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}

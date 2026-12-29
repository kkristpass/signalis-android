package local.signalisport.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.ApplicationExitInfo;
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
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.List;

/** The only screen of the launcher: choose the PC game, convert it, play. */
public final class LauncherActivity extends Activity {
    static final String TAG = "SignalisLauncher";
    private static final int PICK = 1, SAVE = 2, EXPORT = 3, IMPORT = 4, DRIVER = 5;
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
    /** 0 the normal page, 1 mobile settings, 2 problem report, 3 save games, 4 gamepad buttons, 5 mods. */
    private int sub;
    private String report;
    /** The action that waits for a gamepad button. */
    private ControlSettings.Action waiting;
    private AlertDialog prompt;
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
    @Override protected void onPause() { visible = false; if (prompt != null) prompt.dismiss(); handler.removeCallbacks(tick); super.onPause(); }

    @Override public void onBackPressed() {
        if (sub != 0) { sub = sub == 4 ? 1 : 0; show(); return; }
        if (job != null && !job.finished) moveTaskToBack(true); else super.onBackPressed();
    }

    // ---- screens

    private void show() {
        handler.removeCallbacks(tick);
        if (job != null) { if (job.finished) { Job j = job; if (j.error != null) { failed(j.error, j.details); return; } job = null; } else { working(); return; } }
        if (sub == 1) { settingsScreen(); return; }
        if (sub == 2) { reportScreen(); return; }
        if (sub == 3) { savesScreen(); return; }
        if (sub == 4) { padScreen(); return; }
        if (sub == 5) { modsScreen(); return; }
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
        button("Report a problem", false, new Runnable() { @Override public void run() { go(2); } });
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
        final long crash = lastCrash();
        MobileSettings set = settings();
        DriverFile driver = new DriverFile(getFilesDir());
        if (set.driver && !gameRuns() && (driver.failed() || crash > getPreferences(MODE_PRIVATE).getLong("driver", Long.MAX_VALUE))) {
            set.driver = false; store(set); driver.good();
            text("The game did not run well with your own graphics driver. It is switched off, and the game uses the driver of your phone again.", 15, 0xFFFFB4AB);
        }
        else vulkanCrash(set, crash);
        if (crash > 0 && crash == getPreferences(MODE_PRIVATE).getLong("vulkan", 0)) {
            text("The game crashed inside the Vulkan graphics driver of your phone. It now uses OpenGL ES instead, so just tap Play again. You can change this in the mobile settings.", 15, 0xFFFFD79B);
            if (crash > getPreferences(MODE_PRIVATE).getLong("crash", 0)) button("Make a report", false, new Runnable() { @Override public void run() { getPreferences(MODE_PRIVATE).edit().putLong("crash", crash).apply(); go(2); } });
        }
        else if (crash > getPreferences(MODE_PRIVATE).getLong("crash", 0)) {
            text("The game stopped with an error last time. Please send a report, so it can be fixed. You can also try another graphics driver in the mobile settings.", 15, 0xFFFFB4AB);
            button("Make a report", false, new Runnable() { @Override public void run() { getPreferences(MODE_PRIVATE).edit().putLong("crash", crash).apply(); go(2); } });
        }
        button("Play", true, new Runnable() { @Override public void run() { play(); } });
        button("Mobile settings", false, new Runnable() { @Override public void run() { go(1); } });
        button("Mods", false, new Runnable() { @Override public void run() { go(5); } });
        button("Save games", false, new Runnable() { @Override public void run() { go(3); } });
        text("You can now delete the copied PC folder from your phone. Keep the game on your PC: some app updates need the files again.", 14, 0xFFB0B0B0);
        button("Convert again", false, new Runnable() { @Override public void run() { again(); } });
        foot();
    }

    /** After a crash inside the phone's Vulkan driver the game goes on with OpenGL ES. Who then chooses Vulkan again keeps it. */
    private void vulkanCrash(MobileSettings set, long crash) {
        android.content.SharedPreferences p = getPreferences(MODE_PRIVATE);
        long before = p.getLong("vulkan", 0);
        if (crash == 0 || crash == before || crash == p.getLong("seen", 0) || gameRuns() || set.driver || set.graphics.equals("gles") || before > 0 && set.graphics.equals("vulkan")) return;
        p.edit().putLong("seen", crash).apply(); // each crash is looked at once
        File dir = getExternalFilesDir(null);
        if (dir == null || !GameReport.vulkanDriverCrash(crashLog(), GameReport.head(new File(dir, "game.log"), 4000))) return;
        set.graphics = "gles";
        store(set);
        p.edit().putLong("vulkan", crash).apply();
        Log.i(TAG, "crash in the Vulkan driver, using OpenGL ES");
    }

    /** Android's own notes about crashes of this app. */
    private static String crashLog() {
        try {
            Process p = new ProcessBuilder("logcat", "-d", "-b", "crash", "-v", "time", "-t", "400").redirectErrorStream(true).start();
            try { return GameReport.tail(p.getInputStream()); } finally { p.destroy(); }
        } catch (IOException e) { return null; }
    }

    private void go(int page) { sub = page; report = null; show(); ((ScrollView) this.page.getParent().getParent()).scrollTo(0, 0); }

    // ---- mobile settings

    private MobileSettings settings() {
        File d = getExternalFilesDir(null);
        return new MobileSettings(d == null ? getFilesDir() : d);
    }

    /** Mods are parts of the port that a player switches on. The PC mod files themselves cannot run here. */
    private void modsScreen() {
        head();
        final MobileSettings m = settings();
        text("Mods", 22, Color.WHITE);
        text("They count from the next start of the game. If the game is still open, close it first. Your saves and game files are not changed.", 14, 0xFFB0B0B0);
        choice("Ultrawide", new String[] {"Off", "On"}, m.wide ? 1 : 0,
                "Fills the sides of the screen and shows more of the room. Cutscenes and the inventory stay 16:9. Based on SignalisFix by Lyall.",
                new Pick() { @Override public void at(int i) { m.wide = i == 1; store(m); } });
        choice("Auto aim", new String[] {"Off", "On"}, m.autoAim ? 1 : 0,
                "Tap AIM and Elster turns to the nearest enemy she can see. Push the aim stick towards another enemy to switch. You still fire yourself.",
                new Pick() { @Override public void at(int i) { m.autoAim = i == 1; store(m); } });
        choice("Skip intro", new String[] {"Off", "On"}, m.skipIntro ? 1 : 0,
                "No logos at the start: the game goes straight to the main menu. The very first start is not changed. Idea from SignalisFix by Lyall.",
                new Pick() { @Override public void at(int i) { m.skipIntro = i == 1; store(m); } });
        text("Mods made for the PC version cannot be added here.", 13, 0xFF909090);
        button("Back", true, new Runnable() { @Override public void run() { go(0); } });
    }

    private void settingsScreen() {
        head();
        final MobileSettings m = settings();
        text("Mobile settings", 22, Color.WHITE);
        text("They count from the next start of the game. If the game is still open, close it first.", 14, 0xFFB0B0B0);
        choice("Graphics driver", new String[] {"Automatic", "Vulkan", "OpenGL ES"}, java.util.Arrays.asList(MobileSettings.GRAPHICS).indexOf(m.graphics),
                "Try another one if the game crashes or looks wrong. Automatic takes Vulkan where the phone has it.",
                new Pick() { @Override public void at(int i) { m.graphics = MobileSettings.GRAPHICS[i]; store(m); } });
        if (snapdragon()) driverPart(m);
        choice("Resolution", new String[] {"Full", "1080p", "720p", "360p"}, index(MobileSettings.LINES, m.lines),
                "Lower is faster. The game itself is always drawn in 640 x 360, so it stays sharp. Text on the touch buttons gets coarser.",
                new Pick() { @Override public void at(int i) { m.lines = MobileSettings.LINES[i]; store(m); } });
        choice("Frame rate limit", new String[] {"Off", "60 FPS", "30 FPS"}, index(MobileSettings.LIMITS, m.limit),
                "A limit saves battery and keeps the phone cooler.",
                new Pick() { @Override public void at(int i) { m.limit = MobileSettings.LIMITS[i]; store(m); } });
        choice("Potato mode", new String[] {"Off", "On"}, m.potato ? 1 : 0,
                "For weak phones: no shadows, fog and mirrors. The game looks simpler.",
                new Pick() { @Override public void at(int i) { m.potato = i == 1; store(m); } });
        choice("Show FPS", new String[] {"Off", "On"}, m.fps ? 1 : 0,
                "Frames per second, and the longest frame in milliseconds, at the top of the screen.",
                new Pick() { @Override public void at(int i) { m.fps = i == 1; store(m); } });
        text("Controls", 17, Color.WHITE);
        button("Edit touch buttons", false, new Runnable() { @Override public void run() { startActivity(new Intent(LauncherActivity.this, TouchEditorActivity.class)); } });
        button("Gamepad buttons", false, new Runnable() { @Override public void run() { go(4); } });
        text("To fill the whole screen, use the picture options in the game's own settings.", 14, 0xFFB0B0B0);
        button("Back", true, new Runnable() { @Override public void run() { go(0); } });
    }

    /** Qualcomm phones only: the drivers people offer (Turnip) are made for Adreno graphics. */
    private static boolean snapdragon() { return Build.HARDWARE.toLowerCase(java.util.Locale.ROOT).contains("qcom") || new File("/dev/kgsl-3d0").exists(); }

    private void driverPart(final MobileSettings m) {
        final DriverFile d = new DriverFile(getFilesDir());
        final boolean have = d.library() != null;
        if (have) choice("Your own Vulkan driver (experimental)", new String[] {"Off", "On"}, m.driver ? 1 : 0, "Chosen file: " + d.title() + ". When it is on, the choice above does not count. If the game crashes with it, the app switches it off again. Your saves are safe.",
                new Pick() { @Override public void at(int i) { m.driver = i == 1; if (i == 1) { d.good(); getPreferences(MODE_PRIVATE).edit().putLong("driver", System.currentTimeMillis()).apply(); } store(m); } });
        else {
            text("Your own Vulkan driver (experimental)", 17, Color.WHITE);
            text("For Snapdragon phones: use a Turnip driver, a zip file for Adreno. This is new and not tested on many phones. If the game crashes with it, the app goes back to the driver of your phone. Take drivers only from places you trust, because they run as part of the game.", 13, 0xFF909090);
        }
        button(have ? "Choose another driver file" : "Choose driver file", false, new Runnable() { @Override public void run() { files(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), DRIVER); } });
        if (have) button("Remove the driver", false, new Runnable() { @Override public void run() { if (gameRuns()) { message("The game is still open. Save and close it first."); return; } d.remove(); m.driver = false; store(m); show(); } });
    }

    private void installDriver(Uri u) {
        if (gameRuns()) { message("The game is still open. Save and close it first."); return; }
        try (java.io.InputStream i = getContentResolver().openInputStream(u)) { new DriverFile(getFilesDir()).install(i, Build.VERSION.SDK_INT); }
        catch (DriverFile.Wrong e) { message("This file cannot be used: " + e.getMessage() + ". It must be a zip file with a Turnip driver for Adreno."); return; }
        catch (Exception e) { Log.e(TAG, "driver", e); message("The file could not be read."); return; }
        show();
        message("The driver is ready. Switch it on in this list.");
    }

    // ---- gamepad buttons

    private void padScreen() {
        head();
        final File dir = getExternalFilesDir(null);
        final ControlSettings c = new ControlSettings(dir);
        final int layout = ControlSettings.layout(dir);
        text("Gamepad buttons", 22, Color.WHITE);
        text("Tap an action, then press the button you want on your gamepad. This changes the buttons while you play. Menus keep the normal buttons. Names are those of an Xbox gamepad.", 14, 0xFFB0B0B0);
        for (final ControlSettings.Action a : ControlSettings.ACTIONS) {
            String also = c.alsoOn(a, layout);
            boolean own = c.pad.containsKey(a.id);
            button(a.name + ":  " + c.shown(a, layout) + (own ? "  (yours)" : "") + (also.isEmpty() ? "" : "\nAlso on this button: " + also), false, new Runnable() { @Override public void run() { ask(a); } });
        }
        if (!c.pad.isEmpty()) button("Reset all gamepad buttons", false, new Runnable() { @Override public void run() { c.pad.clear(); keep(c); } });
        button("Back", true, new Runnable() { @Override public void run() { go(1); } });
    }

    private void keep(ControlSettings c) {
        try { c.save(); } catch (IOException e) { Log.e(TAG, "controls", e); message("The buttons could not be saved. Check that your phone has free space."); }
        show();
    }

    private void ask(final ControlSettings.Action a) {
        waiting = a;
        prompt = new AlertDialog.Builder(this).setTitle(a.name).setMessage("Press the button on your gamepad now.")
                .setNeutralButton("Normal button", new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) { ControlSettings c = new ControlSettings(getExternalFilesDir(null)); c.pad.remove(a.id); keep(c); } })
                .setNegativeButton("Cancel", null).create();
        prompt.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() { @Override public void onDismiss(android.content.DialogInterface d) { waiting = null; prompt = null; } });
        // the window of the question gets the gamepad, not this page
        prompt.setOnKeyListener(new android.content.DialogInterface.OnKeyListener() { @Override public boolean onKey(android.content.DialogInterface d, int code, android.view.KeyEvent e) {
            int b = PadButtons.key(code);
            if (b < 0) return false;
            // Android makes "cross" presses out of the left stick: those are marked as fallback and do not count
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && (e.getFlags() & android.view.KeyEvent.FLAG_FALLBACK) == 0) pressed(b);
            return true;
        } });
        prompt.show();
        prompt.getWindow().getDecorView().setOnGenericMotionListener(new View.OnGenericMotionListener() { @Override public boolean onGenericMotion(View v, android.view.MotionEvent e) {
            int b = PadButtons.motion(e);
            if (b >= 0) pressed(b);
            return e.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK);
        } });
    }

    private void pressed(int button) {
        ControlSettings.Action a = waiting;
        if (a == null) return;
        waiting = null;
        ControlSettings c = new ControlSettings(getExternalFilesDir(null));
        c.pad.put(a.id, button);
        if (prompt != null) prompt.dismiss();
        keep(c);
    }

    private interface Pick { void at(int i); }

    private static int index(int[] list, int v) { for (int i = 0; i < list.length; i++) if (list[i] == v) return i; return 0; }

    private void store(MobileSettings m) {
        try { m.save(); } catch (IOException e) { Log.e(TAG, "settings", e); message("The settings could not be saved. Check that your phone has free space."); }
    }

    private void choice(String title, final String[] names, int now, String help, final Pick pick) {
        text(title, 17, Color.WHITE);
        LinearLayout row = new LinearLayout(this);
        final Button[] all = new Button[names.length];
        for (int i = 0; i < names.length; i++) {
            final int at = i;
            Button b = all[i] = new Button(this);
            b.setText(names[i]); b.setAllCaps(false); b.setTextSize(14); b.setTextColor(Color.WHITE); b.setMinHeight(dp(48)); b.setPadding(0, 0, 0, 0);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { mark(all, names, at); pick.at(at); } });
            row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        }
        mark(all, names, now);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(4);
        page.addView(row, l);
        text(help, 13, 0xFF909090);
    }

    private static void mark(Button[] all, String[] names, int on) {
        for (int i = 0; i < all.length; i++) {
            all[i].setBackgroundTintList(android.content.res.ColorStateList.valueOf(i == on ? 0xFFB3261E : 0xFF2A2E33));
            all[i].setSelected(i == on);
            all[i].setContentDescription(names[i] + (i == on ? ", chosen" : ""));
        }
    }

    // ---- save games

    private void savesScreen() {
        head();
        final SaveFiles s = new SaveFiles(getExternalFilesDir(null));
        text("Save games", 22, Color.WHITE);
        text("Export puts all your saves into one file, as a backup or for another phone. Uninstalling the app deletes the saves in it, but not an exported file.", 15, 0xFFD0D0D0);
        if (s.any()) button("Export saves", true, new Runnable() { @Override public void run() {
            files(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").putExtra(Intent.EXTRA_TITLE, "signalis-saves-" + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date()) + ".zip"), EXPORT);
        } });
        else text("There are no saved games on this phone yet.", 15, 0xFFB0B0B0);
        text("Import takes such a file. It also takes saves of the PC version: zip the folder save, which is inside SIGNALIS_Data.", 15, 0xFFD0D0D0);
        button("Import saves", !s.any(), new Runnable() { @Override public void run() {
            if (gameRuns()) { message("The game is still open. Save and close it first."); return; }
            if (!s.any()) { pickSaves(); return; }
            ask("The import replaces all saves in the app. The saves you have now are kept and can be brought back here, until the next import.", "Choose file", new Runnable() { @Override public void run() { pickSaves(); } });
        } });
        if (s.canUndo()) button("Undo the last import", false, new Runnable() { @Override public void run() {
            if (gameRuns()) { message("The game is still open. Save and close it first."); return; }
            ask("Bring back the saves from before the last import?", "Bring back", new Runnable() { @Override public void run() {
                try { s.undo(); show(); message("Your saves from before are back."); } catch (IOException e) { Log.e(TAG, "undo", e); message("This did not work. Your saves were not changed."); }
            } });
        } });
        button("Back", false, new Runnable() { @Override public void run() { go(0); } });
    }

    private void pickSaves() { files(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), IMPORT); }

    private void files(Intent i, int request) {
        try { startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), request); } catch (RuntimeException e) { message("This phone has no file picker."); }
    }

    private void ask(String s, String yes, final Runnable r) {
        new AlertDialog.Builder(this).setMessage(s).setPositiveButton(yes, new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) { r.run(); } }).setNegativeButton("Cancel", null).show();
    }

    /** The game keeps its saves in memory and would write over imported ones. */
    private boolean gameRuns() {
        List<ActivityManager.RunningAppProcessInfo> l = getSystemService(ActivityManager.class).getRunningAppProcesses();
        if (l != null) for (ActivityManager.RunningAppProcessInfo p : l) if (p.processName.equals(getPackageName())) return true;
        return false;
    }

    private void exportSaves(Uri u) {
        try (OutputStream o = getContentResolver().openOutputStream(u)) { new SaveFiles(getExternalFilesDir(null)).export(o); }
        catch (Exception e) { Log.e(TAG, "export", e); message("The saves could not be exported there. Try another folder."); return; }
        message("Your saves are exported.");
    }

    private void importSaves(Uri u) {
        if (gameRuns()) { message("The game is still open. Save and close it first."); return; }
        int n;
        try (java.io.InputStream i = getContentResolver().openInputStream(u)) { n = new SaveFiles(getExternalFilesDir(null)).read(i); }
        catch (SaveFiles.NotASave e) { message("There are no SIGNALIS saves in this file. Choose a file exported by this app, or a zip of the folder save of the PC version. Nothing was changed."); return; }
        catch (Exception e) { Log.e(TAG, "import", e); message("The file could not be read. Your saves were not changed."); return; }
        show();
        message(n == 1 ? "1 saved game is imported." : n + " saved games are imported.");
    }

    // ---- problem report

    private void reportScreen() {
        head();
        text("Report a problem", 22, Color.WHITE);
        text("1. Save the report file. It holds your phone model, the settings, and the technical log of the last two starts. It holds no save games. Nothing is sent by itself.\n\n"
                + "2. Open the bug form on GitHub. Phone, Android and app version are filled in already.\n\n"
                + "3. Say what happened, and attach the report file in the last field.", 15, 0xFFD0D0D0);
        text("Make the report soon after the problem, before you restart the phone.", 14, 0xFFB0B0B0);
        button("1. Save report file", true, new Runnable() { @Override public void run() { withReport(0); } });
        button("2. Open bug form", false, new Runnable() { @Override public void run() { open(form()); } });
        button("Share the report instead", false, new Runnable() { @Override public void run() { withReport(1); } });
        button("Look at the report", false, new Runnable() { @Override public void run() { withReport(2); } });
        button("All known problems", false, new Runnable() { @Override public void run() { open(ISSUES); } });
        button("Back", false, new Runnable() { @Override public void run() { go(0); } });
    }

    private String form() {
        return ISSUES + "/new?template=bug_report.yml&phone=" + Uri.encode(Build.MANUFACTURER + " " + Build.MODEL) + "&android=" + Uri.encode(Build.VERSION.RELEASE) + "&version=" + Uri.encode(appVersion(this));
    }

    /** Collects the report away from the screen's thread, then 0 saves, 1 shares, 2 shows it. */
    private void withReport(final int what) {
        final Context app = getApplicationContext();
        new Thread("report") { @Override public void run() {
            String s;
            try { s = makeReport(app); } catch (Throwable e) { Log.e(TAG, "report", e); s = "The report could not be made.\n" + details(app, e); }
            final String text = s;
            handler.post(new Runnable() { @Override public void run() { if (!isFinishing() && !isDestroyed()) use(text, what); } });
        } }.start();
    }

    private void use(String text, int what) {
        report = text;
        try {
            if (what == 0) {
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE, GameReport.NAME), SAVE);
            } else if (what == 1) {
                try (FileOutputStream o = new FileOutputStream(ReportProvider.file(this))) { o.write(text.getBytes("UTF-8")); }
                Uri u = ReportProvider.uri(this);
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri(GameReport.NAME, u));
                startActivity(Intent.createChooser(i, "Share the report"));
            } else {
                message(text.length() > 60000 ? text.substring(0, 60000) + "\n(shortened here)" : text);
            }
        } catch (Exception e) { Log.e(TAG, "report", e); message("This did not work on your phone. Try one of the other buttons."); }
    }

    private void saveReport(Uri u) {
        try (OutputStream o = getContentResolver().openOutputStream(u)) {
            o.write((report != null ? report : makeReport(this)).getBytes("UTF-8"));
            message("The report is saved. Now open the bug form and attach the file in its last field.");
        } catch (Exception e) { Log.e(TAG, "report", e); message("The report could not be saved there. Try another folder."); }
    }

    private static String makeReport(Context app) throws Exception {
        StringBuilder s = new StringBuilder("App " + appVersion(app) + ", Android " + Build.VERSION.RELEASE + " (" + Build.VERSION.SDK_INT + ")\n" + Build.MANUFACTURER + " " + Build.MODEL + ", " + Build.HARDWARE + ", " + Build.BOARD + "\n");
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        app.getSystemService(ActivityManager.class).getMemoryInfo(m);
        s.append("Memory ").append(m.totalMem >> 20).append(" MB, free ").append(m.availMem >> 20).append(" MB\n");
        File dir = app.getExternalFilesDir(null);
        if (dir != null) s.append("Free space ").append(dir.getUsableSpace() >> 20).append(" MB\n");
        String driver = new DriverFile(app.getFilesDir()).title();
        if (driver != null) s.append("Own driver: ").append(driver).append("\n");
        GameReport r = new GameReport().part("SIGNALIS port", s.toString()).part("How the game ended", exits(app));
        if (dir != null) r.files(dir);
        // Android lets an app read only its own lines here
        Process p = new ProcessBuilder("logcat", "-d", "-v", "time", "-t", "4000").redirectErrorStream(true).start();
        try { r.part("System log of this app", GameReport.tail(p.getInputStream())); } finally { p.destroy(); }
        return r.toString();
    }

    private static List<ApplicationExitInfo> exitList(Context c) {
        try { return c.getSystemService(ActivityManager.class).getHistoricalProcessExitReasons(null, 0, 12); } catch (RuntimeException e) { return new java.util.ArrayList<>(); }
    }

    private static String exits(Context c) {
        if (Build.VERSION.SDK_INT < 30) return "not known before Android 11";
        StringBuilder s = new StringBuilder();
        for (ApplicationExitInfo e : exitList(c)) {
            if (e.getProcessName().endsWith(":launcher")) continue;
            s.append(new java.util.Date(e.getTimestamp())).append(": reason ").append(e.getReason()).append(", status ").append(e.getStatus()).append(", memory ").append(e.getPss() >> 10).append(" MB, ").append(e.getDescription()).append('\n');
        }
        return s.toString();
    }

    /** Time of the newest end of the game if that was a crash or a freeze, else 0. */
    private long lastCrash() {
        if (Build.VERSION.SDK_INT < 30) return 0;
        for (ApplicationExitInfo e : exitList(this)) {
            if (e.getProcessName().endsWith(":launcher")) continue;
            int r = e.getReason();
            return r == ApplicationExitInfo.REASON_CRASH || r == ApplicationExitInfo.REASON_CRASH_NATIVE || r == ApplicationExitInfo.REASON_ANR || r == ApplicationExitInfo.REASON_LOW_MEMORY && e.getImportance() <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE ? e.getTimestamp() : 0;
        }
        return 0;
    }

    private static String appVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return "?"; }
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
        if (request == SAVE) { if (result == RESULT_OK && data != null && data.getData() != null) saveReport(data.getData()); return; }
        if (request == DRIVER) { if (result == RESULT_OK && data != null && data.getData() != null) installDriver(data.getData()); return; }
        if (request == EXPORT || request == IMPORT) { if (result == RESULT_OK && data != null && data.getData() != null) { if (request == EXPORT) exportSaves(data.getData()); else importSaves(data.getData()); } return; }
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
        MobileSettings set = settings();
        DriverFile driver = new DriverFile(getFilesDir());
        // after a crash the next start looks for the shader that the graphics driver cannot take
        long crash = lastCrash();
        boolean check = crash > 0 && crash != getPreferences(MODE_PRIVATE).getLong("vulkan", 0);
        File dir = getExternalFilesDir(null);
        if (dir != null) GameReport.keepCheck(dir);
        if (check != set.check) { set.check = check; store(set); }
        boolean own = set.driver && (driver.library() != null || (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0);
        if (own) try { driver.begin(); } catch (IOException e) { own = false; }
        Intent game = new Intent().setClassName(this, own ? "local.signalisport.launcher.GameActivity" : "com.unity3d.player.UnityPlayerActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        String arguments = set.unityArguments();
        if (arguments != null) game.putExtra("unity", arguments);
        startActivity(game);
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
        StringBuilder s = new StringBuilder("App " + appVersion(app) + ", Android " + Build.VERSION.RELEASE + ", " + Build.MANUFACTURER + " " + Build.MODEL + "\n");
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

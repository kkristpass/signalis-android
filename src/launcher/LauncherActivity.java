package local.signalisport.launcher;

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
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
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
public final class LauncherActivity extends PageActivity {
    static final String TAG = "SignalisLauncher";
    private static final int PICK = 1, SAVE = 2, EXPORT = 3, IMPORT = 4, DRIVER = 5, TROPHIES = 6;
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
    private TextView stepText;
    /** 0 the normal page, 1 mobile settings, 2 problem report, 3 save games, 4 gamepad buttons, 5 mods, 6 achievements, 7 Steam sign-in. */
    private int sub;
    private String report;
    /** The action that waits for a gamepad button. */
    private ControlSettings.Action waiting;
    private AlertDialog prompt;
    private ProgressBar bar;
    private final Runnable tick = new Runnable() { @Override public void run() { update(); } };

    @Override protected void onResume() { super.onResume(); visible = true; getSystemService(android.app.NotificationManager.class).cancel(2); show(); sendAchievements(false); }
    @Override protected void onPause() { visible = false; if (prompt != null) prompt.dismiss(); handler.removeCallbacks(tick); super.onPause(); }

    @Override public void onBackPressed() {
        if (sub != 0) { leave(); return; }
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
        if (sub == 6) { steamScreen(); return; }
        if (sub == 7) { signInScreen(); return; }
        boolean ready = false;
        try { ready = installer().ready(banks()); } catch (Exception e) { Log.e(TAG, "state", e); }
        if (ready) readyScreen(); else startScreen();
    }

    private void head() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_SECURE);
        clear();
        TextView t = text("SIGNALIS", 34, Color.WHITE);
        t.setLetterSpacing(.22f);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-light", 0));
        View line = new View(this);
        line.setBackgroundColor(RED);
        line.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(3)));
        add(line, 6);
        text("Unofficial Android port", 14, DIM);
    }

    /** A page behind the first one. */
    private void head(String name, String help) {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_SECURE);
        title(name, help, new Runnable() { @Override public void run() { leave(); } });
    }

    /** One step back. */
    private void leave() {
        if (sub == 7 && wait != null) { wait.stop = true; wait = null; }
        go(sub == 4 ? 1 : sub == 7 ? 6 : 0);
    }

    private void foot() {
        section("More");
        card();
        row("Report a problem", null, new Runnable() { @Override public void run() { go(2); } });
        row("SIGNALIS on Steam", null, new Runnable() { @Override public void run() { open(STEAM); } });
        row("Credits and licences", null, new Runnable() { @Override public void run() { licences(); } });
        close();
        text("SIGNALIS is made by rose-engine. This is a free fan project, not made or supported by rose-engine or the publisher. Please do not ask them for help.\n\nMade using FMOD Studio by Firelight Technologies Pty Ltd.", 12, DIM);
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
        text("Play your own PC copy of the game on this phone. No game files are included in this app: you need SIGNALIS from Steam.", 16, WHITE);
        card();
        heading("1.  Find the game on your PC", "In Steam, right-click SIGNALIS, then Manage and Browse local files.");
        heading("2.  Copy SIGNALIS_Data to this phone", "Put it into a new folder, for example Documents/SIGNALIS. Android does not let apps open the Download folder itself.");
        heading("3.  Choose that folder here", "Your PC files are only read, never changed. The game needs about 1.1 GB of free space.");
        button("Choose game folder", true, new Runnable() { @Override public void run() { pick(); } });
        close();
        foot();
    }

    private void readyScreen() {
        head();
        final long crash = lastCrash();
        MobileSettings set = settings();
        DriverFile driver = new DriverFile(getFilesDir());
        if (set.driver && !gameRuns() && (driver.failed() || crash > getPreferences(MODE_PRIVATE).getLong("driver", Long.MAX_VALUE))) {
            set.driver = false; store(set); driver.good();
            notice("The game did not run well with your own graphics driver. It is switched off, and the game uses the driver of your phone again.", WARN);
        }
        else vulkanCrash(set, crash);
        if (crash > 0 && crash == getPreferences(MODE_PRIVATE).getLong("vulkan", 0)) {
            notice("The game crashed inside the Vulkan graphics driver of your phone. It now uses OpenGL ES instead, so just tap Play again. You can change this in the settings.", GOLD);
            if (crash > getPreferences(MODE_PRIVATE).getLong("crash", 0)) button("Make a report", false, new Runnable() { @Override public void run() { getPreferences(MODE_PRIVATE).edit().putLong("crash", crash).apply(); go(2); } });
        }
        else if (crash > getPreferences(MODE_PRIVATE).getLong("crash", 0)) {
            notice("The game stopped with an error last time. Please send a report, so it can be fixed. You can also try another graphics driver in the settings.", WARN);
            button("Make a report", false, new Runnable() { @Override public void run() { getPreferences(MODE_PRIVATE).edit().putLong("crash", crash).apply(); go(2); } });
        }
        button("Play", true, new Runnable() { @Override public void run() { play(); } });
        SteamAccount steam = new SteamAccount(this);
        int saves = SaveFiles.games(new File(getExternalFilesDir(null), "save"));
        tiles(new String[] {"i_settings", "i_mods", "i_trophy", "i_save"}, new String[] {"Settings", "Mods", "Achievements", "Save games"},
                new String[] {"Picture and controls", "Ultrawide, auto aim", steam.have().size() + " of " + Achievements.COUNT, saves == 1 ? "1 saved game" : saves + " saved games"},
                new Runnable[] {new Runnable() { @Override public void run() { go(1); } }, new Runnable() { @Override public void run() { go(5); } }, new Runnable() { @Override public void run() { go(6); } }, new Runnable() { @Override public void run() { go(3); } }});
        card();
        heading("Game files", "The game is converted and ready. You can delete the copied PC folder from this phone. Keep the game on your PC: some app updates need the files again.");
        row("Convert again", null, new Runnable() { @Override public void run() { again(); } });
        close();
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

    private void go(int page) { sub = page; report = null; show(); scroll.scrollTo(0, 0); }

    // ---- mobile settings

    private MobileSettings settings() {
        File d = getExternalFilesDir(null);
        return new MobileSettings(d == null ? getFilesDir() : d);
    }

    /** Mods are parts of the port that a player switches on. The PC mod files themselves cannot run here. */
    private void modsScreen() {
        head("Mods", "Changes to the game that you can switch on. Your saves and game files are not changed. Mods made for the PC version cannot be added here.");
        final MobileSettings m = settings();
        text(NEXT, 14, GREY);
        choice("Ultrawide", new String[] {"Off", "On"}, m.wide ? 1 : 0,
                "Fills the sides of the screen and shows more of the room. Cutscenes and the inventory stay 16:9. Based on SignalisFix by Lyall.",
                new Pick() { @Override public void at(int i) { m.wide = i == 1; store(m); } });
        int view = 0;
        for (int i = 0; i < MobileSettings.VIEWS.length; i++) if (MobileSettings.VIEWS[i].equals(m.view)) view = i;
        choice("Camera", new String[] {"Normal", "First person", "Shoulder"}, view,
                "Experimental. See the rooms through Elster's eyes, or over her shoulder. Left side or left stick: walk where you look. Right side or right stick: look around. She aims where you look, and Auto aim helps. On a gamepad, run + stick back turns around quickly. The game was made for the view from above: rooms have no ceiling, and some things may look odd. Cutscenes and puzzles stay as they are. Idea from the Camera Perspective Change Mod by Cristiferbeast, code by this port.",
                new Pick() { @Override public void at(int i) { m.view = MobileSettings.VIEWS[i]; store(m); if (visible) show(); } });
        if (view > 0) {
            slider("Look sensitivity", MobileSettings.SLOWEST, MobileSettings.FASTEST, MobileSettings.STEP, m.viewSpeed, "%",
                    "How fast you look around with the camera above. 100% is normal. To turn up and down around, use the option in the game that inverts the Y axis in first person.",
                    new Pick() { @Override public void at(int i) { m.viewSpeed = i; store(m); } });
        }
        choice("Auto aim", new String[] {"Off", "On"}, m.autoAim ? 1 : 0,
                "Tap AIM and Elster turns to the nearest enemy she can see. Push the aim stick towards another enemy to switch. You still fire yourself.",
                new Pick() { @Override public void at(int i) { m.autoAim = i == 1; store(m); } });
        choice("Skip intro", new String[] {"Off", "On"}, m.skipIntro ? 1 : 0,
                "No logos at the start: the game goes straight to the main menu. The very first start is not changed. Idea from SignalisFix by Lyall.",
                new Pick() { @Override public void at(int i) { m.skipIntro = i == 1; store(m); } });
    }

    private void settingsScreen() {
        head("Settings", "These are the settings of the phone version. To change the picture shape, brightness, sound and language, use the options in the game itself.");
        final MobileSettings m = settings();
        text(NEXT, 14, GREY);
        section("Picture");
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
        section("Controls");
        card();
        row("Touch buttons", "Move, resize, hide", new Runnable() { @Override public void run() { startActivity(new Intent(LauncherActivity.this, TouchEditorActivity.class)); } });
        row("Gamepad buttons", null, new Runnable() { @Override public void run() { go(4); } });
        close();
    }

    /** Qualcomm phones only: the drivers people offer (Turnip) are made for Adreno graphics. */
    private static boolean snapdragon() { return Build.HARDWARE.toLowerCase(java.util.Locale.ROOT).contains("qcom") || new File("/dev/kgsl-3d0").exists(); }

    private void driverPart(final MobileSettings m) {
        final DriverFile d = new DriverFile(getFilesDir());
        final boolean have = d.library() != null;
        if (have) choice("Your own Vulkan driver", new String[] {"Off", "On"}, m.driver ? 1 : 0, "Experimental. Chosen file: " + d.title() + ". When it is on, the choice above does not count. If the game crashes with it, the app switches it off again. Your saves are safe.",
                new Pick() { @Override public void at(int i) { m.driver = i == 1; if (i == 1) { d.good(); getPreferences(MODE_PRIVATE).edit().putLong("driver", System.currentTimeMillis()).apply(); } store(m); } });
        card();
        if (!have) heading("Your own Vulkan driver", "Experimental, for Snapdragon phones: use a Turnip driver, a zip file for Adreno. This is new and not tested on many phones. If the game crashes with it, the app goes back to the driver of your phone. Take drivers only from places you trust, because they run as part of the game.");
        row(have ? "Choose another driver file" : "Choose driver file", null, new Runnable() { @Override public void run() { files(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), DRIVER); } });
        if (have) row("Remove the driver", null, new Runnable() { @Override public void run() { if (gameRuns()) { message("The game is still open. Save and close it first."); return; } d.remove(); m.driver = false; store(m); show(); } });
        close();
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
        head("Gamepad buttons", "Tap an action, then press the button you want on your gamepad. This changes the buttons while you play. Menus keep the normal buttons. Names are those of an Xbox gamepad.");
        final File dir = getExternalFilesDir(null);
        final ControlSettings c = new ControlSettings(dir);
        final int layout = ControlSettings.layout(dir);
        card();
        for (final ControlSettings.Action a : ControlSettings.ACTIONS) {
            String also = c.alsoOn(a, layout);
            row(a.name, c.shown(a, layout) + (c.pad.containsKey(a.id) ? "  (yours)" : "") + (also.isEmpty() ? "" : "\nalso " + also), new Runnable() { @Override public void run() { ask(a); } });
        }
        close();
        if (!c.pad.isEmpty()) button("Reset all gamepad buttons", false, new Runnable() { @Override public void run() { c.pad.clear(); keep(c); } });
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

    private static final String NEXT = "Changes count from the next start of the game. If the game is still open, close it first.";

    private static int index(int[] list, int v) { for (int i = 0; i < list.length; i++) if (list[i] == v) return i; return 0; }

    private void store(MobileSettings m) {
        try { m.save(); } catch (IOException e) { Log.e(TAG, "settings", e); message("The settings could not be saved. Check that your phone has free space."); }
    }

    // ---- achievements

    private static final String STEAM_APP = "com.valvesoftware.android.steam.community";
    /** Pictures the player has looked at although the achievement is still open. */
    private static final java.util.Set<String> REVEALED = new java.util.HashSet<>();
    private static boolean loading, sending;
    private static String steamNews;

    private void steamScreen() {
        head("Achievements", "The game notes them in your saves on this phone. Names and pictures come from Steam and are loaded once, so this page needs internet the first time. Tap one you do not have yet to look at it.");
        final SteamAccount a = new SteamAccount(this);
        java.util.Set<String> here = a.noted(), there = a.onSteam(), have = a.have();
        boolean in = a.signedIn();
        card();
        text(have.size() + " of " + Achievements.COUNT, 26, WHITE);
        ProgressBar all = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        all.setMax(Achievements.COUNT);
        all.setProgress(have.size());
        add(all, 4);
        if (in) text(a.asked() ? "On Steam: " + there.size() : "Signed in to Steam", 14, GREY);
        close();
        if (steamNews != null) notice(steamNews, GOLD);
        if (a.memory.getBoolean("gone", false) && !in) notice("Your Steam sign-in has ended. Please sign in again.", WARN);

        TrophyInfo info = new TrophyInfo(getFilesDir());
        java.util.Map<String, TrophyInfo.One> names = info.all();
        if (!info.complete()) load(info);
        card();
        int i = 0;
        for (final String id : Achievements.ON_STEAM.values()) {
            String own = Achievements.WORDS[i++];
            TrophyInfo.One o = names.get(id);
            boolean done = have.contains(id), open = REVEALED.contains(id);
            android.graphics.Bitmap b = o == null ? null : android.graphics.BitmapFactory.decodeFile(info.picture(o).getPath());
            trophy(o == null ? own : o.name, o == null ? "" : done || open ? o.about : "Tap to reveal", in && a.asked() && done && !there.contains(id) ? "Not on Steam yet" : null, b, done, open,
                    done || o == null ? null : new Runnable() { @Override public void run() { if (!REVEALED.remove(id)) REVEALED.add(id); show(); } });
        }
        close();

        section("Steam");
        card();
        if (in) {
            String name = a.name();
            heading(name == null ? "Signed in" : "Signed in as " + name, "New achievements go to Steam by themselves: about every ten minutes while you play, and when you open this app. This needs internet.");
            button(sending ? "Asking Steam…" : "Send now", !sending, new Runnable() { @Override public void run() { sendAchievements(true); show(); } });
            row("Authorized devices on Steam", null, new Runnable() { @Override public void run() { open("https://store.steampowered.com/account/authorizeddevices"); } });
            row("Sign out", null, new Runnable() { @Override public void run() { ask("Sign out? Achievements then stay on this phone only, until you sign in again. What is on Steam stays there.\n\nThe app deletes its Steam key. To make the key useless at Steam too, remove \"" + SteamAccount.device() + "\" from your authorized devices on Steam.", "Sign out", new Runnable() { @Override public void run() { a.signOut(); steamNews = null; show(); } }); } });
            choice("Count play time", new String[] {"Off", "On"}, a.counts() ? 1 : 0, "Steam counts the time while the game is on the screen and you have internet. It is added to your hours of SIGNALIS, which others may see on your profile. Time without internet is not added later. If you play something on your PC at the same time, that game is not interrupted, and the phone does not count. While you play, Android may show a small silent notification: without it Android would cut the connection.",
                    new Pick() { @Override public void at(int i) { a.counts(i == 1); } });
        } else {
            heading("Unlock them on Steam", "Sign in, and the achievements you earn on this phone unlock on your Steam account by themselves. Steam can also count your play time. You can also do nothing: the list above works without a sign-in.");
            button("Sign in to Steam", true, new Runnable() { @Override public void run() { steamNews = null; go(7); } });
        }
        card();
        heading("With your PC instead", "No sign-in here. Export a small file, copy it to your PC and start the PC game once. The steps are in the file.");
        if (here.isEmpty()) text("There is nothing to export yet.", 14, GREY);
        else button("Export for the PC", false, new Runnable() { @Override public void run() { files(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").putExtra(Intent.EXTRA_TITLE, "signalis-achievements.zip"), TROPHIES); } });
        close();
    }

    /** Names and pictures. Without internet the page shows our own words, and tries again when it is opened next time. */
    private void load(final TrophyInfo info) {
        if (loading) return;
        loading = true;
        new Thread("trophies") { @Override public void run() {
            boolean ok = false;
            try { info.fetch(); ok = true; } catch (Exception e) { Log.w(TAG, "names and pictures: " + e.getClass().getSimpleName()); }
            final boolean good = ok;
            handler.post(new Runnable() { @Override public void run() { loading = false; if (good && visible && sub == 6) show(); } });
        } }.start();
    }

    private void exportTrophies(Uri u) {
        try (OutputStream o = getContentResolver().openOutputStream(u)) { Achievements.export(new SteamAccount(this).noted(), o); }
        catch (Exception e) { Log.e(TAG, "achievements", e); message("The file could not be saved there. Try another folder."); return; }
        message("Saved. Copy signalis-achievements.zip to your PC, open it, and follow the steps in READ ME FIRST.");
    }

    // ---- Steam sign-in

    /** The sign-in that waits for the player's yes. Static, so it goes on while the Steam app is in front. */
    private static final class Wait {
        String account;
        char[] password;
        volatile SteamLink.SignIn begun;
        volatile String code, error;
        volatile boolean wrongCode, stop, finished;
        void wipe() { char[] p = password; password = null; if (p != null) java.util.Arrays.fill(p, ' '); }
        String state() { SteamLink.SignIn s = begun; return finished + "|" + (s == null ? "" : s.url) + "|" + (s != null) + "|" + wrongCode + "|" + (code != null); }
    }
    private static Wait wait;
    private static String accountTyped = "";

    private void signInScreen() {
        head("Steam sign-in", "Steam gives this app a key for your account. The key is kept encrypted on this phone, goes only to Steam, and is used only for the achievements and the play time of SIGNALIS. You can take it back at any time in your authorized devices on Steam.");
        if (steamNews != null) notice(steamNews, WARN);
        if (wait != null) { waitScreen(wait); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); // no pictures of the password
        card();
        heading("With your password", "The easy way when you have only this phone. The password is encrypted with Steam's own key, goes only to Steam, and is not kept. After that you confirm in the Steam app, or type the code of Steam Guard.");
        final android.widget.EditText name = field("Steam account name", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        name.setText(accountTyped);
        final android.widget.EditText pass = field("Password", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        button("Sign in", true, new Runnable() { @Override public void run() {
            accountTyped = name.getText().toString().trim();
            int n = pass.length();
            if (accountTyped.isEmpty() || n == 0) { message("Type your Steam account name and your password."); return; }
            char[] p = new char[n];
            pass.getText().getChars(0, n, p, 0);
            pass.setText("");
            signIn(accountTyped, p);
        } });
        name.clearFocus();
        text("This app is unofficial and not made or checked by Valve. Sign in only if you trust it. The code is open on GitHub.", 13, DIM);
        card();
        heading("With a QR code", "Without a password. You need the Steam app on another phone: it must scan the code with its camera. For safety, Steam does not take the code from another app on the same phone.");
        button("Show QR code", false, new Runnable() { @Override public void run() { signIn(null, null); } });
        close();
    }

    private void waitScreen(final Wait w) {
        final SteamLink.SignIn s = w.begun;
        final String state = w.state();
        card();
        if (s == null) text("Asking Steam…", 17, WHITE);
        else if (w.account == null) {
            text("Scan this code with the Steam app on your other phone: open Steam Guard there, then Scan a QR code.", 16, WHITE);
            android.widget.ImageView v = new android.widget.ImageView(this);
            v.setImageBitmap(picture(QrCode.make(s.url)));
            v.setContentDescription("QR code for the Steam app");
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(250), dp(250));
            l.gravity = android.view.Gravity.CENTER_HORIZONTAL;
            v.setLayoutParams(l);
            add(v, 16);
        } else {
            boolean app = s.ways.contains(4), code = s.ways.contains(3), mail = s.ways.contains(2);
            if (app) {
                text("Now confirm the sign-in in the Steam app, then come back here.", 16, WHITE);
                button("Open the Steam app", true, new Runnable() { @Override public void run() { steamApp(); } });
            }
            else if (s.ways.contains(5)) text("Steam has sent you an e-mail. Press the link in it, then come back here.", 16, WHITE);
            else if (!code && !mail) text("Signing in…", 16, WHITE);
            if (code || mail) {
                text(mail && !code ? "Type the code that Steam has sent you by e-mail:" : app ? "Or type the code that Steam Guard shows in the Steam app:" : "Type the code that Steam Guard shows in the Steam app:", 15, GREY);
                final android.widget.EditText f = field("Code", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                if (w.wrongCode) text("This code was not right. Steam makes a new one every half minute.", 14, WARN);
                button(w.code != null ? "Checking…" : "Send code", !app, new Runnable() { @Override public void run() {
                    String c = f.getText().toString().replaceAll("\\s", "").toUpperCase(java.util.Locale.ROOT);
                    if (c.length() < 4 || w.code != null) return;
                    w.wrongCode = false;
                    w.code = c;
                } });
            }
        }
        if (s != null) text("Steam asks about a sign-in from \"" + SteamAccount.device() + "\". Say yes only if you started it here just now.", 13, DIM);
        button("Cancel", false, new Runnable() { @Override public void run() { w.stop = true; w.wipe(); wait = null; show(); } });
        close();
        handler.postDelayed(new Runnable() { @Override public void run() {
            if (!visible || sub != 7 || wait != w) return;
            if (w.finished) {
                wait = null;
                steamNews = w.error;
                if (w.error == null) { sub = 6; sendAchievements(true); scroll.scrollTo(0, 0); }
                show();
            }
            else if (!w.state().equals(state)) show();
            else handler.postDelayed(this, 400);
        } }, 400);
    }

    private void steamApp() {
        Intent i = getPackageManager().getLaunchIntentForPackage(STEAM_APP);
        try { if (i == null) message("The Steam app is not on this phone. Confirm on the phone that has it, or type the code."); else startActivity(i); } catch (RuntimeException e) { message("Please open the Steam app yourself."); }
    }

    private android.graphics.Bitmap picture(boolean[][] q) {
        int one = Math.max(1, dp(250) / (q.length + 8)), n = (q.length + 8) * one;
        int[] c = new int[n * n];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { int i = x / one - 4, j = y / one - 4; c[y * n + x] = i >= 0 && j >= 0 && i < q.length && j < q.length && q[j][i] ? Color.BLACK : Color.WHITE; }
        return android.graphics.Bitmap.createBitmap(c, n, n, android.graphics.Bitmap.Config.ARGB_8888);
    }

    /** With a password, or without one by QR code. */
    private void signIn(String account, char[] password) {
        final Wait w = new Wait();
        w.account = account;
        w.password = password;
        wait = w;
        final SteamAccount a = new SteamAccount(this);
        steamNews = null;
        go(7);
        new Thread("steam sign-in") { @Override public void run() {
            try { confirm(w, a); } catch (Exception e) { Log.w(TAG, "steam sign-in " + e.getClass().getSimpleName()); w.error = "The sign-in did not work. Please try again."; }
            w.wipe();
            w.finished = true;
        } }.start();
    }

    /** Asks Steam every few seconds. The connection may break while the Steam app is in front: then a new one goes on with the same sign-in. */
    private static void confirm(Wait w, SteamAccount a) throws Exception {
        SteamLink l = null;
        SteamLink.SignIn s = null;
        long end = android.os.SystemClock.elapsedRealtime() + 5 * 60000;
        try {
            while (!w.stop) {
                if (android.os.SystemClock.elapsedRealtime() > end) { w.error = "The sign-in took too long. Please try again."; return; }
                try {
                    if (l == null) l = SteamLink.open();
                    if (s == null) {
                        char[] p = w.password;
                        if (w.account != null && p == null) return; // cancelled
                        s = w.account == null ? l.begin(SteamAccount.device()) : l.begin(w.account, p, SteamAccount.device());
                        w.wipe();
                        w.begun = s;
                    }
                    String c = w.code;
                    if (c != null) { boolean good = l.code(s, c); w.wrongCode = !good; w.code = null; }
                    if (l.poll(s)) { if (!w.stop) a.signIn(s.account, s.token); return; }
                } catch (SteamLink.Refused e) {
                    Log.w(TAG, e.getMessage());
                    w.error = s != null ? "The sign-in was refused or has expired. Please try again."
                            : e.code == 5 && w.account != null ? "The account name or the password is wrong."
                            : e.code == 84 ? "Too many tries. Steam wants you to wait a while." : "Steam did not allow a sign-in just now. Please try again later.";
                    return;
                } catch (IOException e) {
                    if (l != null) l.close();
                    l = null;
                    if (s == null) { w.error = "Steam could not be reached. Check your internet connection."; return; }
                }
                for (int i = 0; i < s.seconds * 5 && !w.stop && (w.code == null || i < 3); i++) Thread.sleep(200);
            }
        } finally { if (l != null) l.close(); }
    }

    /** loud: the player asked for it, so say how it went. Else only good news. */
    private void sendAchievements(final boolean loud) {
        final SteamAccount a = new SteamAccount(this);
        if (sending || !(loud ? a.signedIn() : a.something())) return;
        sending = true;
        if (loud) steamNews = null;
        new Thread("steam") { @Override public void run() {
            String news = null;
            try {
                List<String> l = a.send();
                if (!l.isEmpty()) news = "New on Steam: " + android.text.TextUtils.join(", ", l);
                else if (loud) news = "Steam has everything.";
            }
            catch (SteamLink.Refused e) { Log.w(TAG, "achievements: " + e.getMessage()); if (loud && !e.signInGone()) news = "Steam did not take the achievements (result " + e.code + "). Please try again later."; }
            catch (Exception e) { Log.w(TAG, "achievements: " + e.getClass().getSimpleName()); if (loud) news = "Steam could not be reached. Your achievements are safe on this phone and are sent later."; }
            final String n = news;
            handler.post(new Runnable() { @Override public void run() { sending = false; if (n != null) steamNews = n; if (visible && sub == 6 && wait == null) show(); } });
        } }.start();
    }

    // ---- save games

    private void savesScreen() {
        head("Save games", null);
        final SaveFiles s = new SaveFiles(getExternalFilesDir(null));
        card();
        heading("Export", "Puts all your saves into one file, as a backup or for another phone. Uninstalling the app deletes the saves in it, but not an exported file.");
        if (s.any()) button("Export saves", true, new Runnable() { @Override public void run() { files(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").putExtra(Intent.EXTRA_TITLE, "signalis-saves-" + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date()) + ".zip"), EXPORT); } });
        else text("There are no saved games on this phone yet.", 15, GREY);
        card();
        heading("Import", "Takes an exported file. It also takes saves of the PC version: zip the folder save, which is inside SIGNALIS_Data. The import replaces the saves in the app, but you can undo it.");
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
        close();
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
        head("Report a problem", "Make the report soon after the problem, before you restart the phone. Nothing is sent by itself.");
        card();
        heading("1.  Save the report file", "It holds your phone model, the settings, and the technical log of the last two starts. It holds no save games and no Steam sign-in.");
        button("Save report file", true, new Runnable() { @Override public void run() { withReport(0); } });
        card();
        heading("2.  Open the bug form", "On GitHub. Phone, Android and app version are filled in already. Say what happened, and attach the report file in the last field.");
        button("Open bug form", false, new Runnable() { @Override public void run() { open(form()); } });
        card();
        row("Share the report instead", null, new Runnable() { @Override public void run() { withReport(1); } });
        row("Look at the report", null, new Runnable() { @Override public void run() { withReport(2); } });
        row("All known problems", null, new Runnable() { @Override public void run() { open(ISSUES); } });
        close();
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
        add(bar, 16);
        text("This takes a few minutes. You can use other apps meanwhile.", 14, GREY);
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
            text(details, 12, DIM).setTextIsSelectable(true);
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
        if (request == TROPHIES) { if (result == RESULT_OK && data != null && data.getData() != null) exportTrophies(data.getData()); return; }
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
        new SteamAccount(this).later();
        PlayTime.begin(this);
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
}

package local.signalisport.launcher;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;
import java.util.List;

/**
 * Tells Steam that SIGNALIS is played, while the game is on the screen. Lives in the launcher's process, so nothing here can disturb the
 * game. It needs a notification: without one Android freezes this process ten seconds after the game has come to the front, and the connection
 * dies. Ends itself when the game was away for ten minutes; SteamJob starts it again when the game is back.
 */
public final class PlayTime extends Service implements SteamLink.Play {
    private static volatile boolean running;
    private volatile boolean stop;
    private Thread thread;
    private static final String CHANNEL = "play";
    private static final int NOTE = 3;
    private long begun, seen, front, looked;
    private int game;

    /** Only while the app or the game is on the screen: else Android refuses. */
    static void begin(Context c) {
        SteamAccount a = new SteamAccount(c);
        if (running || !a.signedIn() || !a.counts()) return;
        try { c.startForegroundService(new Intent(c, PlayTime.class)); } catch (RuntimeException e) { Log.w(LauncherActivity.TAG, "play time: " + e.getClass().getSimpleName()); }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Steam play time", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, LauncherActivity.class), Build.VERSION.SDK_INT >= 31 ? 1 << 26 : 0); // 1<<26 = FLAG_IMMUTABLE
        startForeground(NOTE, new Notification.Builder(this, CHANNEL).setSmallIcon(getResources().getIdentifier("i_play", "drawable", getPackageName())).setContentTitle("SIGNALIS").setContentText("Connected to Steam for play time").setContentIntent(open).setOngoing(true).build());
        if (thread != null) return START_NOT_STICKY;
        running = true;
        begun = seen = front = System.nanoTime();
        thread = new Thread("play time") { @Override public void run() { work(); } };
        thread.start();
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() { stop = true; if (thread != null) thread.interrupt(); else running = false; super.onDestroy(); }

    private void work() {
        SteamAccount a = new SteamAccount(this);
        long pause = 15;
        try {
            while (!stop()) {
                if (playing()) {
                    long t = System.nanoTime();
                    try { a.play(this); }
                    catch (SteamLink.Refused e) { Log.w(LauncherActivity.TAG, "play time: " + e.getMessage()); if (e.signInGone()) return; pause = Math.max(pause, 60); }
                    catch (Exception e) { Log.w(LauncherActivity.TAG, "play time: " + e.getClass().getSimpleName()); }
                    if (System.nanoTime() - t > 600_000_000_000L) pause = 15; // it had worked for ten minutes
                    for (long s = 0; s < pause && !stop(); s++) sleep();
                    pause = Math.min(300, pause * 2);
                } else sleep();
            }
            // the game is over: send what is new at once
            if (!stop && a.something()) Log.i(LauncherActivity.TAG, "achievements sent: " + a.send().size());
        } catch (Exception e) { Log.w(LauncherActivity.TAG, "achievements: " + e.getClass().getSimpleName()); }
        finally { running = false; stopSelf(); }
    }

    private void sleep() { try { Thread.sleep(1000); } catch (InterruptedException e) { /* stop is set */ } }

    @Override public boolean stop() {
        look();
        long now = System.nanoTime();
        // the game needs a moment to appear; after that it is over when its process is gone
        return stop || now - front > 600_000_000_000L || now - seen > (seen == begun ? 60 : 4) * 1_000_000_000L || !new SteamAccount(this).signedIn() || !new SteamAccount(this).counts();
    }

    @Override public boolean playing() { look(); return game > 0 && game <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE; }

    /** game: how near to the player Android sees the game, 0 when it does not run. */
    private void look() {
        long now = System.nanoTime();
        if (looked != 0 && now - looked < 900_000_000L) return;
        looked = now;
        int g = 0;
        List<ActivityManager.RunningAppProcessInfo> l = getSystemService(ActivityManager.class).getRunningAppProcesses();
        if (l != null) for (ActivityManager.RunningAppProcessInfo x : l) if (x.processName.equals(getPackageName())) g = x.importance;
        if (g > 0) seen = now;
        game = g;
        if (g > 0 && g <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) front = now;
    }
}

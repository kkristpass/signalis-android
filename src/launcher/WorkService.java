package local.signalisport.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

/** Shows a notification while the game is converted, so Android lets the work go on when the player leaves the app or the screen goes off. */
public final class WorkService extends Service {
    private static final String CHANNEL = "convert";
    private static final int ID = 1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock awake;
    private int shown = -1;
    private final Runnable tick = new Runnable() { @Override public void run() { update(); } };

    /** Called from the visible screen. If Android refuses, the work simply runs without the notification, as before. */
    static void begin(Context c) {
        try { c.startForegroundService(new Intent(c, WorkService.class)); } catch (RuntimeException e) { Log.w(LauncherActivity.TAG, "service", e); }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Converting the game", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        startForeground(ID, note("Converting the game", LauncherActivity.progress()));
        if (awake == null) {
            awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "signalis:convert");
            awake.acquire(60 * 60 * 1000L); // never longer than an hour, whatever happens
        }
        handler.removeCallbacks(tick);
        update();
        return START_NOT_STICKY;
    }

    private void update() {
        int p = LauncherActivity.progress();
        if (p < 0) { done(); return; }
        if (p / 10 != shown) { shown = p / 10; getSystemService(NotificationManager.class).notify(ID, note("Converting the game", p)); }
        handler.postDelayed(tick, 500);
    }

    private void done() {
        handler.removeCallbacks(tick);
        stopForeground(true);
        String end = LauncherActivity.endText();
        if (end != null) getSystemService(NotificationManager.class).notify(ID + 1, note(end, -1));
        stopSelf();
    }

    private Notification note(String text, int progress) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, LauncherActivity.class), Build.VERSION.SDK_INT >= 31 ? 1 << 26 : 0); // 1<<26 = FLAG_IMMUTABLE
        Notification.Builder b = new Notification.Builder(this, CHANNEL).setSmallIcon(getResources().getIdentifier("ic_convert", "drawable", getPackageName())).setContentTitle("SIGNALIS").setContentText(text).setContentIntent(open);
        if (progress >= 0) b.setOngoing(true).setProgress(1000, progress, false); else b.setAutoCancel(true);
        return b.build();
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        if (awake != null && awake.isHeld()) awake.release();
        super.onDestroy();
    }
}
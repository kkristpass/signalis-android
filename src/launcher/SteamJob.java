package local.signalisport.launcher;

import android.app.ActivityManager;
import android.app.job.JobParameters;
import android.app.job.JobService;
import android.util.Log;
import java.util.List;

/** Sends new achievements while the player is in the game, about every ten minutes, and once after it. */
public final class SteamJob extends JobService {
    static final int ID = 7;

    @Override public boolean onStartJob(final JobParameters p) {
        final SteamAccount a = new SteamAccount(this);
        if (!a.signedIn()) return false;
        final boolean game = runs();
        if (game) PlayTime.begin(this); // Android may have ended it while the player was away
        new Thread("steam") { @Override public void run() {
            boolean again = game;
            try { if (a.something()) Log.i(LauncherActivity.TAG, "achievements sent: " + a.send().size()); }
            catch (SteamLink.Refused e) { Log.w(LauncherActivity.TAG, "achievements: " + e.getMessage()); }
            catch (Exception e) { Log.w(LauncherActivity.TAG, "achievements: " + e.getClass().getSimpleName()); }
            jobFinished(p, false);
            if (again) a.later();
        } }.start();
        return true;
    }

    /** No net any more, for example: the start page of the app sends the rest. */
    @Override public boolean onStopJob(JobParameters p) { return true; }

    private boolean runs() {
        List<ActivityManager.RunningAppProcessInfo> l = getSystemService(ActivityManager.class).getRunningAppProcesses();
        if (l != null) for (ActivityManager.RunningAppProcessInfo x : l) if (x.processName.equals(getPackageName())) return true;
        return false;
    }
}

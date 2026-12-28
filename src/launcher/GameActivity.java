package local.signalisport.launcher;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.unity3d.player.UnityPlayerActivity;

/** The game with a graphics driver chosen by the player. Used only then: every other start goes to Unity's own activity as before. */
public final class GameActivity extends UnityPlayerActivity {
    private static native boolean useDriver(String libs, String dir, String name);
    private static boolean done;

    @Override protected void onCreate(Bundle b) {
        final DriverFile d = new DriverFile(getFilesDir());
        if (!done) {
            done = true;
            // before super.onCreate: there Unity starts and asks for Vulkan
            try {
                String name = d.library();
                System.loadLibrary("portdriver");
                boolean ok = useDriver(getApplicationInfo().nativeLibraryDir, name == null ? null : d.folder(), name);
                Log.i("PortDriver", ok ? "ready" : "not used, the game takes the driver of the phone");
            } catch (Throwable e) { Log.e("PortDriver", "not used, the game takes the driver of the phone", e); }
        }
        super.onCreate(b);
        // still running after 20 seconds: the driver can start the game
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() { @Override public void run() { d.good(); } }, 20000);
    }
}

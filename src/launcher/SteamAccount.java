package local.signalisport.launcher;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The player's Steam sign-in on this phone, and what Steam is known to have. A password is only passed on to Steam, encrypted, and never
 * kept. Steam gives the app a key of its own, which is kept encrypted (Android Keystore) in the app's private folder and goes to Steam only. Nothing here
 * may be written to the log, because the problem report contains it.
 */
final class SteamAccount {
    private static final String KEY = "steam";
    private static final Object ONE = new Object();
    private final Context app;
    private final File file;
    final SharedPreferences memory;

    SteamAccount(Context c) { app = c.getApplicationContext(); file = new File(app.getFilesDir(), "steam.key"); memory = app.getSharedPreferences("steam", Context.MODE_PRIVATE); }

    boolean signedIn() { return file.isFile(); }

    private static SecretKey key(boolean make) throws Exception {
        KeyStore s = KeyStore.getInstance("AndroidKeyStore");
        s.load(null);
        if (!make) { SecretKey k = (SecretKey) s.getKey(KEY, null); if (k == null) throw new IOException("no key"); return k; }
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }

    void signIn(String account, String token) throws Exception {
        signOut();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key(true));
        byte[] secret = c.doFinal(SteamLink.utf(account + "\n" + token)), iv = c.getIV();
        File part = new File(file.getPath() + ".part");
        try (FileOutputStream o = new FileOutputStream(part)) { o.write(iv.length); o.write(iv); o.write(secret); o.getFD().sync(); }
        if (!part.renameTo(file)) throw new IOException("not written");
    }

    /** Account name and key, or null when they cannot be read any more. */
    private String[] secret() {
        try (FileInputStream i = new FileInputStream(file)) {
            byte[] b = new byte[(int) file.length()];
            int n = 0;
            for (int r; n < b.length && (r = i.read(b, n, b.length - n)) > 0; ) n += r;
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, b, 1, b[0]));
            return SteamLink.utf(c.doFinal(b, 1 + b[0], n - 1 - b[0])).split("\n", 2);
        } catch (Exception e) { Log.w(LauncherActivity.TAG, "steam key " + e.getClass().getSimpleName()); return null; }
    }

    String name() { String[] s = signedIn() ? secret() : null; return s == null ? null : s[0]; }

    void signOut() {
        file.delete();
        new File(file.getPath() + ".part").delete();
        memory.edit().remove("done").remove("time").remove("gone").apply();
        app.getSystemService(JobScheduler.class).cancel(SteamJob.ID);
        try { KeyStore s = KeyStore.getInstance("AndroidKeyStore"); s.load(null); s.deleteEntry(KEY); } catch (Exception e) { /* there was none */ }
    }

    static String device() { return "SIGNALIS port on " + Build.MODEL; }

    // ---- achievements

    Set<String> noted() { File d = app.getExternalFilesDir(null); return d == null ? new HashSet<String>() : Achievements.noted(d); }
    Set<String> onSteam() { return new HashSet<>(memory.getStringSet("done", new HashSet<String>())); }
    /** For the player: what the saves hold, and what Steam has. */
    Set<String> have() { Set<String> s = onSteam(); s.addAll(noted()); return s; }
    boolean asked() { return memory.contains("time"); }
    boolean something() { return signedIn() && (!asked() || !onSteam().containsAll(noted())); }

    /** Sends what is new. Waits for the net, so never on the screen's thread. Returns the names of the new ones. */
    List<String> send() throws IOException {
        synchronized (ONE) {
            String[] s = signedIn() ? secret() : null;
            if (s == null || s.length < 2) { signOut(); memory.edit().putBoolean("gone", true).apply(); throw new SteamLink.Refused("sign-in", 5); }
            List<String> sent = new ArrayList<>();
            SteamLink.Stats now;
            try { now = Achievements.send(s[0], s[1], machine(), device(), noted(), sent); }
            catch (SteamLink.Refused e) { if (e.signInGone()) { signOut(); memory.edit().putBoolean("gone", true).apply(); } throw e; }
            if (!signedIn()) return sent; // signed out meanwhile
            Set<String> done = new HashSet<>();
            SharedPreferences.Editor m = memory.edit();
            for (SteamLink.Achievement a : now.list) if (a.done) done.add(a.id);
            m.putStringSet("done", done).putLong("time", System.currentTimeMillis()).apply();
            List<String> names = new ArrayList<>();
            for (String id : sent) { SteamLink.Achievement a = now.get(id); names.add(a == null || a.name.isEmpty() ? id : a.name); }
            return names;
        }
    }

    /** The player's choice: does Steam count the time in the game? */
    boolean counts() { return memory.getBoolean("time counts", true); }
    void counts(boolean on) { memory.edit().putBoolean("time counts", on).apply(); }

    /** Says to Steam that the game is played, until p.stop(). Waits all the time, so only on a thread of its own. */
    void play(SteamLink.Play p) throws IOException {
        String[] s = signedIn() ? secret() : null;
        if (s == null || s.length < 2) throw new IOException("no key");
        try (SteamLink l = SteamLink.open()) { l.logOn(s[0], s[1], machine(), device()); l.play(p); }
        catch (SteamLink.Refused e) { if (e.signInGone()) { signOut(); memory.edit().putBoolean("gone", true).apply(); } throw e; }
    }

    private String machine() {
        String s = memory.getString("machine", "");
        if (s.length() == 40) return s;
        byte[] b = new byte[20];
        new java.security.SecureRandom().nextBytes(b);
        StringBuilder t = new StringBuilder();
        for (byte x : b) t.append(String.format("%02x", x));
        memory.edit().putString("machine", t.toString()).apply();
        return t.toString();
    }

    /** Looks again in some minutes, while the game is played and once after it. */
    void later() {
        if (!signedIn()) return;
        app.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(SteamJob.ID, new ComponentName(app, SteamJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(10 * 60000L).build());
    }
}

package local.signalisport.launcher;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;

/** The page "Mobile settings". Written to mobile.ini, which PortMobile.cs reads when the game starts. Plain Java, so it can be tested on a PC. */
final class MobileSettings {
    static final String[] GRAPHICS = {"auto", "vulkan", "gles"};
    static final int[] LINES = {0, 1080, 720, 360}, LIMITS = {0, 60, 30};
    static final String[] VIEWS = {"off", "first", "shoulder"};
    /** Look sensitivity in percent. */
    static final int SLOWEST = 20, FASTEST = 300, STEP = 5;

    String graphics = "auto";
    int lines, limit;
    boolean fps, potato;
    /** Picture as wide as the phone instead of 16:9 (PortWide.cs). */
    boolean wide;
    /** No logos before the main menu (OpeningCards.cs). */
    boolean skipIntro;
    /** The game aims at the nearest enemy (PortAutoAim.cs). */
    boolean autoAim;
    /** The rooms from above, through Elster's eyes or over her shoulder (PortView.cs). */
    String view = "off";
    int viewSpeed = 100;
    /** Use the driver file the player chose (Snapdragon phones). */
    boolean driver;
    /** One start after a crash: the game writes down each shader before it uses it (PortShaderCheck.cs). Not a choice of the player. */
    boolean check;

    private final File file;

    MobileSettings(File filesDir) {
        file = new File(filesDir, "mobile.ini");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"))) {
            for (String s; (s = r.readLine()) != null; ) {
                int at = s.indexOf('=');
                if (at > 0) set(s.substring(0, at).trim(), s.substring(at + 1).trim());
            }
        } catch (IOException e) { /* nothing chosen yet */ }
    }

    /** Values this version does not know are left out, so an old or damaged file cannot stop the game. */
    private void set(String key, String v) {
        if (key.equals("graphics")) { for (String g : GRAPHICS) if (g.equals(v)) graphics = v; }
        else if (key.equals("view")) { for (String g : VIEWS) if (g.equals(v)) view = v; }
        else if (key.equals("viewspeed")) viewSpeed = speed(v);
        else if (key.equals("lines")) lines = known(LINES, v);
        else if (key.equals("limit")) limit = known(LIMITS, v);
        else if (key.equals("driver")) driver = v.equals("true");
        else if (key.equals("check")) check = v.equals("true");
        else if (key.equals("fps")) fps = v.equals("true");
        else if (key.equals("autoaim")) autoAim = v.equals("true");
        else if (key.equals("skipintro")) skipIntro = v.equals("true");
        else if (key.equals("wide")) wide = v.equals("true");
        else if (key.equals("potato")) potato = v.equals("true");
    }

    /** an older version wrote slow, normal or fast. */
    private static int speed(String v) {
        if (v.equals("slow")) return 60;
        if (v.equals("fast")) return 160;
        try { int n = Integer.parseInt(v); return n >= SLOWEST && n <= FASTEST ? n : 100; } catch (NumberFormatException e) { return 100; }
    }

    private static int known(int[] list, String v) {
        for (int i : list) if (String.valueOf(i).equals(v)) return i;
        return 0;
    }

    void save() throws IOException {
        File t = new File(file.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(text().getBytes("UTF-8")); o.getFD().sync(); }
        if (!t.renameTo(file)) { file.delete(); if (!t.renameTo(file)) throw new IOException("cannot save the settings"); }
    }

    String text() { return "graphics=" + graphics + "\nlines=" + lines + "\nlimit=" + limit + "\nfps=" + fps + "\npotato=" + potato + "\nwide=" + wide + "\nskipintro=" + skipIntro + "\nautoaim=" + autoAim + "\nview=" + view + "\nviewspeed=" + viewSpeed + "\ndriver=" + driver + "\n" + (check ? "check=true\n" : ""); }

    /** Start option of Unity, or null for its own choice (Vulkan, and OpenGL ES where Vulkan does not work). */
    String unityArguments() { return driver || graphics.equals("vulkan") ? "-force-vulkan" : graphics.equals("gles") ? "-force-gles" : null; }
}

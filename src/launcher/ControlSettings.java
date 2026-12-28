package local.signalisport.launcher;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** The player's own gamepad buttons and touch buttons. Written to controls.ini, which PortControls.cs reads when the game starts. Plain Java, so it can be tested on a PC. */
final class ControlSettings {
    /** Gameplay actions: id in the game, name, and the buttons of the game's three layouts (OptionsMenu "controller layout": normal, alternative, east). */
    static final class Action {
        final int id; final String name; final int[][] normal;
        Action(int id, String name, int[] a, int[] b, int[] c) { this.id = id; this.name = name; normal = new int[][] {a, b, c}; }
    }
    private static int[] n(int... i) { return i; }
    static final Action[] ACTIONS = {
        new Action(2, "Use, open, pick up", n(4), n(7), n(5)),
        new Action(9, "Shoot", n(13, 4), n(13, 7), n(13, 5)),
        new Action(5, "Aim", n(11), n(11), n(11)),
        new Action(10, "Reload", n(12, 17), n(12, 17), n(12, 17)),
        new Action(29, "Use tool", n(10), n(10), n(10)),
        new Action(7, "Run", n(5, 13), n(4, 13), n(4, 13)),
        new Action(6, "Bag", n(7), n(8), n(7)),
        new Action(14, "Map", n(8), n(5), n(8)),
        new Action(21, "Radio", n(14), n(14), n(14)),
        new Action(8, "Pause", n(15), n(15), n(15)),
    };
    static final int[] BUTTONS = {4, 5, 7, 8, 10, 11, 12, 13, 14, 15, 17, 18, 19, 20, 21, 22};
    private static final String[] NAMES = {"A", "B", "X", "Y", "L1", "L2", "R1", "R2", "Back / View", "Start / Menu", "L3 (left stick)", "R3 (right stick)", "Cross up", "Cross right", "Cross down", "Cross left"};
    static String button(int b) { for (int i = 0; i < BUTTONS.length; i++) if (BUTTONS[i] == b) return NAMES[i]; return "?"; }

    /** A touch button in gameplay, as PortTouch.Layout places it: distance from an edge, height and radius in heights of the screen. */
    static final class Place {
        boolean right, hidden; float x, y, r;
        /** Own strength in percent, 0 = as all buttons. */
        int alpha;
        Place(boolean right, float x, float y, float r, boolean hidden) { this.right = right; this.x = x; this.y = y; this.r = r; this.hidden = hidden; }
        Place copy() { Place p = new Place(right, x, y, r, hidden); p.alpha = alpha; return p; }
        boolean same(Place p) { return right == p.right && hidden == p.hidden && alpha == p.alpha && Math.abs(x - p.x) < 5e-4 && Math.abs(y - p.y) < 5e-4 && Math.abs(r - p.r) < 5e-4; }
    }
    static final String[] LABELS = {"FIRE", "AIM", "RELOAD", "TOOL", "PAUSE", "USE", "BAG", "MAP", "RADIO"};
    private static final Place[] PLACES = {new Place(true, .16f, .20f, .095f, false), new Place(true, .39f, .13f, .075f, false), new Place(true, .38f, .33f, .06f, false), new Place(true, .11f, .64f, .06f, false),
        new Place(false, .10f, .90f, .05f, false), new Place(true, .17f, .43f, .08f, false), new Place(true, .10f, .90f, .06f, false), new Place(true, .25f, .90f, .06f, false), new Place(true, .40f, .90f, .06f, false)};
    static Place normal(String label) { for (int i = 0; i < LABELS.length; i++) if (LABELS[i].equals(label)) return PLACES[i].copy(); return null; }

    final Map<Integer, Integer> pad = new TreeMap<>();
    final Map<String, Place> touch = new TreeMap<>();
    int alpha = 100;
    private final File file;

    ControlSettings(File filesDir) {
        file = new File(filesDir, "controls.ini");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"))) {
            for (String s; (s = r.readLine()) != null; ) {
                int at = s.indexOf('=');
                if (at > 0) try { set(s.substring(0, at).trim(), s.substring(at + 1).trim()); } catch (RuntimeException e) { /* not a line of this app */ }
            }
        } catch (IOException e) { /* normal controls */ }
    }

    private void set(String key, String v) {
        if (key.equals("alpha")) { int a = Integer.parseInt(v); if (a >= 10 && a <= 100) alpha = a; }
        else if (key.startsWith("pad.")) {
            int a = Integer.parseInt(key.substring(4)), b = Integer.parseInt(v);
            for (Action x : ACTIONS) if (x.id == a && !button(b).equals("?")) pad.put(a, b);
        } else if (key.startsWith("touch.") && normal(key.substring(6)) != null) {
            String[] p = v.split(",");
            if (p.length < 5 || p.length > 6 || !p[0].equals("L") && !p[0].equals("R")) return;
            float x = Float.parseFloat(p[1]), y = Float.parseFloat(p[2]), r = Float.parseFloat(p[3]);
            if (x >= 0 && x <= 3 && y >= 0 && y <= 1 && r >= .03f && r <= .2f) {
                Place n = new Place(p[0].equals("R"), x, y, r, p[4].equals("1"));
                int a = p.length == 6 ? Integer.parseInt(p[5]) : 0;
                if (a >= 10 && a <= 100) n.alpha = a;
                touch.put(key.substring(6), n);
            }
        }
    }

    Place place(String label) { Place p = touch.get(label); return p == null ? normal(label) : p.copy(); }

    int strength(Place p) { return p.alpha > 0 ? p.alpha : alpha; }

    /** Kept only when it differs, so a button the player never moved follows later versions. */
    void put(String label, Place p) { if (p.same(normal(label))) touch.remove(label); else touch.put(label, p.copy()); }

    /** What the player sees for an action: the own button, or those of the game's layout. */
    String shown(Action a, int layout) {
        Integer own = pad.get(a.id);
        if (own != null) return button(own);
        StringBuilder s = new StringBuilder();
        for (int b : a.normal[layout < 0 || layout > 2 ? 0 : layout]) s.append(s.length() > 0 ? " or " : "").append(button(b));
        return s.toString();
    }

    /** Other actions on the same button, for a hint. The game itself shares buttons too, for example use and shoot. */
    String alsoOn(Action a, int layout) {
        Integer own = pad.get(a.id);
        if (own == null) return "";
        StringBuilder s = new StringBuilder();
        for (Action x : ACTIONS) {
            if (x == a) continue;
            Integer o = pad.get(x.id);
            boolean hit = false;
            if (o != null) hit = o.equals(own); else for (int b : x.normal[layout < 0 || layout > 2 ? 0 : layout]) hit |= b == own;
            if (hit) s.append(s.length() > 0 ? ", " : "").append(x.name);
        }
        return s.toString();
    }

    /** The layout chosen in the game's options, from its settings file. */
    static int layout(File filesDir) {
        String t = GameReport.head(new File(filesDir, "save/01/settings.ini"), 8000);
        if (t != null) for (String l : t.split("\n")) if (l.startsWith("clayout=")) try { int i = Math.round(Float.parseFloat(l.substring(8).trim())); return i < 0 || i > 2 ? 0 : i; } catch (NumberFormatException e) { return 0; }
        return 0;
    }

    void save() throws IOException {
        if (pad.isEmpty() && touch.isEmpty() && alpha == 100) { if (file.exists() && !file.delete()) throw new IOException("cannot remove the file"); return; }
        File t = new File(file.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(text().getBytes("UTF-8")); o.getFD().sync(); }
        if (!t.renameTo(file)) { file.delete(); if (!t.renameTo(file)) throw new IOException("cannot save the controls"); }
    }

    String text() {
        StringBuilder s = new StringBuilder("alpha=" + alpha + "\n");
        for (Map.Entry<Integer, Integer> e : pad.entrySet()) s.append("pad.").append(e.getKey()).append('=').append(e.getValue()).append('\n');
        for (Map.Entry<String, Place> e : touch.entrySet()) { Place p = e.getValue(); s.append(String.format(Locale.ROOT, "touch.%s=%s,%.4f,%.4f,%.4f,%d,%d\n", e.getKey(), p.right ? "R" : "L", p.x, p.y, p.r, p.hidden ? 1 : 0, p.alpha)); }
        return s.toString();
    }
}

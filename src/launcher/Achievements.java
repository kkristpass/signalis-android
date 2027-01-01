package local.signalisport.launcher;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The achievements that the game has noted in its own progress file, and sending them to Steam like the PC game does at its start (SteamScript). Plain Java. */
final class Achievements {
    /** The game's names and those on Steam, from the PC game's code. */
    static final Map<String, String> ON_STEAM = new LinkedHashMap<>();
    static { String[] l = {"pen", "det", "med", "res", "lab", "mem", "end", "die", "gun", "rfl", "bad", "hrd", "all"}; for (int i = 0; i < l.length; i++) ON_STEAM.put(l[i], "ACH_" + (i + 1)); }
    static final int COUNT = 13;
    /** Our own words, from what the game's code asks for. Steam's names take their place after a sign-in. No story in them. */
    static final String[] WORDS = {"Story, part 1 of 7", "Story, part 2 of 7", "Story, part 3 of 7", "Story, part 4 of 7", "Story, part 5 of 7", "Story, part 6 of 7", "Story, part 7 of 7",
            "Die once", "Build the revolver", "Find the rifle", "Die more than 15 times", "Finish on the hardest combat setting, with the classic inventory", "Get all the others"};
    private static final String LAST = "ACH_13", KEY = "ALL WATCHED OVER BY MACHINES OF LOVING GRACE";
    private static final Pattern ENTRY = Pattern.compile("\\{\"Key\":\"ach_([a-z]{3})\",\"Value\":true\\}");

    /** Steam names of what the game has noted. Empty when there is no file yet, or when the game is writing it just now. */
    static Set<String> noted(File files) {
        Set<String> r = new LinkedHashSet<>();
        File f = new File(files, "save/01/lstr.replika"); // the PC game also looks at the first profile only
        if (!f.isFile() || f.length() > 8 << 20) return r;
        String s;
        try (FileInputStream i = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
            s = plain(SteamLink.utf(o.toByteArray()));
        } catch (IOException e) { return r; }
        if (!s.startsWith("{") || !s.trim().endsWith("}")) return r;
        Matcher m = ENTRY.matcher(s);
        while (m.find()) if (ON_STEAM.containsKey(m.group(1))) r.add(ON_STEAM.get(m.group(1)));
        return r;
    }

    /** A progress file with nothing but the achievements, in the PC game's own form. "Calibrated" keeps its first-start screen away. */
    static byte[] file(Set<String> noted) {
        StringBuilder s = new StringBuilder("{\"StringData\":[],\"IntData\":[],\"FloatData\":[],\"BoolData\":[{\"Key\":\"Calibrated\",\"Value\":true}");
        for (Map.Entry<String, String> e : ON_STEAM.entrySet()) s.append(",{\"Key\":\"ach_").append(e.getKey()).append("\",\"Value\":").append(noted.contains(e.getValue())).append('}');
        return SteamLink.utf(plain(s.append("]}").toString()));
    }

    private static final String STEPS = "SIGNALIS achievements from your phone to Steam\r\n\r\n"
            + "You need the PC game from Steam, on the account that should get the achievements.\r\n\r\n"
            + "1. Close the game. In Steam, right-click SIGNALIS, Manage, Browse local files. Open SIGNALIS_Data, then save, then 01.\r\n"
            + "   No such folder? Start the game once and close it again.\r\n"
            + "2. Rename the file lstr.replika there to lstr.replika.old. If there is no such file, skip this.\r\n"
            + "   IMPORTANT: it holds New Game+ and the play times of your PC saves. You put it back in step 5.\r\n"
            + "3. Copy the file lstr.replika from this zip into the folder 01.\r\n"
            + "4. Start the game through Steam and wait for the main menu. Do not load a game. Then leave with the game's own quit button: the game sends the achievements while it closes.\r\n"
            + "5. Delete the new lstr.replika and rename lstr.replika.old back to lstr.replika.\r\n\r\n"
            + "Your saved games are not touched. Achievements on Steam cannot be taken away by this.\r\n";

    static void export(Set<String> noted, java.io.OutputStream out) throws IOException {
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(out)) {
            z.putNextEntry(new java.util.zip.ZipEntry("lstr.replika")); z.write(file(noted)); z.closeEntry();
            z.putNextEntry(new java.util.zip.ZipEntry("READ ME FIRST.txt")); z.write(SteamLink.utf(STEPS)); z.closeEntry();
        }
    }

    static String plain(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) c[i] ^= KEY.charAt(i % KEY.length());
        return new String(c);
    }

    /** What Steam is still missing. As in the PC game, the last one comes when Steam has all the others. */
    static List<SteamLink.Achievement> missing(SteamLink.Stats s, Set<String> noted) {
        List<SteamLink.Achievement> r = new ArrayList<>();
        boolean all = true;
        for (String id : ON_STEAM.values()) {
            SteamLink.Achievement a = s.get(id);
            if (a == null) { all = false; continue; }
            boolean want = noted.contains(id) || id.equals(LAST) && all;
            if (!id.equals(LAST)) all &= a.done || want;
            if (want && !a.done && !a.locked) r.add(a);
        }
        return r;
    }

    /** Returns the state on Steam afterwards, read again, so it is what Steam really has. sent gets the new ones. */
    static SteamLink.Stats send(String account, String token, String machine, String device, Set<String> noted, List<String> sent) throws IOException {
        try (SteamLink l = SteamLink.open()) {
            l.logOn(account, token, machine, device);
            SteamLink.Stats s = l.stats();
            List<SteamLink.Achievement> more = missing(s, noted);
            if (more.isEmpty()) return s;
            l.unlock(s, more);
            s = l.stats();
            for (SteamLink.Achievement a : more) { SteamLink.Achievement now = s.get(a.id); if (now != null && now.done) sent.add(a.id); }
            return s;
        }
    }
}

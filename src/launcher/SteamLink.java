package local.signalisport.launcher;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * The few words of Steam's own protocol that achievements and play time need: sign in, log on, read and store the
 * achievements of one game, and say that it is played. Encrypted connection (TLS, name checked) to Valve's servers only. Sign-in either by a
 * QR code that the Steam app on another phone scans, or by name and password: the password is encrypted with Steam's own key
 * before it is sent, and never kept or logged. Message numbers and fields are those of the protocol
 * files published by SteamDB (github.com/SteamDatabase/Protobufs) and of SteamKit. Plain Java, so it can be tested on a PC.
 */
final class SteamLink implements Closeable {
    static final int GAME = 1262350;

    /** Steam said no. code is Steam's result number. */
    static final class Refused extends IOException {
        private static final long serialVersionUID = 1;
        final int code;
        private final boolean signIn;
        Refused(String what, int code) { super(what + ": Steam result " + code); this.code = code; signIn = what.equals("log on") || what.equals("sign-in"); }
        /** The sign-in is no longer valid (wrong, expired, revoked): the player must sign in again. */
        boolean signInGone() { return signIn && (code == 5 || code == 15 || code == 18 || code == 26 || code == 27 || code == 43 || code == 65); }
    }

    private static final int MULTI = 1, HEARTBEAT = 703, LOG_OFF = 706, PLAYED = 5410, PLAY_STATE = 9600, SERVICE_ANSWER = 147, LOGON_ANSWER = 751, LOGGED_OFF = 757, GET_STATS = 818, GET_STATS_ANSWER = 819,
            STORE_STATS_ANSWER = 821, STORE_STATS = 5466, LOGON = 5514, SERVICE_CALL = 9804, HELLO = 9805;
    private static final int PROTOCOL = 65581, ANDROID = -500, MAX = 16 << 20;
    private static final long NOBODY = 0x0110000100000000L; // a normal account, number not known yet

    // ---- protocol buffers

    static final class Out {
        private final ByteArrayOutputStream b = new ByteArrayOutputStream();
        private void raw(long v) { while ((v & ~127L) != 0) { b.write((int) (v & 127 | 128)); v >>>= 7; } b.write((int) v); }
        Out num(int field, long v) { raw(field << 3); raw(v); return this; }
        Out fixed64(int field, long v) { raw(field << 3 | 1); for (int i = 0; i < 8; i++) b.write((int) (v >>> 8 * i)); return this; }
        Out fixed32(int field, int v) { raw(field << 3 | 5); for (int i = 0; i < 4; i++) b.write(v >>> 8 * i); return this; }
        Out bytes(int field, byte[] v) { raw(field << 3 | 2); raw(v.length); b.write(v, 0, v.length); return this; }
        Out text(int field, String v) { return bytes(field, utf(v)); }
        Out sub(int field, Out v) { return bytes(field, v.done()); }
        byte[] done() { return b.toByteArray(); }
    }

    static final class In {
        private final Map<Integer, List<Object>> all = new LinkedHashMap<>();
        In(byte[] d) throws IOException {
            ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
            try {
                while (b.hasRemaining()) {
                    int key = (int) raw(b), type = key & 7;
                    Object v;
                    if (type == 0) v = raw(b);
                    else if (type == 1) v = b.getLong();
                    else if (type == 5) v = (long) b.getInt() & 0xFFFFFFFFL;
                    else if (type == 2) { int n = (int) raw(b); if (n < 0 || n > b.remaining()) throw new IOException("bad message"); byte[] x = new byte[n]; b.get(x); v = x; }
                    else throw new IOException("bad message");
                    List<Object> l = all.get(key >>> 3);
                    if (l == null) all.put(key >>> 3, l = new ArrayList<>());
                    l.add(v);
                }
            } catch (java.nio.BufferUnderflowException e) { throw new IOException("bad message"); }
        }
        private static long raw(ByteBuffer b) throws IOException { long v = 0; for (int s = 0; s < 70; s += 7) { int x = b.get(); v |= (long) (x & 127) << s; if (x >= 0) return v; } throw new IOException("bad message"); }
        private Object last(int f) { List<Object> l = all.get(f); return l == null ? null : l.get(l.size() - 1); }
        long num(int f, long other) { Object o = last(f); return o instanceof Long ? (Long) o : other; }
        byte[] bytes(int f) { Object o = last(f); return o instanceof byte[] ? (byte[]) o : new byte[0]; }
        String text(int f) { return utf(bytes(f)); }
        List<In> subs(int f) throws IOException { List<In> r = new ArrayList<>(); List<Object> l = all.get(f); if (l != null) for (Object o : l) if (o instanceof byte[]) r.add(new In((byte[]) o)); return r; }
    }

    static byte[] utf(String s) { try { return s.getBytes("UTF-8"); } catch (java.io.UnsupportedEncodingException e) { throw new AssertionError(e); } }
    static String utf(byte[] b) { try { return new String(b, "UTF-8"); } catch (java.io.UnsupportedEncodingException e) { throw new AssertionError(e); } }

    // ---- connection

    private static final SecureRandom RANDOM = new SecureRandom();
    private final SSLSocket socket;
    private final DataInputStream in;
    private final OutputStream out;
    private final ArrayDeque<byte[]> waiting = new ArrayDeque<>();
    private long steamId = NOBODY, job;
    private int session, beat = 30;

    /** Connects to one of the servers that Steam names. */
    static SteamLink open() throws IOException {
        List<String[]> servers = servers();
        IOException last = new IOException("no Steam server");
        for (String[] s : servers) try { return new SteamLink(s[0], Integer.parseInt(s[1])); } catch (IOException e) { last = e; }
        throw last;
    }

    private static List<String[]> servers() throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.steampowered.com/ISteamDirectory/GetCMListForConnect/v1/?cellid=0&cmtype=websockets&maxcount=4").openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(15000); c.setInstanceFollowRedirects(false);
        try (InputStream i = c.getInputStream()) {
            if (c.getResponseCode() != 200) throw new IOException("server list: " + c.getResponseCode());
            List<String[]> r = new ArrayList<>();
            Matcher m = Pattern.compile("\"endpoint\"\\s*:\\s*\"([a-z0-9.-]+\\.steamserver\\.net):(\\d{1,5})\"").matcher(utf(read(i, 1 << 20)));
            while (m.find()) r.add(new String[] {m.group(1), m.group(2)});
            return r;
        } finally { c.disconnect(); }
    }

    private static byte[] read(InputStream i, int max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = i.read(b)) > 0; ) { if (o.size() + n > max) throw new IOException("too much data"); o.write(b, 0, n); }
        return o.toByteArray();
    }

    private SteamLink(String host, int port) throws IOException {
        java.net.Socket plain = new java.net.Socket();
        try {
            plain.connect(new InetSocketAddress(host, port), 10000);
            socket = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, port, true);
            socket.setSoTimeout(20000);
            SSLParameters p = socket.getSSLParameters();
            p.setEndpointIdentificationAlgorithm("HTTPS"); // without this the name in the certificate is not checked
            socket.setSSLParameters(p);
            socket.startHandshake();
            in = new DataInputStream(new java.io.BufferedInputStream(socket.getInputStream()));
            out = socket.getOutputStream();
            byte[] key = new byte[16];
            RANDOM.nextBytes(key);
            out.write(utf("GET /cmsocket/ HTTP/1.1\r\nHost: " + host + ":" + port + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: " + base64(key) + "\r\nSec-WebSocket-Version: 13\r\n\r\n"));
            out.flush();
            StringBuilder head = new StringBuilder();
            while (head.indexOf("\r\n\r\n") < 0) { if (head.length() > 8192) throw new IOException("bad answer"); head.append((char) in.readUnsignedByte()); }
            if (!head.toString().startsWith("HTTP/1.1 101")) throw new IOException("no web socket");
            send(HELLO, null, new Out().num(1, PROTOCOL), false);
        } catch (IOException | RuntimeException e) { plain.close(); throw e; }
    }

    private static String base64(byte[] b) { return java.util.Base64.getEncoder().encodeToString(b); }

    @Override public void close() { try { socket.close(); } catch (IOException e) { /* gone already */ } }

    private synchronized void frame(int kind, byte[] d) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(d.length + 14);
        b.put((byte) (128 | kind));
        if (d.length < 126) b.put((byte) (128 | d.length));
        else if (d.length < 65536) b.put((byte) (128 | 126)).putShort((short) d.length);
        else b.put((byte) (128 | 127)).putLong(d.length);
        byte[] mask = new byte[4];
        RANDOM.nextBytes(mask);
        b.put(mask);
        for (int i = 0; i < d.length; i++) b.put((byte) (d[i] ^ mask[i & 3]));
        out.write(b.array(), 0, b.position());
        out.flush();
    }

    private byte[] packet() throws IOException {
        ByteArrayOutputStream whole = new ByteArrayOutputStream();
        while (true) {
            int a = in.readUnsignedByte(), b = in.readUnsignedByte(), kind = a & 15;
            long n = b & 127;
            if (n == 126) n = in.readUnsignedShort(); else if (n == 127) n = in.readLong();
            if ((b & 128) != 0 || n < 0 || n + whole.size() > MAX) throw new IOException("bad frame");
            byte[] d = new byte[(int) n];
            in.readFully(d);
            if (kind == 8) throw new IOException("Steam closed the connection");
            if (kind == 9) { frame(10, d); continue; }
            if (kind == 10) continue;
            whole.write(d, 0, d.length);
            if ((a & 128) != 0) return whole.toByteArray();
        }
    }

    private void send(int type, String method, Out body, boolean answer) throws IOException {
        Out h = new Out();
        if (type != HELLO) h.fixed64(1, method == null ? steamId : 0).num(2, session);
        if (answer) h.fixed64(10, ++job);
        if (method != null) h.text(12, method);
        byte[] head = h.done(), b = body.done();
        frame(2, ByteBuffer.allocate(8 + head.length + b.length).order(ByteOrder.LITTLE_ENDIAN).putInt(type | 0x80000000).putInt(head.length).put(head).put(b).array());
    }

    private static final class Message { int type; In head; byte[] body; }

    /** The next message of this type; everything else that Steam sends is not needed. */
    private Message wait(int type, boolean answer) throws IOException {
        long end = System.nanoTime() + 30_000_000_000L;
        while (System.nanoTime() < end) {
            Message m = next();
            if (m.type == LOGGED_OFF) throw new Refused("logged off", (int) new In(m.body).num(1, 2));
            if (m.type != type || answer && m.head.num(11, -1) != job) continue;
            return m;
        }
        throw new IOException("Steam does not answer");
    }

    private Message next() throws IOException {
        while (true) {
            byte[] p = waiting.isEmpty() ? packet() : waiting.poll();
            if (p.length < 8) continue;
            ByteBuffer b = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN);
            int t = b.getInt(), n = b.getInt();
            if (t >= 0) continue; // old message form, not needed
            t &= 0x7FFFFFFF;
            if (n < 0 || n > b.remaining()) throw new IOException("bad message");
            byte[] head = new byte[n];
            b.get(head);
            byte[] body = new byte[b.remaining()];
            b.get(body);
            if (t == MULTI) { unpack(new In(body)); continue; }
            Message m = new Message();
            m.type = t;
            m.head = new In(head);
            m.body = body;
            return m;
        }
    }

    private void unpack(In multi) throws IOException {
        byte[] d = multi.bytes(2);
        if (multi.num(1, 0) > 0) d = read(new GZIPInputStream(new ByteArrayInputStream(d)), MAX);
        ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        while (b.remaining() >= 4) {
            int n = b.getInt();
            if (n < 0 || n > b.remaining()) throw new IOException("bad message");
            byte[] p = new byte[n];
            b.get(p);
            waiting.add(p);
        }
    }

    private In call(String method, Out body) throws IOException {
        send(SERVICE_CALL, method, body, true);
        Message m = wait(SERVICE_ANSWER, true);
        int r = (int) m.head.num(13, 2);
        if (r != 1) throw new Refused(method, r);
        return new In(m.body);
    }

    // ---- sign in

    static final class SignIn {
        long client;
        byte[] request;
        /** The web address behind the QR code. The Steam app opens it too. */
        volatile String url;
        int seconds;
        /** Only for a sign-in with a password: the account's number and how it may be confirmed (2 code by e-mail, 3 code of the Steam app, 4 yes in the Steam app, 5 link in an e-mail). */
        long steamId;
        final List<Integer> ways = new ArrayList<>();
        /** Set when the player has confirmed. */
        String account, token;
    }

    SignIn begin(String device) throws IOException {
        In r = call("Authentication.BeginAuthSessionViaQR#1", new Out().sub(3, new Out().text(1, device).num(2, 1).num(3, ANDROID)).text(4, "Client"));
        SignIn s = new SignIn();
        s.client = r.num(1, 0);
        s.url = address(r.text(2));
        s.request = r.bytes(3);
        s.seconds = seconds(r.num(4, 0));
        return s;
    }

    private static int seconds(long f) { return f == 0 ? 5 : Math.max(2, Math.min(15, Math.round(Float.intBitsToFloat((int) f)))); }

    /** The caller wipes the password. Steam's result 5 means a wrong name or password, 84 too many tries. */
    SignIn begin(String account, char[] password, String device) throws IOException {
        In k = call("Authentication.GetPasswordRSAPublicKey#1", new Out().text(1, account));
        byte[] plain = null, secret;
        try {
            java.math.BigInteger mod = new java.math.BigInteger(k.text(1), 16), exp = new java.math.BigInteger(k.text(2), 16);
            if (mod.bitLength() < 2000) throw new IOException("bad key");
            ByteBuffer b = java.nio.charset.StandardCharsets.UTF_8.encode(java.nio.CharBuffer.wrap(password));
            plain = new byte[b.remaining()];
            b.get(plain);
            Arrays.fill(b.array(), (byte) 0);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, java.security.KeyFactory.getInstance("RSA").generatePublic(new java.security.spec.RSAPublicKeySpec(mod, exp)));
            secret = c.doFinal(plain);
        } catch (java.security.GeneralSecurityException | NumberFormatException e) { throw new IOException("bad key"); }
        finally { if (plain != null) Arrays.fill(plain, (byte) 0); }
        In r = call("Authentication.BeginAuthSessionViaCredentials#1", new Out().text(2, account).text(3, base64(secret)).num(4, k.num(3, 0)).num(7, 1).text(8, "Client")
                .sub(9, new Out().text(1, device).num(2, 1).num(3, ANDROID)));
        SignIn s = new SignIn();
        s.client = r.num(1, 0);
        s.request = r.bytes(2);
        s.seconds = seconds(r.num(3, 0));
        for (In w : r.subs(4)) s.ways.add((int) w.num(1, 0));
        s.steamId = r.num(5, 0);
        return s;
    }

    /** The code of the Steam app (way 3) or of Steam's e-mail (way 2). False: wrong code, the player can try again. */
    boolean code(SignIn s, String code) throws IOException {
        try { call("Authentication.UpdateAuthSessionWithSteamGuardCode#1", new Out().num(1, s.client).fixed64(2, s.steamId).text(3, code).num(4, s.ways.contains(3) ? 3 : 2)); return true; }
        catch (Refused e) { if (e.code == 65 || e.code == 88) return false; if (e.code == 29) return true; throw e; }
    }

    /** True when the player has confirmed the sign-in in the Steam app. */
    boolean poll(SignIn s) throws IOException {
        In r = call("Authentication.PollAuthSessionStatus#1", new Out().num(1, s.client).bytes(2, s.request));
        if (r.num(1, 0) != 0) s.client = r.num(1, 0);
        if (!r.text(2).isEmpty()) s.url = address(r.text(2));
        if (r.text(3).isEmpty()) return false;
        s.token = r.text(3);
        s.account = r.text(6);
        return true;
    }

    private static String address(String u) throws IOException { if (!u.startsWith("https://s.team/")) throw new IOException("bad sign-in address"); return u; }

    /** machine: 40 hex characters, made once by chance for this installation. It says nothing about the phone. */
    void logOn(String account, String token, String machine, String device) throws IOException {
        Out id = new Out();
        id.b.write(0); id.b.write(utf("MessageObject"), 0, 13); id.b.write(0);
        for (String k : new String[] {"BB3", "FF2", "3B3"}) { id.b.write(1); id.b.write(utf(k), 0, 3); id.b.write(0); id.b.write(utf(machine), 0, machine.length()); id.b.write(0); }
        id.b.write(8); id.b.write(8);
        // a number of its own, so that Steam on the player's PC in the same network stays logged on
        int own = RANDOM.nextInt();
        send(LOGON, null, new Out().num(1, PROTOCOL).num(2, own & 0xFFFFFFFFL).num(5, 1771).text(6, "english").num(7, ANDROID & 0xFFFFFFFFL).num(8, 1)
                .sub(11, new Out().fixed32(1, own)).bytes(30, id.done()).text(50, account).text(96, device).num(102, 1).text(108, token), false);
        Message m = wait(LOGON_ANSWER, false);
        In a = new In(m.body);
        int r = (int) a.num(1, 2);
        if (r != 1) throw new Refused("log on", r);
        beat = (int) Math.max(5, Math.min(60, a.num(2, 30)));
        steamId = m.head.num(1, steamId);
        session = (int) m.head.num(2, 0);
    }

    // ---- play time

    interface Play {
        /** The game is over, or the player does not want it any more. */
        boolean stop();
        /** The game is on the screen. */
        boolean playing();
    }

    /**
     * After logOn: keeps the connection and says which game runs, until p.stop(). Steam counts the time itself. While the account plays
     * on another computer it says nothing: that game must never be interrupted by the phone.
     */
    void play(Play p) throws IOException {
        final boolean[] blocked = {false};
        final IOException[] end = {null};
        socket.setSoTimeout((beat * 3 + 20) * 1000); // Steam answers our ping, so silence means a dead connection
        Thread reader = new Thread("steam reader") { @Override public void run() {
            try {
                while (true) {
                    Message m = next();
                    if (m.type == LOGGED_OFF) throw new Refused("logged off", (int) new In(m.body).num(1, 2));
                    if (m.type == PLAY_STATE) { boolean b = new In(m.body).num(2, 0) != 0; synchronized (end) { blocked[0] = b; } }
                }
            } catch (IOException e) { synchronized (end) { end[0] = e; } }
        } };
        reader.setDaemon(true);
        reader.start();
        boolean says = false;
        long start = System.nanoTime(), last = start;
        while (true) {
            boolean no;
            synchronized (end) { if (end[0] != null) throw end[0]; no = blocked[0]; }
            if (p.stop()) break;
            long now = System.nanoTime();
            // the first seconds: wait for Steam to say whether the account plays somewhere else
            boolean want = p.playing() && !no && now - start > 4_000_000_000L;
            if (want != says) { played(want); says = want; }
            if (now - last > beat * 1_000_000_000L) { send(HEARTBEAT, null, new Out(), false); frame(9, new byte[0]); last = now; }
            try { Thread.sleep(1000); } catch (InterruptedException e) { /* p.stop() knows */ }
        }
        if (says) played(false);
        send(LOG_OFF, null, new Out(), false);
    }

    private void played(boolean yes) throws IOException {
        Out o = new Out();
        if (yes) o.sub(1, new Out().fixed64(2, GAME));
        send(PLAYED, null, o.num(2, ANDROID & 0xFFFFFFFFL), false);
    }

    // ---- achievements

    static final class Achievement { String id, name, about; boolean hidden, locked, done; int stat, bit; }

    static final class Stats {
        long crc;
        final Map<Integer, Integer> values = new LinkedHashMap<>();
        final List<Achievement> list = new ArrayList<>();
        Achievement get(String id) { for (Achievement a : list) if (a.id.equals(id)) return a; return null; }
    }

    Stats stats() throws IOException {
        send(GET_STATS, null, new Out().fixed64(1, GAME).fixed64(4, steamId), true);
        In r = new In(wait(GET_STATS_ANSWER, true).body);
        int e = (int) r.num(2, 2);
        if (e != 1) throw new Refused("read achievements", e);
        Stats s = new Stats();
        s.crc = r.num(3, 0);
        for (In x : r.subs(5)) s.values.put((int) x.num(1, 0), (int) x.num(2, 0));
        fill(s, r.bytes(4));
        return s;
    }

    /** Which achievement is which bit stands in the game's own list, which Steam sends along. */
    static void fill(Stats s, byte[] schema) throws IOException {
        Map<String, Object> root = tree(schema);
        for (Object g : root.values()) for (Map.Entry<String, Object> stat : map(map(g).get("stats")).entrySet()) {
            if (!stat.getKey().matches("\\d{1,9}")) continue;
            int id = Integer.parseInt(stat.getKey());
            Integer now = s.values.get(id);
            for (Map.Entry<String, Object> bit : map(map(stat.getValue()).get("bits")).entrySet()) {
                Map<String, Object> m = map(bit.getValue()), d = map(m.get("display"));
                if (!bit.getKey().matches("\\d{1,2}") || !(m.get("name") instanceof String)) continue;
                Achievement a = new Achievement();
                a.id = (String) m.get("name"); a.stat = id; a.bit = Integer.parseInt(bit.getKey());
                if (a.bit > 31) continue;
                a.name = word(d.get("name")); a.about = word(d.get("desc"));
                a.hidden = "1".equals(String.valueOf(d.get("hidden")));
                a.locked = m.containsKey("permission");
                a.done = now != null && (now >>> a.bit & 1) != 0;
                s.list.add(a);
            }
        }
    }

    @SuppressWarnings("unchecked") private static Map<String, Object> map(Object o) { return o instanceof Map ? (Map<String, Object>) o : java.util.Collections.<String, Object>emptyMap(); }
    private static String word(Object o) { if (o instanceof String) return (String) o; Object e = map(o).get("english"); return e instanceof String ? (String) e : ""; }

    /** Steam's binary key values: 0 a group, 1 a text, 2 a number, 7 a long number, 8 the end of a group. */
    private static Map<String, Object> tree(byte[] d) throws IOException {
        try { return group(ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN), 0); } catch (java.nio.BufferUnderflowException e) { throw new IOException("bad achievement list"); }
    }
    private static Map<String, Object> group(ByteBuffer b, int deep) throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        if (deep > 20) throw new IOException("bad achievement list");
        while (b.hasRemaining()) {
            int t = b.get();
            if (t == 8) return m;
            String k = text(b);
            if (t == 0) m.put(k, group(b, deep + 1)); else if (t == 1) m.put(k, text(b)); else if (t == 2) m.put(k, b.getInt()); else if (t == 3) m.put(k, b.getFloat()); else if (t == 7 || t == 10) m.put(k, b.getLong());
            else throw new IOException("bad achievement list");
        }
        return m;
    }
    private static String text(ByteBuffer b) { int a = b.position(); while (b.get() != 0) { } return utf(Arrays.copyOfRange(b.array(), a, b.position() - 1)); }

    /** Only adds. What Steam has already stays, and nothing is ever taken away. */
    void unlock(Stats s, List<Achievement> more) throws IOException {
        Map<Integer, Integer> to = new LinkedHashMap<>();
        for (Achievement a : more) {
            Integer v = to.get(a.stat);
            if (v == null) v = s.values.get(a.stat);
            to.put(a.stat, (v == null ? 0 : v) | 1 << a.bit);
        }
        Out o = new Out().fixed64(1, GAME).fixed64(2, steamId).fixed64(3, steamId).num(4, s.crc).num(5, 0);
        for (Map.Entry<Integer, Integer> e : to.entrySet()) o.sub(6, new Out().num(1, e.getKey()).num(2, e.getValue() & 0xFFFFFFFFL));
        send(STORE_STATS, null, o, true);
        In r = new In(wait(STORE_STATS_ANSWER, true).body);
        int e = (int) r.num(2, 2);
        if (e != 1) throw new Refused("store achievements", e);
        if (!r.subs(4).isEmpty()) throw new Refused("store achievements", 8);
    }
}

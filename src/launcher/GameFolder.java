package local.signalisport.launcher;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The folder the player picked. Finds data.unity3d in it or up to three folders below. */
final class GameFolder implements Installer.Files {
    private static final class Entry { String id, name; boolean dir; }
    private final Context context;
    private final ContentResolver resolver;
    private final Uri tree;
    private String data;
    private final Map<String, String> banks = new HashMap<>();

    GameFolder(Context c, Uri tree) { context = c.getApplicationContext(); resolver = context.getContentResolver(); this.tree = tree; }

    /** False when the folder holds no PC version of the game. */
    boolean find() throws IOException {
        List<String> level = new ArrayList<>();
        level.add(DocumentsContract.getTreeDocumentId(tree));
        for (int depth = 0, seen = 0; depth < 4 && !level.isEmpty(); depth++) {
            List<String> next = new ArrayList<>();
            for (String id : level) {
                if (++seen > 400) return false;
                String d = null, s = null;
                for (Entry e : list(id)) {
                    if (e.dir) { if (e.name.equalsIgnoreCase("StreamingAssets")) s = e.id; next.add(e.id); }
                    else if (e.name.equalsIgnoreCase("data.unity3d")) d = e.id;
                }
                // the sound folder next to it tells the PC data folder from any other data.unity3d
                if (d != null && s != null) { data = d; for (Entry e : list(s)) if (!e.dir) banks.put(e.name, e.id); return true; }
            }
            level = next;
        }
        return false;
    }

    private List<Entry> list(String id) throws IOException {
        List<Entry> l = new ArrayList<>();
        Uri u = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
        try (Cursor c = resolver.query(u, new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE}, null, null, null)) {
            if (c == null) throw new IOException("the folder cannot be read");
            while (c.moveToNext()) { Entry e = new Entry(); e.id = c.getString(0); e.name = "" + c.getString(1); e.dir = Document.MIME_TYPE_DIR.equals(c.getString(2)); l.add(e); }
        } catch (RuntimeException e) { throw new IOException("the folder cannot be read: " + e.getMessage(), e); }
        return l;
    }

    @Override public FileChannel data() throws IOException {
        ParcelFileDescriptor fd = resolver.openFileDescriptor(DocumentsContract.buildDocumentUriUsingTree(tree, data), "r");
        if (fd == null || fd.getStatSize() <= 0) { if (fd != null) fd.close(); throw new IOException("the file is not stored on this phone"); }
        return new ParcelFileDescriptor.AutoCloseInputStream(fd).getChannel();
    }

    @Override public InputStream bank(String name) throws IOException {
        String id = banks.get(name);
        return id == null ? null : resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, id));
    }

    @Override public InputStream recipe() throws IOException { return context.getAssets().open("launcher/recipe.bin"); }
    @Override public InputStream bankList() throws IOException { return context.getAssets().open("launcher/banks.txt"); }
}

package local.signalisport.launcher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Lets the app the player picks in Android's share window read this one report file, and nothing else. */
public final class ReportProvider extends ContentProvider {
    static File file(Context c) { return new File(c.getCacheDir(), GameReport.NAME); }
    static Uri uri(Context c) { return Uri.parse("content://" + c.getPackageName() + ".report/" + GameReport.NAME); }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return "text/plain"; }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!uri(getContext()).equals(u) || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(getContext()), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri u, String[] columns, String where, String[] args, String order) {
        if (!uri(getContext()).equals(u)) return null;
        MatrixCursor c = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, 1);
        c.addRow(new Object[] {GameReport.NAME, file(getContext()).length()});
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}

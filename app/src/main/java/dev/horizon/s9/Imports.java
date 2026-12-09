package dev.horizon.s9;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Copying a file the owner picked (SAF) into a folder the app owns. */
final class Imports {
    private Imports() {}

    /** The picked file's own name, cleaned to something a Linux folder accepts. */
    static String name(Context c, Uri uri, String fallback) {
        String name = null;
        try (Cursor cursor = c.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) name = cursor.getString(index);
            }
        } catch (Exception ignored) {
            // Fall back to the URI's last segment.
        }
        if (name == null) {
            String path = uri.getLastPathSegment();
            if (path != null) name = path.substring(path.lastIndexOf('/') + 1);
        }
        if (name == null || name.trim().isEmpty()) name = fallback;
        name = name.replace('/', '_').replace('\\', '_').trim();
        if (name.equals(".") || name.equals("..")) name = fallback;
        return name;
    }

    /** Copies into `dir/name`, replacing it; returns the file, or throws with a readable reason. */
    static File copy(Context c, Uri uri, File dir, String name) throws Exception {
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File target = new File(dir, name);
        File temp = new File(dir, name + ".part");
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(temp)) {
            if (in == null) throw new IllegalStateException("the picker returned no file");
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
        if (!temp.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            throw new IllegalStateException("could not write " + target.getName());
        }
        return target;
    }
}

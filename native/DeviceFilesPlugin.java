package com.analog.player;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.*;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.*;

@CapacitorPlugin(name = "DeviceFiles")
public class DeviceFilesPlugin extends Plugin {
    private static final int RW = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

    @PluginMethod
    public void pick(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        i.addFlags(RW | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(call, i, "picked");
    }

    @ActivityCallback
    private void picked(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSArray files = new JSArray();
        Intent data = result.getData();
        if (data != null && data.getClipData() != null) {
            for (int k = 0; k < data.getClipData().getItemCount(); k++) add(files, data.getClipData().getItemAt(k).getUri());
        } else if (data != null && data.getData() != null) {
            add(files, data.getData());
        }
        JSObject out = new JSObject();
        out.put("files", files);
        call.resolve(out);
    }

    private void add(JSArray files, Uri uri) {
        try {
            getContext().getContentResolver().takePersistableUriPermission(uri, RW);
        } catch (SecurityException ignored) { }
        String name = uri.getLastPathSegment();
        try (Cursor c = getContext().getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        }
        JSObject f = new JSObject();
        f.put("uri", uri.toString());
        f.put("name", name);
        files.put(f);
    }

    @PluginMethod
    public void commit(PluginCall call) {
        try (InputStream in = new FileInputStream(new File(getContext().getCacheDir(), call.getString("name")));
             OutputStream out = getContext().getContentResolver().openOutputStream(Uri.parse(call.getString("uri")), "wt")) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            call.resolve();
        } catch (Exception e) {
            call.reject("write failed", e);
        }
    }
}

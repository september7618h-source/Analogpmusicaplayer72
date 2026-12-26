package com.analog.player;

import android.content.Intent;
import android.database.Cursor;
import android.media.MediaRouter2;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.OpenableColumns;
import androidx.activity.result.ActivityResult;
import androidx.core.content.FileProvider;
import com.getcapacitor.*;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;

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

    // Папка с музыкой: выбирается целиком, вместе с вложенными папками
    @PluginMethod
    public void pickFolder(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(RW | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(call, i, "pickedFolder");
    }

    @ActivityCallback
    private void pickedFolder(PluginCall call, ActivityResult result) {
        if (call == null) return;
        Intent data = result.getData();
        Uri tree = data == null ? null : data.getData();
        if (tree == null) {
            JSObject out = new JSObject();
            out.put("files", new JSArray());
            call.resolve(out);
            return;
        }
        try {
            getContext().getContentResolver().takePersistableUriPermission(tree, RW);
        } catch (SecurityException ignored) { }
        // Большая папка читается долго, поэтому не в главном потоке
        new Thread(() -> {
            try {
                JSArray files = new JSArray();
                walk(files, tree, DocumentsContract.getTreeDocumentId(tree), "");
                JSObject out = new JSObject();
                out.put("files", files);
                call.resolve(out);
            } catch (Exception e) {
                call.reject("folder read failed", e);
            }
        }).start();
    }

    private void walk(JSArray files, Uri tree, String id, String dir) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
        String[] columns = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE};
        try (Cursor c = getContext().getContentResolver().query(children, columns, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String child = c.getString(0), name = c.getString(1);
                if (name == null || name.startsWith(".")) continue;
                if (Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                    walk(files, tree, child, dir + "/" + name);
                } else {
                    JSObject f = new JSObject();
                    f.put("uri", DocumentsContract.buildDocumentUriUsingTree(tree, child).toString());
                    f.put("name", name);
                    f.put("dir", dir);
                    files.put(f);
                }
            }
        }
    }

    // Название устройства, на которое сейчас идёт звук
    @PluginMethod
    public void current(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            android.media.MediaRouter router = (android.media.MediaRouter)
                    getContext().getSystemService(android.content.Context.MEDIA_ROUTER_SERVICE);
            CharSequence name = router.getSelectedRoute(android.media.MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
                    .getName(getContext());
            JSObject out = new JSObject();
            out.put("name", name == null ? "" : name.toString());
            call.resolve(out);
        });
    }

    @PluginMethod
    public void output(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            if (Build.VERSION.SDK_INT >= 34 && MediaRouter2.getInstance(getContext()).showSystemOutputSwitcher()) {
                call.resolve();
                return;
            }
            try {
                Intent panel = new Intent("com.android.settings.panel.action.MEDIA_OUTPUT");
                panel.putExtra("com.android.settings.panel.extra.PACKAGE_NAME", getContext().getPackageName());
                getActivity().startActivity(panel);
                call.resolve();
            } catch (Exception e) {
                try {
                    getActivity().startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
                    call.resolve();
                } catch (Exception x) {
                    call.reject("no output switcher", x);
                }
            }
        });
    }

    @PluginMethod
    public void busy(PluginCall call) {
        Intent service = new Intent(getContext(), ImportService.class);
        try {
            if (!call.getBoolean("on", false)) getContext().stopService(service);
            else if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(service);
            else getContext().startService(service);
            call.resolve();
        } catch (Exception e) {
            call.reject("service failed", e);
        }
    }

    // Обновление: APK скачивается в кэш и передаётся системному установщику
    private volatile boolean loading;

    @PluginMethod
    public void installApk(PluginCall call) {
        String url = call.getString("url"), version = call.getString("version");
        if (url == null || version == null || loading) {
            call.reject("busy or bad request");
            return;
        }
        loading = true;
        new Thread(() -> {
            try {
                File apk = new File(getContext().getCacheDir(), "update-" + version + ".apk");
                if (!apk.exists()) download(url, apk);
                if (Build.VERSION.SDK_INT >= 26 && !getContext().getPackageManager().canRequestPackageInstalls()) {
                    Intent allow = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getContext().getPackageName()));
                    getActivity().startActivity(allow);
                    call.reject("permission needed", "PERMISSION");
                    return;
                }
                Uri uri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", apk);
                Intent install = new Intent(Intent.ACTION_VIEW);
                install.setDataAndType(uri, "application/vnd.android.package-archive");
                install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                getActivity().startActivity(install);
                call.resolve();
            } catch (Exception e) {
                call.reject(String.valueOf(e.getMessage()), e);
            } finally {
                loading = false;
            }
        }).start();
    }

    private void download(String url, File apk) throws IOException {
        // Старые установщики больше не нужны
        File[] old = getContext().getCacheDir().listFiles((dir, name) -> name.startsWith("update-"));
        if (old != null) for (File f : old) f.delete();
        File part = new File(apk.getPath() + ".part");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            long total = c.getContentLength(), done = 0;
            int shown = -1;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    done += n;
                    int percent = total > 0 ? (int) (done * 100 / total) : 0;
                    if (percent != shown) {
                        shown = percent;
                        JSObject p = new JSObject();
                        p.put("percent", percent);
                        notifyListeners("apk", p);
                    }
                }
            }
            if (total > 0 && done != total) throw new IOException("download incomplete");
            if (!part.renameTo(apk)) throw new IOException("cannot save APK");
        } finally {
            c.disconnect();
        }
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

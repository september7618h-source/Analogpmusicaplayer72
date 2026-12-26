package com.analog.player;

import android.appwidget.AppWidgetManager;
import android.content.*;
import android.os.Build;
import android.util.Base64;
import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.FileOutputStream;

@CapacitorPlugin(name = "PlayerWidget")
public class WidgetPlugin extends Plugin {
    static WidgetPlugin live;

    @Override
    public void load() { live = this; }

    @Override
    protected void handleOnDestroy() { live = null; }

    void control(String action) {
        JSObject o = new JSObject();
        o.put("action", action);
        notifyListeners("control", o);
    }

    @PluginMethod
    public void update(PluginCall call) {
        try (FileOutputStream out = getContext().openFileOutput("widget.png", Context.MODE_PRIVATE)) {
            out.write(Base64.decode(call.getString("png"), Base64.DEFAULT));
        } catch (Exception e) {
            call.reject(e.getMessage());
            return;
        }
        PlayerWidget.draw(getContext());
        call.resolve();
    }

    @PluginMethod
    public void pin(PluginCall call) {
        AppWidgetManager m = AppWidgetManager.getInstance(getContext());
        if (Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported()) {
            m.requestPinAppWidget(new ComponentName(getContext(), PlayerWidget.class), null, null);
            call.resolve();
        } else call.reject("unsupported");
    }
}

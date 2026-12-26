package com.analog.player;

import android.os.Bundle;
import android.util.TypedValue;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.view.View;
import android.widget.RemoteViews;
import java.io.File;

public class PlayerWidget extends AppWidgetProvider {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (a != null && a.startsWith("analog.")) {
            if (WidgetPlugin.live != null) WidgetPlugin.live.control(a.substring(7));
        } else super.onReceive(c, i);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { draw(c); }

    // Пользователь изменил размер виджета
    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) { draw(c); }

    static void draw(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.player_widget);
        Bitmap b = BitmapFactory.decodeFile(new File(c.getFilesDir(), "widget.png").getPath());
        if (b != null) {
            v.setImageViewBitmap(R.id.w_img, b);
            v.setViewVisibility(R.id.w_empty, View.GONE);
        }
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        for (int id : new int[]{R.id.w_art, R.id.w_text, R.id.w_empty}) v.setOnClickPendingIntent(id, open);
        v.setOnClickPendingIntent(R.id.w_shuf, send(c, "shuf"));
        v.setOnClickPendingIntent(R.id.w_rep, send(c, "rep"));
        v.setOnClickPendingIntent(R.id.w_prev, send(c, "prev"));
        v.setOnClickPendingIntent(R.id.w_play, send(c, "play"));
        v.setOnClickPendingIntent(R.id.w_next, send(c, "next"));
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        boolean wide = c.getResources().getConfiguration().orientation == 2;
        for (int id : m.getAppWidgetIds(new ComponentName(c, PlayerWidget.class))) {
            Bundle o = m.getAppWidgetOptions(id);
            float w = dp(c, o.getInt(wide ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH));
            float h = dp(c, o.getInt(wide ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT));
            // картинка 1.8:1 не растягивается, поэтому зоны нажатия сдвигаются вслед за ней
            int x = 0, y = 0;
            if (b != null && w > 0 && h > 0) {
                x = Math.max(0, Math.round((w - h * 1.8f) / 2));
                y = Math.max(0, Math.round((h - w / 1.8f) / 2));
            }
            v.setViewPadding(R.id.w_zones, x, y, x, y);
            m.updateAppWidget(id, v);
        }
    }

    private static float dp(Context c, int value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, c.getResources().getDisplayMetrics());
    }

    private static PendingIntent send(Context c, String what) {
        Intent i = new Intent(c, PlayerWidget.class).setAction("analog." + what);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}

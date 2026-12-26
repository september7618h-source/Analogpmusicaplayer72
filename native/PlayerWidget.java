package com.analog.player;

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
        AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, PlayerWidget.class), v);
    }

    private static PendingIntent send(Context c, String what) {
        Intent i = new Intent(c, PlayerWidget.class).setAction("analog." + what);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}

package com.tareas.notif;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.View;
import android.widget.RemoteViews;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.Map;

/* Proveedor del widget: pinta las lineas de hoy y el boton rojo de voz (v1.10.16).
   Los recursos se resuelven por nombre (los plugins no ven la R de la app). */
public class WidgetProvider extends AppWidgetProvider {

    private static final int FILAS = 5;
    private static final Map<String, Integer> IDS = new HashMap<String, Integer>();

    private static int id(Context ctx, String tipo, String nombre) {
        String k = tipo + "/" + nombre;
        Integer v = IDS.get(k);
        if (v != null) return v.intValue();
        int r = ctx.getResources().getIdentifier(nombre, tipo, ctx.getPackageName());
        IDS.put(k, Integer.valueOf(r));
        return r;
    }

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        pintar(ctx);
    }

    public static void pintar(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            if (mgr == null) return;
            ComponentName cn = new ComponentName(ctx, WidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) return;
            SharedPreferences p = ctx.getSharedPreferences("gt_widget", Context.MODE_PRIVATE);
            RemoteViews v = new RemoteViews(ctx.getPackageName(), id(ctx, "layout", "widget"));

            String cuando = "";
            String acento = "#4CAF50";
            JSONArray lineas = new JSONArray();
            try {
                JSONObject d = new JSONObject(p.getString("datos", "{}"));
                cuando = d.optString("cuando", "");
                if (d.has("acento")) acento = d.optString("acento", acento);
                lineas = d.optJSONArray("lineas");
                if (lineas == null) lineas = new JSONArray();
            } catch (Throwable t) { }

            v.setTextViewText(id(ctx, "id", "w_titulo"), cuando);
            try { v.setTextColor(id(ctx, "id", "w_titulo"), Color.parseColor(acento)); } catch (Throwable t) { }

            if (lineas.length() == 0) { /* v1.10.20: sin datos no se queda vacio-feo */
                v.setTextViewText(id(ctx, "id", "w_titulo"), "Organizador");
                v.setViewVisibility(id(ctx, "id", "w_f0"), View.VISIBLE);
                v.setViewVisibility(id(ctx, "id", "w_c0"), View.GONE);
                v.setTextViewText(id(ctx, "id", "w_h0"), "");
                v.setTextViewText(id(ctx, "id", "w_t0"), "Abre la app para cargar tus tareas de hoy");
            }
            for (int i = (lineas.length() == 0 ? 1 : 0); i < FILAS; i++) {
                int f = id(ctx, "id", "w_f" + i);
                int h = id(ctx, "id", "w_h" + i);
                int t = id(ctx, "id", "w_t" + i);
                int c = id(ctx, "id", "w_c" + i);
                JSONObject l = (i < lineas.length()) ? lineas.optJSONObject(i) : null;
                if (l == null) {
                    v.setViewVisibility(f, View.GONE);
                    continue;
                }
                v.setViewVisibility(f, View.VISIBLE);
                v.setViewVisibility(c, View.VISIBLE); /* v1.10.20: reponer el check si el estado vacio lo oculto */
                v.setTextViewText(h, l.optString("h", ""));
                String txt = l.optString("t", "");
                if (l.optBoolean("hecha")) txt = "\u2714 " + txt;
                v.setTextViewText(t, txt);
                int col = Color.parseColor("#FFFFFF");
                try { col = Color.parseColor(l.optString("c", "#FFFFFF")); } catch (Throwable t2) { }
                v.setTextColor(t, col);
                long idT = l.optLong("id", 0);
                v.setOnClickPendingIntent(c, toggle(ctx, idT));
            }

            PendingIntent voz = vozPend(ctx);
            if (voz != null) {
                v.setOnClickPendingIntent(id(ctx, "id", "w_voz"), voz);
            }
            PendingIntent abrir = abrirPend(ctx);
            if (abrir != null) {
                v.setOnClickPendingIntent(id(ctx, "id", "w_titulo"), abrir);
            }

            mgr.updateAppWidget(ids, v);
        } catch (Throwable t) { }
    }

    private static PendingIntent toggle(Context ctx, long id) {
        Intent i = new Intent(ctx, WidgetTarea.class);
        i.setAction("cdp.WTOG");
        i.putExtra("id", id);
        int rc = (int) (1000 + id);
        return PendingIntent.getBroadcast(ctx, rc, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /* boton rojo: avisa por broadcast (bandera para la app) y abre la app */
    private static PendingIntent vozPend(Context ctx) {
        Intent i = new Intent(ctx, WidgetTarea.class);
        i.setAction("cdp.WVOZ");
        return PendingIntent.getBroadcast(ctx, 77, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /* tocar el titulo abre la app normal (sin voz) */
    private static PendingIntent abrirPend(Context ctx) {
        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
        if (i == null) return null;
        return PendingIntent.getActivity(ctx, 78, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}

package com.tareas.notif;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.speech.RecognizerIntent;
import org.json.JSONArray;
import java.util.ArrayList;

/* Receptor del widget: guarda el toggle tocado y la peticion de voz (v1.10.16).
   v1.10.20: el boton rojo abre el dialogo de voz DEL SISTEMA sin abrir la app;
   lo dicho vuelve por cdp.WTEX, se guarda y la app lo agenda. */
public class WidgetTarea extends BroadcastReceiver {

    @Override
    public void onReceive(Context ctx, Intent i) {
        try {
            String a = i.getAction();
            SharedPreferences p = ctx.getSharedPreferences("gt_widget", Context.MODE_PRIVATE);
            if ("cdp.WTOG".equals(a)) {
                long id = i.getLongExtra("id", 0);
                if (id > 0) {
                    JSONArray arr;
                    try { arr = new JSONArray(p.getString("toggles", "[]")); }
                    catch (Throwable t) { arr = new JSONArray(); }
                    arr.put(id);
                    if (arr.length() > 20) {
                        JSONArray rec = new JSONArray();
                        for (int k = arr.length() - 20; k < arr.length(); k++) rec.put(arr.opt(k));
                        arr = rec;
                    }
                    p.edit().putString("toggles", arr.toString()).apply();
                }
            } else if ("cdp.WVOZ".equals(a)) {
                /* v1.10.29: el dialogo de voz de Google fallaba mucho (RESULT_NO_MATCH sin disparar el PendingIntent
                   => «No entendí» y nada mas, reportado por Manuel incluso con internet). La ruta que SI funciona
                   es el dictado DENTRO de la app (plugin de Notificaciones con EXTRA_PREFER_OFFLINE). Abirmos la app
                   SIEMPRE y la app pide el dictado sola (voz_pide -> widgetVoz). */
                p.edit().putLong("voz_pide", System.currentTimeMillis()).apply();
                abrirApp(ctx);
            } else if ("cdp.WTEX".equals(a)) { /* v1.10.20: resultado del dialogo del sistema */
                ArrayList<String> res = i.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                String txt = (res != null && !res.isEmpty()) ? String.valueOf(res.get(0)) : "";
                if (!txt.isEmpty()) {
                    p.edit().putString("voz_texto", txt).putLong("voz_pide", System.currentTimeMillis()).apply();
                    abrirApp(ctx); /* la app lee vozTexto y agenda lo dicho */
                } else { /* v1.10.26: el dialogo no devolvio nada (sin red, cancelado): abrir la app igual para dictar ahi */
                    p.edit().putLong("voz_pide", System.currentTimeMillis()).apply();
                    abrirApp(ctx);
                }
            }
        } catch (Throwable t) { }
    }

    private static void abrirApp(Context ctx) {
        try {
            Intent app = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
            if (app != null) {
                app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(app);
            }
        } catch (Throwable t) { }
    }
}

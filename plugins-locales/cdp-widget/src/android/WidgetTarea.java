package com.tareas.notif;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONArray;

/* Receptor del widget: guarda el toggle tocado y la peticion de voz (v1.10.16). */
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
                p.edit().putLong("voz_pide", System.currentTimeMillis()).apply();
                Intent app = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
                if (app != null) {
                    app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { ctx.startActivity(app); } catch (Throwable t) { }
                }
            }
        } catch (Throwable t) { }
    }
}

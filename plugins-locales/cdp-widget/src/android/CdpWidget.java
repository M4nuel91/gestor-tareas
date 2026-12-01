package com.tareas.notif;

import org.apache.cordova.CordovaPlugin;
import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaArgs;
import org.json.JSONArray;
import android.content.Context;
import android.content.SharedPreferences;

/* Widget del escritorio: tareas de hoy + boton ROJO para hablar a Byte sin entrar
   a la app. Recreado y ampliado para el repo nuevo (v1.10.16). */
public class CdpWidget extends CordovaPlugin {

    @Override
    public boolean execute(String accion, CordovaArgs args, final CallbackContext cb) {
        final Context ctx = cordova.getContext();
        if ("actualizar".equals(accion)) {
            try {
                String json = args.optString(0);
                SharedPreferences p = ctx.getSharedPreferences("gt_widget", Context.MODE_PRIVATE);
                p.edit().putString("datos", json).apply();
                WidgetProvider.pintar(ctx);
                cb.success("ok");
            } catch (Throwable e) { cb.error(String.valueOf(e)); }
            return true;
        }
        if ("intent".equals(accion)) {
            SharedPreferences p = ctx.getSharedPreferences("gt_widget", Context.MODE_PRIVATE);
            String q = p.getString("toggles", "[]");
            String primero = "";
            try {
                JSONArray a = new JSONArray(q);
                if (a.length() > 0) {
                    primero = String.valueOf(a.opt(0));
                    JSONArray rest = new JSONArray();
                    for (int i = 1; i < a.length(); i++) rest.put(a.opt(i));
                    p.edit().putString("toggles", rest.toString()).apply();
                }
            } catch (Throwable e) { }
            cb.success(primero);
            return true;
        }
        if ("voz".equals(accion)) {
            SharedPreferences p = ctx.getSharedPreferences("gt_widget", Context.MODE_PRIVATE);
            long t = p.getLong("voz_pide", 0);
            String r = "";
            if (t > 0) { r = "1"; p.edit().putLong("voz_pide", 0).apply(); }
            cb.success(r);
            return true;
        }
        return false;
    }
}

package com.tareas.cuenta;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/* Actividad translucida que recibe el redirect de Google
   (com.mitienda.pos.tareas:/oauth2redirect?code=...), guarda el URI y se cierra
   sola, devolviendo al usuario a la app. Recreada para el repo nuevo (v1.10.16). */
public class CuentaActivity extends Activity {

    private static volatile String pendiente = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        guardar(getIntent());
        try { finish(); } catch (Throwable t) { }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        guardar(intent);
        try { finish(); } catch (Throwable t) { }
    }

    private void guardar(Intent i) {
        if (i == null) return;
        Uri u = i.getData();
        if (u != null) {
            String s = u.toString();
            if (s != null && !s.isEmpty()) pendiente = s;
        }
    }

    /* el plugin lo pide una sola vez y se limpia */
    public static String tomarPendiente() {
        String p = pendiente;
        pendiente = null;
        return p;
    }
}

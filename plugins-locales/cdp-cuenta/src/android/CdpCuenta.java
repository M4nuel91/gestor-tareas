package com.tareas.cuenta;

import org.apache.cordova.CordovaPlugin;
import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaArgs;
import android.content.Intent;
import android.net.Uri;

/* v1.10.9: conector de cuenta (Google OAuth). Abre el navegador con la URL de
   permiso y guarda el redirect que vuelve por com.mitienda.pos.tareas:/oauth2redirect.
   Todo queda en el telefono. Recreado para el repo nuevo (v1.10.16). */
public class CdpCuenta extends CordovaPlugin {

    @Override
    public boolean execute(String accion, CordovaArgs args, final CallbackContext cb) {
        if ("oauth".equals(accion)) {
            final String url = args.optString(0);
            if (url == null || url.isEmpty()) { cb.error("url vacia"); return true; }
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                cordova.getActivity().startActivity(i);
                cb.success("ok");
            } catch (Throwable e) {
                cb.error("no pude abrir el navegador: " + e);
            }
            return true;
        }
        if ("pendiente".equals(accion)) {
            String u = CuentaActivity.tomarPendiente();
            cb.success(u == null ? "" : u);
            return true;
        }
        return false;
    }
}

package com.tareas.upd;

import org.apache.cordova.CordovaPlugin;
import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaArgs;
import org.apache.cordova.PluginResult;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import androidx.core.content.FileProvider;

/* v1.8.0: actualizador automatico (GitHub Releases). Recreado para el repo nuevo
   (v1.10.16): apunta a M4nuel91/gestor-tareas. */
public class Actualizador extends CordovaPlugin {

    private static final String REPO = "M4nuel91/gestor-tareas";

    @Override
    public boolean execute(String accion, CordovaArgs args, final CallbackContext cb) {
        if ("buscar".equals(accion)) {
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try {
                        JSONObject rel = getJson("https://api.github.com/repos/" + REPO + "/releases/latest");
                        if (rel == null) { cb.success(""); return; }
                        String tag = rel.optString("tag_name", "");
                        String apk = "", primero = ""; /* v1.10.16b: preferir el asset Gestor-de-Tareas-*.apk (ignora ficheros intermedios sin firmar) */
                        org.json.JSONArray assets = rel.optJSONArray("assets");
                        if (assets != null) {
                            for (int i = 0; i < assets.length(); i++) {
                                JSONObject a = assets.optJSONObject(i);
                                if (a == null) continue;
                                String n = a.optString("name", "");
                                String u2 = a.optString("browser_download_url", "");
                                if (n.endsWith(".apk") && primero.isEmpty()) primero = u2;
                                if (n.startsWith("Gestor-de-Tareas") && n.endsWith(".apk")) { apk = u2; break; }
                            }
                        }
                        if (apk.isEmpty()) apk = primero;
                        if (tag.isEmpty() || apk.isEmpty()) { cb.success(""); return; }
                        JSONObject out = new JSONObject();
                        out.put("tag", tag);
                        out.put("apk", apk);
                        out.put("nombre", rel.optString("name", tag));
                        cb.success(out.toString());
                    } catch (Throwable e) {
                        try { cb.success(""); } catch (Throwable ignored) { }
                    }
                }
            });
            return true;
        }
        if ("descargar".equals(accion)) {
            final String url = args.optString(0);
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try {
                        File dir = new File(cordova.getContext().getCacheDir(), "compartir");
                        if (!dir.exists()) dir.mkdirs();
                        File out = new File(dir, "actualizacion.apk");
                        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                        c.setConnectTimeout(20000);
                        c.setReadTimeout(60000);
                        c.setInstanceFollowRedirects(true);
                        c.setRequestProperty("User-Agent", "Gestor-de-Tareas");
                        c.connect();
                        long total = c.getContentLength();
                        InputStream in = c.getInputStream();
                        FileOutputStream fo = new FileOutputStream(out);
                        byte[] buf = new byte[16384];
                        long hechos = 0;
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            fo.write(buf, 0, n);
                            hechos += n;
                            if (total > 0) {
                                int pct = (int) Math.min(99, (hechos * 100) / total);
                                enviar(cb, "{\"p\":" + pct + "}");
                            }
                        }
                        fo.close();
                        in.close();
                        /* copia a Descargas (MediaStore en 29+; archivo directo antes) */
                        try { copiarADescargas(out); } catch (Throwable ignored) { }
                        Uri uri = FileProvider.getUriForFile(cordova.getContext(),
                                cordova.getContext().getPackageName() + ".cdpnotif", out);
                        enviar(cb, "{\"fin\":1,\"uri\":\"" + uri.toString() + "\"}");
                    } catch (Throwable e) {
                        cb.error("descarga fallo: " + e);
                    }
                }
            });
            return true;
        }
        if ("instalar".equals(accion)) {
            final String uri = args.optString(0);
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(Uri.parse(uri), "application/vnd.android.package-archive");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                cordova.getActivity().startActivity(i);
                cb.success("ok");
            } catch (Throwable e) {
                cb.error("instalador no abrio: " + e);
            }
            return true;
        }
        return false;
    }

    private void enviar(CallbackContext cb, String json) {
        PluginResult r = new PluginResult(PluginResult.Status.OK, json);
        r.setKeepCallback(true);
        cb.sendPluginResult(r);
    }

    private JSONObject getJson(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "Gestor-de-Tareas");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        InputStream in = c.getInputStream();
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new JSONObject(new String(bo.toByteArray(), StandardCharsets.UTF_8));
    }

    private void copiarADescargas(File src) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, "Gestor-de-Tareas-actualizacion.apk");
            cv.put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive");
            Uri u = cordova.getContext().getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (u == null) return;
            OutputStream os = cordova.getContext().getContentResolver().openOutputStream(u);
            InputStream is = new java.io.FileInputStream(src);
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
            os.close();
            is.close();
        } else {
            File d = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (d != null) {
                if (!d.exists()) d.mkdirs();
                File dst = new File(d, "Gestor-de-Tareas-actualizacion.apk");
                java.io.FileInputStream is = new java.io.FileInputStream(src);
                FileOutputStream os = new FileOutputStream(dst);
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                os.close();
                is.close();
            }
        }
    }
}

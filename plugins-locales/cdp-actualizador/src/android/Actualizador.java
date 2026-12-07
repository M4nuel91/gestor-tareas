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
                    } catch (Throwable eApi) {
                        /* v1.10.19: plan B sin api.github.com — github.com/.../releases/latest redirige a /tag/vX.Y.Z-ci */
                        try {
                            String tag = tagPorRedirect();
                            if (tag == null || tag.isEmpty()) { cb.error(porque(eApi)); return; }
                            String ver = tag.endsWith("-ci") ? tag.substring(0, tag.length() - 3) : tag; /* v1.10.19: el tag v1.10.18-ci -> fichero ...-v1.10.18-debug.apk */
                            String apkUrl = "https://github.com/" + REPO + "/releases/download/" + tag + "/Gestor-de-Tareas-" + ver + "-debug.apk";
                            HttpURLConnection ch = (HttpURLConnection) new URL(apkUrl).openConnection();
                            ch.setRequestMethod("HEAD");
                            ch.setConnectTimeout(15000);
                            ch.setReadTimeout(30000);
                            ch.setRequestProperty("User-Agent", "Gestor-de-Tareas");
                            int code = ch.getResponseCode();
                            ch.disconnect();
                            if (code < 200 || code >= 300) { cb.success(""); return; }
                            JSONObject out = new JSONObject();
                            out.put("tag", tag);
                            out.put("apk", apkUrl);
                            out.put("nombre", "Encontrada por plan B (sin api.github.com): " + tag);
                            cb.success(out.toString());
                        } catch (Throwable e2) {
                            try { cb.error(porque(eApi)); } catch (Throwable ignored) { }
                        }
                    }
                }
            });
            return true;
        }
        if ("limpiar".equals(accion)) { /* v1.10.46: borrar las APK de actualizaciones viejas (Descargas + cache) para no llenar el telefono */
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    int n = 0;
                    try { n = limpiarDescargas(); } catch (Throwable ignored) { }
                    try { cb.success(String.valueOf(n)); } catch (Throwable ignored) { }
                }
            });
            return true;
        }
        if ("descargar".equals(accion)) {
            final String url = args.optString(0);
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    /* v1.10.22: mismo mecanismo que la v1.8.0 original (la que funcionaba): descargar
                       DIRECTO a Descargas (MediaStore) y devolver ESA URI del sistema al instalador.
                       Fallback: si MediaStore falla, caché + FileProvider como venía haciéndose. */
                    Uri msUri = null;
                    try { limpiarDescargas(); } catch (Throwable ignored) { } /* v1.10.46: ANTES de descargar, borrar las APK viejas (asi nunca se duplican) */
                    try {
                        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                        c.setConnectTimeout(20000);
                        c.setReadTimeout(60000);
                        c.setInstanceFollowRedirects(true);
                        c.setRequestProperty("User-Agent", "Gestor-de-Tareas");
                        c.connect();
                        long total = c.getContentLength();
                        InputStream in = c.getInputStream();

                        OutputStream os = null;
                        File out = null;
                        if (Build.VERSION.SDK_INT >= 29) {
                            try {
                                ContentValues cv = new ContentValues();
                                cv.put(MediaStore.Downloads.DISPLAY_NAME, "Gestor-de-Tareas-actualizacion.apk");
                                cv.put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive");
                                msUri = cordova.getContext().getContentResolver().insert(
                                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                                if (msUri != null) os = cordova.getContext().getContentResolver().openOutputStream(msUri);
                            } catch (Throwable ignored) { msUri = null; os = null; }
                        }
                        if (os == null) {
                            File dir = new File(cordova.getContext().getCacheDir(), "compartir");
                            if (!dir.exists()) dir.mkdirs();
                            out = new File(dir, "actualizacion.apk");
                            os = new FileOutputStream(out);
                        }
                        byte[] buf = new byte[16384];
                        long hechos = 0;
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            os.write(buf, 0, n);
                            hechos += n;
                            if (total > 0) {
                                int pct = (int) Math.min(99, (hechos * 100) / total);
                                enviar(cb, "{\"p\":" + pct + "}");
                            }
                        }
                        os.flush();
                        os.close();
                        in.close();

                        String uri;
                        if (msUri != null) {
                            uri = msUri.toString(); /* URI del sistema (MediaProvider): el instalador la lee sin líos */
                        } else {
                            try { copiarADescargas(out); } catch (Throwable ignored) { }
                            uri = FileProvider.getUriForFile(cordova.getContext(),
                                    cordova.getContext().getPackageName() + ".cdpnotif", out).toString();
                        }
                        enviar(cb, "{\"fin\":1,\"uri\":\"" + uri + "\"}");
                    } catch (Throwable e) {
                        if (msUri != null) { /* limpiar la descarga parcial de Descargas */
                            try { cordova.getContext().getContentResolver().delete(msUri, null, null); } catch (Throwable ignored) { }
                        }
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

    /* v1.10.46: borra TODAS las APK de actualizacion que quedaron de descargas anteriores
       (el MediaStore NO sobreescribe: cada descarga con el mismo nombre creaba copias " (1)", " (2)"...
       y se llenaba el telefono). Tambien borra la copia de la cache interna. */
    private int limpiarDescargas() {
        int n = 0;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.database.Cursor cu = null;
                try {
                    cu = cordova.getContext().getContentResolver().query(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            new String[]{MediaStore.MediaColumns._ID},
                            MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?",
                            new String[]{"Gestor-de-Tareas%"}, null);
                    while (cu != null && cu.moveToNext()) {
                        long id = cu.getLong(0);
                        Uri u = android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id);
                        try { if (cordova.getContext().getContentResolver().delete(u, null, null) > 0) n++; } catch (Throwable ignored) { }
                    }
                } finally {
                    try { if (cu != null) cu.close(); } catch (Throwable ignored) { }
                }
            } else {
                File d = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (d != null) {
                    File[] fs = d.listFiles();
                    if (fs != null) {
                        for (File f : fs) {
                            try { if (f.getName().startsWith("Gestor-de-Tareas") && f.delete()) n++; } catch (Throwable ignored) { }
                        }
                    }
                }
            }
        } catch (Throwable ignored) { }
        try {
            File c = new File(cordova.getContext().getCacheDir(), "compartir");
            File[] cf = c.listFiles();
            if (cf != null) {
                for (File f : cf) {
                    try { if (f.getName().endsWith(".apk") && f.delete()) n++; } catch (Throwable ignored) { }
                }
            }
        } catch (Throwable ignored) { }
        return n;
    }

    private void enviar(CallbackContext cb, String json) {
        PluginResult r = new PluginResult(PluginResult.Status.OK, json);
        r.setKeepCallback(true);
        cb.sendPluginResult(r);
    }

    /* v1.10.19: sigue la redirección de github.com/REPO/releases/latest y saca el tag de la URL final */
    private String tagPorRedirect() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://github.com/" + REPO + "/releases/latest").openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "Gestor-de-Tareas");
            InputStream in = c.getInputStream();
            in.close();
            String fin = c.getURL().toString();
            int i = fin.lastIndexOf("/tag/");
            if (i < 0) return "";
            return fin.substring(i + 5);
        } catch (Throwable e) { return ""; }
    }

    /* v1.10.19: motivo legible del fallo, para que la app lo muestre en Ajustes */
    private String porque(Throwable e) {
        try {
            String m = String.valueOf(e);
            if (m.contains("403")) return "GitHub devolvió 403 (bloqueado desde tu país o red)";
            if (m.contains("404")) return "GitHub devolvió 404 (sin releases)";
            if (m.contains("UnknownHost") || m.contains("Unable to resolve")) return "sin conexión (no resuelve github.com)";
            if (m.contains("timeout") || m.contains("Timeout")) return "sin conexión (tiempo agotado)";
            if (m.contains("Network is unreachable") || m.contains("onnection")) return "sin conexión";
            return m.length() > 90 ? m.substring(0, 90) : m;
        } catch (Throwable e2) { return "error desconocido"; }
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

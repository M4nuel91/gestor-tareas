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
                /* v1.10.35: dictar EN SECRETO desde el widget (SpeechRecognizer sin abrir la app): lo dicho
                   queda en voz_texto, la app se abre unos segundos SOLO para guardar y se mete al fondo sola
                   (cdpWidget.minimizar). Si el reconocimiento de fondo falla -> ruta vieja (abrir y dictar dentro). */
                final PendingResult pr = goAsync();
                dictarFondo(ctx, p, 0, pr);
            } else if ("cdp.WTEX".equals(a)) { /* v1.10.20: resultado del dialogo del sistema */
                ArrayList<String> res = i.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                String txt = (res != null && !res.isEmpty()) ? String.valueOf(res.get(0)) : "";
                if (!txt.isEmpty()) {
                    p.edit().putString("voz_texto", txt).putLong("voz_pide", System.currentTimeMillis()).remove("voz_dialogos").apply(); /* v1.10.37: exito, resetea el reintento */
                    abrirApp(ctx); /* la app lee vozTexto y agenda lo dicho */
                } else { /* v1.10.37: el dialogo no devolvio nada: 1 reintento (30s); ultimo recurso: abrir la app */
                    long ult = p.getLong("voz_dialogos", 0L);
                    long ahora = System.currentTimeMillis();
                    if (ahora - ult < 30000L) {
                        p.edit().putLong("voz_pide", ahora).apply();
                        abrirApp(ctx); /* tercer y ultimo intento: dictar dentro de la app */
                    } else {
                        p.edit().putLong("voz_dialogos", ahora).apply();
                        dialogoSistema(ctx, p);
                    }
                }
            }
        } catch (Throwable t) { }
    }

    /* v1.10.52: hay internet de verdad (para NO forzar el modo offline del reconocedor cuando hay red) */
    private static boolean hayRed(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) { return false; }
    }

    /* v1.10.35: dictado de fondo */
    private static void dictarFondo(final Context ctx, final SharedPreferences p, final int intento, final PendingResult pr) {
        try {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { @Override public void run() {
                android.speech.SpeechRecognizer sr = null;
                try {
                    if (!android.speech.SpeechRecognizer.isRecognitionAvailable(ctx)) throw new IllegalStateException("sin reconocimiento");
                    sr = android.speech.SpeechRecognizer.createSpeechRecognizer(ctx);
                    final android.speech.SpeechRecognizer srF = sr;
                    sr.setRecognitionListener(new android.speech.RecognitionListener() {
                        @Override public void onReadyForSpeech(android.os.Bundle b) { }
                        @Override public void onBeginningOfSpeech() { }
                        @Override public void onRmsChanged(float r) { }
                        @Override public void onBufferReceived(byte[] b) { }
                        @Override public void onEndOfSpeech() { }
                        @Override public void onPartialResults(android.os.Bundle b) { }
                        @Override public void onEvent(int t, android.os.Bundle b) { }
                        @Override public void onError(int e) { dialogoSistema(ctx, p); terminar(pr, srF); } /* v1.10.37: 2do intento con el dialogo de Google, sin abrir la app */
                        @Override public void onResults(android.os.Bundle b) {
                            try {
                                java.util.ArrayList<String> l = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                                String txt = (l != null && !l.isEmpty()) ? String.valueOf(l.get(0)) : "";
                                if (!txt.isEmpty()) {
                                    p.edit().putString("voz_texto", txt).putLong("voz_pide", System.currentTimeMillis()).remove("voz_dialogos").apply(); /* v1.10.37: exito, resetea el reintento */
                                    abrirApp(ctx); /* la app guarda lo dicho y se minimiza sola */
                                } else { dialogoSistema(ctx, p); } /* v1.10.37: sin palabras -> dialogo del sistema */
                            } catch (Throwable t) { rutaVieja(ctx, p); }
                            terminar(pr, srF);
                        }
                    });
                    Intent it = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "es-ES");
                    if (!hayRed(ctx)) it.putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true); /* v1.10.52: offline SOLO sin red - con internet forzar offline falla si el telefono no tiene la voz de Google descargada (la misma cura de la v1.10.44, ahora en el widget) */
                    sr.startListening(it);
                } catch (Throwable t) {
                    try { if (sr != null) sr.destroy(); } catch (Throwable ignored) { }
                    dialogoSistema(ctx, p); terminar(pr, null); /* v1.10.37 */
                }
            } });
        } catch (Throwable t) { dialogoSistema(ctx, p); terminar(pr, null); /* v1.10.37 */ }
    }
    /* v1.10.37: dialogo de voz DEL SISTEMA (NO es la app) como segundo intento; lo dicho vuelve por cdp.WTEX */
    private static void dialogoSistema(Context ctx, SharedPreferences p) {
        try {
            Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES");
            if (!hayRed(ctx)) it.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true); /* v1.10.52: offline SOLO sin red */
            Intent bro = new Intent("cdp.WTEX").setPackage(ctx.getPackageName());
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 77, bro, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            it.putExtra(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT, pi);
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(it);
        } catch (Throwable t) { rutaVieja(ctx, p); }
    }
    private static void rutaVieja(Context ctx, SharedPreferences p) { /* ruta v1.10.29-33: abrir la app y dictar dentro */ try { p.edit().putLong("voz_pide", System.currentTimeMillis()).apply(); abrirApp(ctx); } catch (Throwable t) { } }
    private static void terminar(PendingResult pr, android.speech.SpeechRecognizer sr) { try { if (sr != null) sr.destroy(); } catch (Throwable ignored) { } try { if (pr != null) pr.finish(); } catch (Throwable ignored) { } }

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

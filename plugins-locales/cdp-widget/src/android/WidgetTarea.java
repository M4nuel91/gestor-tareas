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
                    p.edit().putString("voz_texto", txt).putLong("voz_pide", System.currentTimeMillis()).apply();
                    abrirApp(ctx); /* la app lee vozTexto y agenda lo dicho */
                } else { /* v1.10.26: el dialogo no devolvio nada (sin red, cancelado): abrir la app igual para dictar ahi */
                    p.edit().putLong("voz_pide", System.currentTimeMillis()).apply();
                    abrirApp(ctx);
                }
            }
        } catch (Throwable t) { }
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
                        @Override public void onError(int e) { rutaVieja(ctx, p); terminar(pr, srF); }
                        @Override public void onResults(android.os.Bundle b) {
                            try {
                                java.util.ArrayList<String> l = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                                String txt = (l != null && !l.isEmpty()) ? String.valueOf(l.get(0)) : "";
                                if (!txt.isEmpty()) {
                                    p.edit().putString("voz_texto", txt).putLong("voz_pide", System.currentTimeMillis()).apply();
                                    abrirApp(ctx); /* la app guarda lo dicho y se minimiza sola */
                                } else { rutaVieja(ctx, p); }
                            } catch (Throwable t) { rutaVieja(ctx, p); }
                            terminar(pr, srF);
                        }
                    });
                    Intent it = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "es-ES");
                    it.putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
                    sr.startListening(it);
                } catch (Throwable t) {
                    try { if (sr != null) sr.destroy(); } catch (Throwable ignored) { }
                    rutaVieja(ctx, p); terminar(pr, null);
                }
            } });
        } catch (Throwable t) { rutaVieja(ctx, p); terminar(pr, null); }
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

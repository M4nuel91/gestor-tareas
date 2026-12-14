package com.tareas.notif;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.util.Base64;

import androidx.core.content.FileProvider;

import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaArgs;
import org.apache.cordova.CordovaInterface;
import org.apache.cordova.CordovaPlugin;
import org.apache.cordova.CordovaWebView;
import org.apache.cordova.PluginResult;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

public class Notificaciones extends CordovaPlugin {

    private static final String PREFS = "cdp_notificaciones";
    private static final String KEY = "pend";
    private static final int REQ_NOTIF = 1;
    private static final int REQ_MIC = 2;
    private CallbackContext permCb;
    private CallbackContext tocarCb;
    private int avisoTarea = 0;
    private MediaRecorder grabadora;
    private File audioFile;
    private static final int REQ_CAL = 3;
    private android.speech.SpeechRecognizer reconocedor;
    private CallbackContext dictaCb;
    private StringBuilder dictaTexto;
    private volatile boolean dictaTermino = false; /* v1.10.42: el resultado/error de CADA intento se entrega UNA sola vez (documentado: onError puede llegar DESPUES de onResults; y los callbacks de Cordova solo se pueden usar UNA vez) */
    private volatile String dictaVozOff = ""; /* v1.10.44: si el telefono tiene voz offline de espanol ("si"/"no"/""=no se pudo preguntar) */
    private volatile int dictaErr; /* v1.10.36: codigo de error del SpeechRecognizer, para dar el motivo REAL */
    private volatile int dictaGen; /* v1.10.52: generacion del dictado - el onError del reconocedor VIEJO (al destruirlo al reintentar) NO debe cancelar el intento nuevo (causa del 'a veces el micro no funciona') */
    private android.speech.tts.TextToSpeech tts;
    private volatile boolean ttsListo;

    @Override
    public void initialize(CordovaInterface cordova, CordovaWebView webView) {
        super.initialize(cordova, webView);
        try {
            Intent i = cordova.getActivity().getIntent();
            if (i != null) avisoTarea = i.getIntExtra("tarea", 0);
        } catch (Throwable ignored) { }
    }

    @Override
    public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent == null) return;
        int t = intent.getIntExtra("tarea", 0);
        if (t > 0) {
            avisoTarea = t;
            intent.removeExtra("tarea");
            entregarAviso();
        }
    }

    private void entregarAviso() {
        if (tocarCb == null || avisoTarea <= 0) return;
        int t = avisoTarea;
        avisoTarea = 0;
        PluginResult r = new PluginResult(PluginResult.Status.OK, t);
        r.setKeepCallback(true);
        tocarCb.sendPluginResult(r);
    }

    @Override
    public boolean execute(String accion, CordovaArgs args, final CallbackContext cb) throws JSONException {
        if ("sincronizar".equals(accion)) {
            final JSONArray arr = args.getJSONArray(0);
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try { sincronizar(cordova.getContext(), arr); cb.success("ok"); }
                    catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("alTocar".equals(accion)) {
            tocarCb = cb;
            entregarAviso();
            return true;
        }
        if ("grabarIniciar".equals(accion)) {
            if (grabadora != null) { cb.error("ya se está grabando"); return true; }
            if (!cordova.hasPermission(Manifest.permission.RECORD_AUDIO)) {
                cb.error("sin permiso de micrófono");
                return true;
            }
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try {
                        Context ctx = cordova.getContext();
                        audioFile = new File(ctx.getCacheDir(), "nota_" + System.currentTimeMillis() + ".m4a");
                        MediaRecorder r = new MediaRecorder();
                        r.setAudioSource(MediaRecorder.AudioSource.MIC);
                        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                        r.setAudioChannels(1);
                        r.setAudioSamplingRate(22050);
                        r.setAudioEncodingBitRate(32000);
                        r.setOutputFile(audioFile.getAbsolutePath());
                        r.prepare();
                        r.start();
                        grabadora = r;
                        cb.success("ok");
                    } catch (Throwable e) {
                        cancelarGrabacion();
                        cb.error(msg(e));
                    }
                }
            });
            return true;
        }
        if ("grabarParar".equals(accion)) {
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    MediaRecorder r = grabadora;
                    if (r == null) { cb.error("no hay grabación"); return; }
                    grabadora = null;
                    try { r.stop(); } catch (Throwable ignored) { }
                    try { r.release(); } catch (Throwable ignored) { }
                    try {
                        if (audioFile == null || !audioFile.exists() || audioFile.length() < 100) {
                            if (audioFile != null) audioFile.delete();
                            audioFile = null;
                            cb.error("grabación vacía");
                            return;
                        }
                        byte[] data = leer(audioFile);
                        audioFile.delete();
                        audioFile = null;
                        cb.success("data:audio/mp4;base64," + Base64.encodeToString(data, Base64.NO_WRAP));
                    } catch (Throwable e) {
                        cancelarGrabacion();
                        cb.error(msg(e));
                    }
                }
            });
            return true;
        }
        if ("grabarCancelar".equals(accion)) {
            cancelarGrabacion();
            cb.success("ok");
            return true;
        }
        if ("whatsappTexto".equals(accion)) {
            final String tel = args.getString(0);
            final String texto = args.getString(1);
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try { abrirWhatsApp(cordova.getContext(), tel, texto); cb.success("ok"); }
                    catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("whatsappAudio".equals(accion)) {
            final String tel = args.getString(0);
            final String texto = args.getString(1);
            final String audio = args.getString(2);
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try { compartirAudio(cordova.getContext(), tel, texto, audio); cb.success("ok"); }
                    catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("pedirPermiso".equals(accion)) {
            if (Build.VERSION.SDK_INT >= 33) {
                permCb = cb;
                cordova.requestPermission(this, REQ_NOTIF, Manifest.permission.POST_NOTIFICATIONS);
            } else cb.success("otorgado");
            return true;
        }
        if ("pedirMicro".equals(accion)) {
            permCb = cb;
            cordova.requestPermission(this, REQ_MIC, Manifest.permission.RECORD_AUDIO);
            return true;
        }
        if ("estado".equals(accion)) {
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try {
                        Context ctx = cordova.getContext();
                        boolean permiso = true;
                        if (Build.VERSION.SDK_INT >= 33)
                            permiso = ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
                        boolean micro = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
                        boolean exactas = true;
                        if (Build.VERSION.SDK_INT >= 31) {
                            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
                            exactas = am != null && am.canScheduleExactAlarms();
                        }
                        JSONObject o = new JSONObject();
                        o.put("permiso", permiso);
                        o.put("micro", micro);
                        o.put("exactas", exactas);
                        cb.success(o);
                    } catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("abrirAjustes".equals(accion)) {
            try {
                String tipo = args.getString(0);
                Context ctx = cordova.getContext();
                Intent i;
                if ("alarmas".equals(tipo)) {
                    AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
                    if (Build.VERSION.SDK_INT >= 31 && am != null && !am.canScheduleExactAlarms()) {
                        i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                        i.setData(Uri.parse("package:" + ctx.getPackageName()));
                    } else {
                        i = appSettings(ctx);
                    }
                } else if ("mic".equals(tipo)) {
                    i = appSettings(ctx);
                } else {
                    if (Build.VERSION.SDK_INT >= 33) {
                        i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.getPackageName());
                    } else i = appSettings(ctx);
                }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                cb.success("ok");
            } catch (Throwable e) { cb.error(msg(e)); }
            return true;
        }
        if ("mostrar".equals(accion)) {
            final int id = args.getInt(0);
            final String titulo = args.getString(1);
            final String texto = args.getString(2);
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try { NotifReceiver.mostrar(cordova.getContext(), id, titulo, texto); cb.success("ok"); }
                    catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("probar".equals(accion)) {
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try {
                        NotifReceiver.mostrar(cordova.getContext(), 999999,
                                "Aviso de prueba", "Las notificaciones funcionan en este dispositivo.");
                        cb.success("ok");
                    } catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("calPermisos".equals(accion)) {
            boolean r = cordova.hasPermission(Manifest.permission.READ_CALENDAR);
            boolean w = cordova.hasPermission(Manifest.permission.WRITE_CALENDAR);
            if (r && w) { cb.success("otorgado"); return true; }
            permCb = cb;
            cordova.requestPermissions(this, REQ_CAL, new String[]{
                    Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR});
            return true;
        }
        if ("calInsertar".equals(accion)) {
            final JSONObject o = args.optJSONObject(0);
            if (o == null) { cb.error("faltan datos"); return true; }
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try {
                        ContentValues v = new ContentValues();
                        v.put(android.provider.CalendarContract.Events.CALENDAR_ID, 1);
                        v.put(android.provider.CalendarContract.Events.TITLE, o.optString("titulo", "Tarea"));
                        String desc = o.optString("desc", "");
                        if (desc.length() > 0) desc = desc + " ";
                        v.put(android.provider.CalendarContract.Events.DESCRIPTION, desc + "[Gestor de Tareas]");
                        v.put(android.provider.CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().getID());
                        String fecha = o.optString("fecha", "");
                        String hora = o.optString("hora", "");
                        boolean allDay = o.optBoolean("allDay", false) || hora.length() == 0;
                        java.util.Calendar c = java.util.Calendar.getInstance();
                        String[] p = fecha.split("-");
                        c.set(java.util.Calendar.YEAR, Integer.parseInt(p[0]));
                        c.set(java.util.Calendar.MONTH, Integer.parseInt(p[1]) - 1);
                        c.set(java.util.Calendar.DAY_OF_MONTH, Integer.parseInt(p[2]));
                        if (allDay) {
                            v.put(android.provider.CalendarContract.Events.ALL_DAY, 1);
                            c.set(java.util.Calendar.HOUR_OF_DAY, 0);
                            c.set(java.util.Calendar.MINUTE, 0);
                        } else {
                            p = hora.split(":");
                            c.set(java.util.Calendar.HOUR_OF_DAY, Integer.parseInt(p[0]));
                            c.set(java.util.Calendar.MINUTE, Integer.parseInt(p[1]));
                        }
                        c.set(java.util.Calendar.SECOND, 0);
                        c.set(java.util.Calendar.MILLISECOND, 0);
                        long t0 = c.getTimeInMillis();
                        int dur = o.optInt("durMin", 60);
                        if (dur <= 0) dur = 60;
                        v.put(android.provider.CalendarContract.Events.DTSTART, t0);
                        v.put(android.provider.CalendarContract.Events.DTEND, allDay ? (t0 + 86400000L) : (t0 + dur * 60000L));
                        Uri u = cordova.getContext().getContentResolver().insert(android.provider.CalendarContract.Events.CONTENT_URI, v);
                        cb.success(u == null ? "" : u.getLastPathSegment());
                    } catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("calBorrar".equals(accion)) {
            final String evId = (args.opt(0) instanceof String) ? (String) args.opt(0) : "";
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try {
                        if (evId.length() == 0) { cb.success("ok"); return; }
                        Uri u = ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, Long.parseLong(evId));
                        cordova.getContext().getContentResolver().delete(u, null, null);
                        cb.success("ok");
                    } catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("calEventos".equals(accion)) {
            Object oa = args.opt(0), ob = args.opt(1);
            final long d0 = (oa instanceof Number) ? ((Number) oa).longValue() : System.currentTimeMillis() - 86400000L;
            final long d1 = (ob instanceof Number) ? ((Number) ob).longValue() : System.currentTimeMillis() + 30L * 86400000L;
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    Cursor cu = null;
                    try {
                        Uri.Builder b = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                        ContentUris.appendId(b, d0);
                        ContentUris.appendId(b, d1);
                        cu = cordova.getContext().getContentResolver().query(b.build(),
                                new String[]{android.provider.CalendarContract.Instances.EVENT_ID,
                                        android.provider.CalendarContract.Instances.TITLE,
                                        android.provider.CalendarContract.Instances.DESCRIPTION,
                                        android.provider.CalendarContract.Instances.BEGIN},
                                null, null, android.provider.CalendarContract.Instances.BEGIN + " ASC");
                        JSONArray arr = new JSONArray();
                        if (cu != null) {
                            while (cu.moveToNext()) {
                                try {
                                    long ini = cu.getLong(3);
                                    String desc = cu.getString(2) == null ? "" : cu.getString(2);
                                    java.util.Calendar c = java.util.Calendar.getInstance();
                                    c.setTimeInMillis(ini);
                                    JSONObject e2 = new JSONObject();
                                    e2.put("evId", String.valueOf(cu.getLong(0)));
                                    e2.put("titulo", cu.getString(1) == null ? "" : cu.getString(1));
                                    e2.put("desc", desc);
                                    e2.put("fecha", String.format("%04d-%02d-%02d",
                                            c.get(java.util.Calendar.YEAR),
                                            c.get(java.util.Calendar.MONTH) + 1,
                                            c.get(java.util.Calendar.DAY_OF_MONTH)));
                                    e2.put("hora", String.format("%02d:%02d",
                                            c.get(java.util.Calendar.HOUR_OF_DAY),
                                            c.get(java.util.Calendar.MINUTE)));
                                    e2.put("mio", desc.indexOf("[Gestor de Tareas]") >= 0);
                                    arr.put(e2);
                                } catch (Throwable ignored) { }
                            }
                            cu.close();
                        }
                        cb.success(arr);
                    } catch (Throwable e) {
                        if (cu != null) try { cu.close(); } catch (Throwable ignored) { }
                        cb.error(msg(e));
                    }
                }
            });
            return true;
        }
        if ("leerCompartido".equals(accion)) {
            cordova.getThreadPool().execute(new Runnable() {
                @Override public void run() {
                    try {
                        String txt = "";
                        Intent i = cordova.getActivity().getIntent();
                        if (i != null && Intent.ACTION_SEND.equals(i.getAction())) {
                            txt = i.getStringExtra(Intent.EXTRA_TEXT);
                            if (txt == null) txt = "";
                        }
                        cb.success(txt);
                    } catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("compartirTexto".equals(accion)) { /* v1.10.54: compartir texto SIN telefono (selector de apps: WhatsApp, Telegram, copiar...) */
            final String txtC = (args.opt(0) instanceof String) ? (String) args.opt(0) : "";
            if (txtC.length() == 0) { cb.error("texto vacio"); return true; }
            cordova.getActivity().runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        Intent sh = new Intent(Intent.ACTION_SEND);
                        sh.setType("text/plain");
                        sh.putExtra(Intent.EXTRA_TEXT, txtC);
                        cordova.getActivity().startActivity(Intent.createChooser(sh, "Compartir con"));
                        cb.success("ok");
                    } catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("dictar".equals(accion)) { /* v1.10.42-44: UN intento por llamada; los reintentos los maneja el JS con callback fresco.
                                           v1.10.44: EXTRA_PREFER_OFFLINE SOLO cuando NO hay internet (con internet va el reconocimiento EN LINEA de Google,
                                           como funcionaba antes; con el flag forzado, los telefonos con la app de Google nueva NO reconocen aunque haya wifi) */
            if (!cordova.hasPermission(Manifest.permission.RECORD_AUDIO)) {
                permCb = cb;
                cordova.requestPermissions(this, REQ_MIC, new String[]{Manifest.permission.RECORD_AUDIO});
                return true;
            }
            final Context ctx = cordova.getContext();
            final boolean prefOff = args.opt(0) != null && args.optBoolean(0); /* v1.10.44: el JS manda 1 SOLO si no hay internet */
            cordova.getActivity().runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        dictaCb = cb;
                        dictaErr = 0;
                        dictaTermino = false;
                        dictaTexto = new StringBuilder();
                        dictaVozOff = "";
                        final int miGen = ++dictaGen; /* v1.10.52 */
                        if (reconocedor != null) {
                            try { reconocedor.destroy(); } catch (Throwable ignored) { }
                            reconocedor = null;
                        }
                        reconocedor = android.speech.SpeechRecognizer.createSpeechRecognizer(ctx);
                        reconocedor.setRecognitionListener(new android.speech.RecognitionListener() {
                            @Override public void onReadyForSpeech(android.os.Bundle p) { }
                            @Override public void onBeginningOfSpeech() { }
                            @Override public void onRmsChanged(float r) { }
                            @Override public void onBufferReceived(byte[] b) { }
                            @Override public void onEndOfSpeech() { }
                            @Override public void onPartialResults(android.os.Bundle p) { }
                            @Override public void onEvent(int t, android.os.Bundle p) { }
                            @Override public void onError(int err) { /* v1.10.42: ignorar el error que llega DESPUES del resultado (caso documentado) */
                                if (miGen != dictaGen) return; /* v1.10.52: callback de un intento viejo: ignorar */
                                if (dictaTermino) return;
                                dictaTermino = true;
                                dictaErr = err;
                                entregarDictado();
                            }
                            @Override public void onResults(android.os.Bundle p) {
                                if (miGen != dictaGen) return; /* v1.10.52: callback de un intento viejo: ignorar */
                                if (dictaTermino) return;
                                dictaTermino = true;
                                try {
                                    java.util.ArrayList<String> l =
                                            p.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                                    if (l != null && !l.isEmpty() && dictaTexto != null && dictaTexto.length() == 0) {
                                        dictaTexto.append(l.get(0));
                                    }
                                } catch (Throwable ignored) { }
                                entregarDictado();
                            }
                        });
                        Intent it = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "es-ES");
                        if (prefOff) {
                            it.putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true); /* solo sin internet */
                            /* v1.10.44: preguntarle al telefono si tiene voz offline de espanol (para avisar el motivo EXACTO si no reconoce) */
                            try {
                                Intent li = new Intent(android.speech.RecognizerIntent.ACTION_GET_LANGUAGE_DETAILS);
                                li.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "es-ES");
                                ctx.sendOrderedBroadcast(li, null, new android.content.BroadcastReceiver() {
                                    @Override public void onReceive(Context c2, Intent i2) {
                                        try {
                                            java.util.ArrayList<String> off = getResultExtras(true).getStringArrayList("android.speech.extra.SUPPORTED_OFFLINE_LANGUAGES"); /* v1.10.45: la constante EXTRA_SUPPORTED_OFFLINE_LANGUAGES es API oculta (@hide, no esta en el SDK publico) - se usa su valor literal de AOSP */
                                            dictaVozOff = (off == null || off.isEmpty()) ? "no" : "si";
                                        } catch (Throwable t2) { dictaVozOff = "?"; }
                                    }
                                }, null, android.app.Activity.RESULT_OK, null, null);
                            } catch (Throwable t3) { dictaVozOff = "?"; }
                        }
                        reconocedor.startListening(it);
                    } catch (Throwable e) { dictaCb = null; cb.error(msg(e)); }
                }
            });
            return true;
        }
        if ("dictarParar".equals(accion)) {
            cordova.getActivity().runOnUiThread(new Runnable() {
                @Override public void run() {
                    try { if (reconocedor != null) reconocedor.stopListening(); } catch (Throwable ignored) { }
                    cb.success("ok");
                }
            });
            return true;
        }
        if ("hablar".equals(accion)) {
            final String txt = (args.opt(0) instanceof String) ? (String) args.opt(0) : "";
            if (txt.length() == 0) { cb.success("ok"); return true; }
            cordova.getActivity().runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        Context ctx = cordova.getContext();
                        if (tts == null) {
                            ttsListo = false;
                            tts = new android.speech.tts.TextToSpeech(ctx,
                                    new android.speech.tts.TextToSpeech.OnInitListener() {
                                @Override public void onInit(int estado) {
                                    ttsListo = (estado == android.speech.tts.TextToSpeech.SUCCESS);
                                    if (ttsListo) {
                                        /* v1.10.57: probamos es-ES y si el telefono no la tiene, es-US y luego el idioma por defecto (antes si faltaba es-ES la voz quedaba muda) */
                                        try {
                                            int r57 = tts.setLanguage(new java.util.Locale("es", "ES"));
                                            if (r57 < android.speech.tts.TextToSpeech.LANG_AVAILABLE) r57 = tts.setLanguage(new java.util.Locale("es", "US"));
                                            if (r57 < android.speech.tts.TextToSpeech.LANG_AVAILABLE) tts.setLanguage(java.util.Locale.getDefault());
                                        } catch (Throwable ignored) { }
                                    }
                                }
                            });
                        }
                        final long t0 = System.currentTimeMillis();
                        new Thread(new Runnable() {
                            @Override public void run() {
                                while (!ttsListo && tts != null && System.currentTimeMillis() - t0 < 8000) {
                                    try { Thread.sleep(100); } catch (Throwable ignored) { }
                                }
                                if (tts == null || !ttsListo) { cb.error("tts no disponible"); return; }
                                try {
                                    /* v1.10.57: QUEUE_FLUSH en vez de QUEUE_ADD — si una voz vieja se quedaba atascada, TODAS las siguientes quedaban encoladas detras y no se oia nada. Ahora cada frase nueva limpia la cola y suena. */
                                    tts.speak(txt, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null,
                                            "gt" + System.currentTimeMillis());
                                    cb.success("ok");
                                } catch (Throwable e) { cb.error(msg(e)); }
                            }
                        }).start();
                    } catch (Throwable e) { cb.error(msg(e)); }
                }
            });
            return true;
        }
        cb.error("accion desconocida: " + accion);
        return false;
    }

    private static Intent appSettings(Context ctx) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        i.setData(Uri.parse("package:" + ctx.getPackageName()));
        return i;
    }

    @Override
    public void onRequestPermissionResult(int requestCode, String[] permissions, int[] grantResults) throws JSONException {
        CallbackContext cb = permCb;
        permCb = null;
        if (cb == null) return;
        boolean ok = grantResults.length > 0;
        for (int g : grantResults) { if (g != 0) { ok = false; break; } }
        cb.success(ok ? "otorgado" : "denegado");
    }

    private void entregarDictado() {
        CallbackContext cbx = dictaCb;
        dictaCb = null;
        android.speech.SpeechRecognizer r = reconocedor;
        reconocedor = null;
        if (r != null) { try { r.destroy(); } catch (Throwable ignored) { } }
        if (cbx == null) return;
        String t = dictaTexto == null ? "" : dictaTexto.toString().trim();
        dictaTexto = null;
        if (t.length() == 0) {
            String m = motivoDictado(dictaErr);
            if ("no".equals(dictaVozOff)) m += " (tu telefono NO tiene la voz offline de espanol instalada)"; /* v1.10.44: motivo EXACTO */
            cbx.error(m);
        }
        else cbx.success(t);
    }

    /* v1.10.36: traduce el codigo de error de SpeechRecognizer a un motivo que Manuel entiende */
    private static String motivoDictado(int err) {
        switch (err) {
            case 1: return "la red tard\u00f3 demasiado: sin internet (o muy lenta) el dictado no puede funcionar";
            case 2: return "sin internet para el dictado: enciende el wifi o los datos, o escr\u00edbeme con el teclado";
            case 3: return "error del micr\u00f3fono del tel\u00e9fono";
            case 4: return "el servidor de voz de Google no respondi\u00f3 (sin internet o red muy lenta)";
            case 6: return "no se escuch\u00f3 nada (se agot\u00f3 la espera): habla m\u00e1s cerca del micr\u00f3fono";
            case 7: return "no se entendi\u00f3 lo que dijiste: habla m\u00e1s despacio y claro";
            case 8: return "el micr\u00f3fono estaba ocupado: intenta otra vez";
            case 9: return "falta el permiso del micr\u00f3fono";
            default: return "no se escuch\u00f3 nada";
        }
    }

    private static String msg(Throwable e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static String normalizarTel(String tel) {
        String d = tel == null ? "" : tel.replaceAll("[^0-9]", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("0")) d = d.substring(1);
        if (d.length() == 8) d = "53" + d;
        return d;
    }

    private static void abrirWhatsApp(Context ctx, String tel, String texto) throws Exception {
        String d = normalizarTel(tel);
        if (d.length() < 6) throw new Exception("Teléfono no válido");
        Intent wa = new Intent(Intent.ACTION_VIEW,
                Uri.parse("whatsapp://send?phone=" + d + "&text=" + Uri.encode(texto)));
        wa.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(wa);
            return;
        } catch (Throwable ignored) { }
        Intent web = new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://wa.me/" + d + "?text=" + Uri.encode(texto)));
        web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(web);
    }

    private static void compartirAudio(Context ctx, String tel, String texto, String data) throws Exception {
        String d = normalizarTel(tel);
        int comma = data == null ? -1 : data.indexOf(',');
        String b64 = comma >= 0 ? data.substring(comma + 1) : data;
        byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
        File dir = new File(ctx.getCacheDir(), "compartir");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, "tarea_" + System.currentTimeMillis() + ".m4a");
        FileOutputStream out = new FileOutputStream(f);
        try { out.write(bytes); } finally { out.close(); }
        Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".cdpnotif", f);
        String caption = texto + (d.length() > 0 ? "\n\nWhatsApp: +" + d : "");
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("audio/mp4");
        i.putExtra(Intent.EXTRA_STREAM, uri);
        i.putExtra(Intent.EXTRA_TEXT, caption);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        i.setPackage("com.whatsapp");
        try {
            ctx.startActivity(i);
            return;
        } catch (Throwable ignored) { }
        i.setPackage(null);
        Intent chooser = Intent.createChooser(i, "Compartir nota de voz");
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(chooser);
    }

    private void cancelarGrabacion() {
        MediaRecorder r = grabadora;
        grabadora = null;
        if (r != null) {
            try { r.stop(); } catch (Throwable ignored) { }
            try { r.release(); } catch (Throwable ignored) { }
        }
        if (audioFile != null) {
            audioFile.delete();
            audioFile = null;
        }
    }

    private static byte[] leer(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    @Override
    public void onPause(boolean multitasking) {
        cancelarGrabacion();
        super.onPause(multitasking);
    }

    @Override
    public void onDestroy() {
        cancelarGrabacion();
        super.onDestroy();
    }

    static void sincronizar(Context ctx, JSONArray arr) throws JSONException {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray viejo = new JSONArray(sp.getString(KEY, "[]"));
        for (int k = 0; k < viejo.length(); k++) cancelar(ctx, viejo.getJSONObject(k).optInt("id"));
        JSONArray nuevo = new JSONArray();
        long ahora = System.currentTimeMillis();
        for (int k = 0; k < arr.length(); k++) {
            JSONObject o = arr.getJSONObject(k);
            long ts = o.optLong("ts");
            if (ts > ahora) {
                programar(ctx, o.optInt("id"), o.optString("titulo"), o.optString("texto"), ts);
                nuevo.put(o);
            }
        }
        sp.edit().putString(KEY, nuevo.toString()).apply();
    }

    static void reprogramar(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            JSONArray viejo = new JSONArray(sp.getString(KEY, "[]"));
            long ahora = System.currentTimeMillis();
            for (int k = 0; k < viejo.length(); k++) {
                JSONObject o = viejo.getJSONObject(k);
                long ts = o.optLong("ts");
                if (ts > ahora) programar(ctx, o.optInt("id"), o.optString("titulo"), o.optString("texto"), ts);
            }
        } catch (JSONException ignored) { }
    }

    private static void programar(Context ctx, int id, String titulo, String texto, long ts) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pi(ctx, id, titulo, texto);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ts, pi);
            return;
        }
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ts, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ts, pi);
        }
    }

    static void cancelar(Context ctx, int id) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(PendingIntent.getBroadcast(ctx, id, base(ctx, id),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }

    private static Intent base(Context ctx, int id) {
        Intent i = new Intent(ctx, NotifReceiver.class);
        i.setData(Uri.parse("cdpnotif://" + id));
        i.putExtra("id", id);
        return i;
    }

    private static PendingIntent pi(Context ctx, int id, String titulo, String texto) {
        Intent i = base(ctx, id);
        i.putExtra("titulo", titulo);
        i.putExtra("texto", texto);
        return PendingIntent.getBroadcast(ctx, id, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}

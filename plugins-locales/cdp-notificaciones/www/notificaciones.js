/* v1.10.36: SIN el envoltorio de modulo (cordova + define) - Cordova lo anade el solo al compilar (js-module);
   si lo ponemos a mano, la APK queda con DOBLE envoltorio y revienta con "module ... already defined". */
var exec = require('cordova/exec');

// notifs: array de {id, titulo, texto, ts} (ts = epoch ms). El plugin cancela
// los previos, programa los futuros y los persiste (para reprogramar en boot).
function call(name, args, ok, fail) {
    exec(ok, fail, 'Notificaciones', name, args || []);
}
module.exports = {
    sincronizar: function (notifs, ok, fail) { call('sincronizar', [notifs || []], ok, fail); },
    pedirPermiso: function (ok, fail) { call('pedirPermiso', [], ok, fail); },
    pedirMicro: function (ok, fail) { call('pedirMicro', [], ok, fail); },
    estado: function (ok, fail) { call('estado', [], ok, fail); },
    abrirAjustes: function (tipo, ok, fail) { call('abrirAjustes', [tipo || 'notif'], ok, fail); },
    mostrar: function (id, titulo, texto, ok, fail) { call('mostrar', [id, titulo, texto], ok, fail); },
    probar: function (ok, fail) { call('probar', [], ok, fail); },
    alTocar: function (ok, fail) { call('alTocar', [], ok, fail); },
    grabarIniciar: function (ok, fail) { call('grabarIniciar', [], ok, fail); },
    grabarParar: function (ok, fail) { call('grabarParar', [], ok, fail); },
    grabarCancelar: function (ok, fail) { call('grabarCancelar', [], ok, fail); },
    whatsappTexto: function (tel, texto, ok, fail) { call('whatsappTexto', [tel || '', texto || ''], ok, fail); },
    compartirTexto: function (texto, ok, fail) { call('compartirTexto', [String(texto || '')], ok, fail); }, /* v1.10.54: selector de apps sin telefono */
    whatsappAudio: function (tel, texto, audio, ok, fail) { call('whatsappAudio', [tel || '', texto || '', audio || ''], ok, fail); },
    /* calendario del telefono: puente entre la app y Muse / otras apps */
    calPermisos: function (ok, fail) { call('calPermisos', [], ok, fail); },
    calInsertar: function (ev, ok, fail) { call('calInsertar', [ev || {}], ok, fail); },
    calBorrar: function (evId, ok, fail) { call('calBorrar', [evId], ok, fail); },
    /* desde/hasta en milisegundos; devuelve [{evId,titulo,desc,fecha,hora,allDay,inicio,mio}] */
    calEventos: function (desde, hasta, ok, fail) { call('calEventos', [desde, hasta], ok, fail); },
    /* dictado de voz (reconocimiento de Android) para el asistente Byte */
    dictar: function (ok, fail, prefOff) { call('dictar', [prefOff === true ? 1 : 0], ok, fail); }, /* v1.10.44: prefOff=true SOLO si no hay internet */
    dictarParar: function (ok, fail) { call('dictarParar', [], ok, fail); }, /* v1.10.8: el USUARIO para el dictado */
    /* texto recibido via Compartir -> Organizador (devuelve '' si no hay nada) */
    leerCompartido: function (ok, fail) { call('leerCompartido', [], ok, fail); },
    /* v1.10.16: respuestas del asistente con VOZ (TTS de Android) */
    hablar: function (texto, ok, fail) { call('hablar', [String(texto || '')], ok, fail); }
};

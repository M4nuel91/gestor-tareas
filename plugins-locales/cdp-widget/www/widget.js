/* v1.10.36: SIN el envoltorio de modulo (cordova + define) - Cordova lo anade el solo al compilar (js-module);
   si lo ponemos a mano, la APK queda con DOBLE envoltorio y revienta con "module ... already defined". */
var exec = require('cordova/exec');

var cdpWidget = {
    actualizar: function (json, ok, fail) { exec(ok, fail, 'CdpWidget', 'actualizar', [String(json || '')]); },
    intent: function (ok, fail) { exec(ok, fail, 'CdpWidget', 'intent', []); }, /* v1.9.4: faltaba entera, sin ella el check del widget no hacia nada */
    voz: function (ok, fail) { exec(ok, fail, 'CdpWidget', 'voz', []); }, /* v1.10.16: el boton rojo del widget pide hablar con Byte */
    vozTexto: function (ok, fail) { exec(ok, fail, 'CdpWidget', 'vozTexto', []); }, /* v1.10.20: lo hablado en el dialogo de voz del sistema, sin abrir la app */
    minimizar: function (ok, fail) { exec(ok, fail, 'CdpWidget', 'minimizar', []); } /* v1.10.35: la app se mete al fondo sola tras guardar lo dicho desde el widget */
};

module.exports = cdpWidget;

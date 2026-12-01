cordova.define("cdp-widget.Widget", function(require, exports, module) {
var exec = require('cordova/exec');

var cdpWidget = {
    actualizar: function (json, ok, fail) { exec(ok, fail, 'CdpWidget', 'actualizar', [String(json || '')]); },
    intent: function (ok, fail) { exec(ok, fail, 'CdpWidget', 'intent', []); }, /* v1.9.4: faltaba entera, sin ella el check del widget no hacia nada */
    voz: function (ok, fail) { exec(ok, fail, 'CdpWidget', 'voz', []); } /* v1.10.16: el boton rojo del widget pide hablar con Byte */
};

module.exports = cdpWidget;

});

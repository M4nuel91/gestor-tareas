/* v1.10.36: SIN el envoltorio de modulo (cordova + define) - Cordova lo anade el solo al compilar (js-module);
   si lo ponemos a mano, la APK queda con DOBLE envoltorio y revienta con "module ... already defined". */
/* puente JS del actualizador: buscar release nueva, descargar con progreso e instalar */
var exec = require('cordova/exec');

var cdpActualizador = {
  /* cb recibe un string JSON {tag, apk, nombre} o '' si no hay/da error */
  buscar: function (cb, fail) {
    exec(function (res) { if (cb) cb(res); }, function (e) { if (fail) fail(e); },
      'CdpActualizador', 'buscar', []);
  },
  /* win se llama varias vezes con '{"p":PCT}' y al final '{"fin":1,"uri":"..."}' */
  descargar: function (url, win, fail) {
    exec(function (res) { if (win) win(res); }, function (e) { if (fail) fail(e); },
      'CdpActualizador', 'descargar', [url || '']);
  },
  instalar: function (uri, cb, fail) {
    exec(function (res) { if (cb) cb(res); }, function (e) { if (fail) fail(e); },
      'CdpActualizador', 'instalar', [uri || '']);
  },
  /* v1.10.46: borra las APK de actualizaciones viejas (Descargas + cache); responde con el numero borrado */
  limpiar: function (cb) {
    exec(function (res) { if (cb) cb(res); }, function () { },
      'CdpActualizador', 'limpiar', []);
  }
};

module.exports = cdpActualizador;

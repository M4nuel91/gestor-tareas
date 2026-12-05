/* v1.10.36: SIN el envoltorio de modulo (cordova + define) - Cordova lo anade el solo al compilar (js-module);
   si lo ponemos a mano, la APK queda con DOBLE envoltorio y revienta con "module ... already defined". */
var exec = require('cordova/exec');
/* v1.10.9: conector de cuenta (Google OAuth); todo queda en el telefono */
module.exports = {
    oauth: function (url, ok, fail) { exec(ok, fail, 'CdpCuenta', 'oauth', [String(url || '')]); },
    pendiente: function (ok, fail) { exec(ok, fail, 'CdpCuenta', 'pendiente', []); }
};

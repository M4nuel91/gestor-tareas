cordova.define("cdp-cuenta.CdpCuenta", function(require, exports, module) {
var exec = require('cordova/exec');
/* v1.10.9: conector de cuenta (Google OAuth); todo queda en el telefono */
module.exports = {
    oauth: function (url, ok, fail) { exec(ok, fail, 'CdpCuenta', 'oauth', [String(url || '')]); },
    pendiente: function (ok, fail) { exec(ok, fail, 'CdpCuenta', 'pendiente', []); }
};

});

// Comprobación de wantNight(): node check_noche.mjs   (extrae la función de index.html)
// Debe dar lo mismo con cualquier zona horaria de la radio (el cálculo es en UTC).
import fs from "fs"; import assert from "assert";
const src = fs.readFileSync(new URL("./index.html", import.meta.url), "utf8");
const fn = src.match(/function wantNight[\s\S]*?\n}\n/)[0];
const mk = (lat, lon) => new Function("CFG", "state", "TAU", "rad", fn + "; return wantNight;")(
  { lat, lon }, { night: null, time: null }, Math.PI * 2, d => d * Math.PI / 180);
const cadiz = mk(36.4, -6.2);
// 2026-11-10 en Cádiz (UTC+1): puesta ~18:34 local sin ecuación del tiempo (real ~18:19); se enciende 20 min antes
for (const [h, m, esp] of [[21, 54, true], [13, 0, false], [3, 0, true], [12, 0, false], [17, 30, false], [18, 30, true], [8, 30, false]])
  assert.equal(cadiz(new Date(Date.UTC(2026, 10, 10, h - 1, m))), esp, `Cádiz ${h}:${m} local`);
// otra posición: Buenos Aires (lon -58,4; UTC-3), verano: a las 12:00 local es de día y a las 23:00 de noche
const ba = mk(-34.6, -58.4);
assert.equal(ba(new Date(Date.UTC(2026, 11, 21, 15, 0))), false, "Buenos Aires 12:00");
assert.equal(ba(new Date(Date.UTC(2026, 11, 22, 2, 0))), true, "Buenos Aires 23:00");
// meridiano de cambio de fecha: el mediodía solar cae fuera de 0..1440 min UTC
const fj = mk(-17, 178);   // Fiyi
assert.equal(fj(new Date(Date.UTC(2026, 5, 1, 0, 0))), false, "Fiyi 12:00 local");
assert.equal(fj(new Date(Date.UTC(2026, 5, 1, 12, 0))), true, "Fiyi 00:00 local");
console.log("wantNight OK");

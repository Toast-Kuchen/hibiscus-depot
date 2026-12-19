/*
 * Indikatoren der technischen Analyse: EMA, Bollinger Baender, ADX mit DMI (+DI, -DI), Parabolic SAR, RSI, MACD, ATR.
 * Reine Rechnung ohne Oberflaeche (laeuft im Browser und unter Node). ES5, damit auch aeltere eingebettete Browser sie lesen.
 *
 * Konventionen (die der Standardwerke und von TA-Lib, damit sich die Zahlen gegen eine unabhaengige Bibliothek pruefen lassen):
 *  - Alle Funktionen liefern ein Feld gleicher Laenge; Werte, die noch nicht berechenbar sind (Einschwingzeit), sind NaN.
 *  - EMA: Faktor 2/(n+1); der Startwert ist der einfache Mittelwert der ersten n Werte.
 *  - Bollinger: Mittelwert der letzten n Schlusskurse, Abstand = Faktor mal Standardabweichung der Grundgesamtheit (geteilt durch n).
 *  - RSI und ADX/DMI nach Wilder: Startwert Summe oder Mittel der ersten n Werte, danach (alt mal (n-1) plus neu) durch n.
 *  - Parabolic SAR nach Wilder (Beschleunigung Start, Schritt, Maximum); der Wert steht an dem Tag, an dem er gilt.
 *  - ATR (Average True Range) nach Wilder: wahre Spanne = groesster Wert aus (Hoch-Tief, |Hoch-Vortagesschluss|, |Tief-Vortagesschluss|);
 *    Startwert = Mittel der ersten n wahren Spannen (ab dem zweiten Tag), danach (alt mal (n-1) plus neu) durch n.
 * Je laenger die Vorgeschichte, desto weniger spielt der Startwert fuer die letzten Tage eine Rolle: gerechnet wird deshalb immer ueber
 * alle vorhandenen Tage, gezeigt wird nur ein Ausschnitt.
 */
(function (root) {
  'use strict';

  function leer(n) {
    var a = new Array(n), i;
    for (i = 0; i < n; i++) a[i] = NaN;
    return a;
  }

  function gueltig(x) {
    return typeof x === 'number' && !isNaN(x);
  }

  /** Einfacher gleitender Mittelwert. */
  function sma(a, n) {
    var out = leer(a.length), i, j, s;
    for (i = n - 1; i < a.length; i++) {
      s = 0;
      for (j = i - n + 1; j <= i; j++) s += a[j];
      out[i] = s / n;
    }
    return out;
  }

  /** Exponentieller gleitender Mittelwert; Startwert: Mittel der ersten n gueltigen Werte. */
  function ema(a, n) {
    var out = leer(a.length), k = 2 / (n + 1), first = -1, i, j, s;
    for (i = 0; i < a.length; i++) {
      if (gueltig(a[i])) { first = i; break; }
    }
    if (first < 0 || a.length - first < n) return out;
    s = 0;
    for (j = first; j < first + n; j++) s += a[j];
    out[first + n - 1] = s / n;
    for (i = first + n; i < a.length; i++) out[i] = a[i] * k + out[i - 1] * (1 - k);
    return out;
  }

  /** Bollinger-Baender: { mitte, oben, unten }. */
  function bollinger(c, n, faktor) {
    var mitte = sma(c, n), oben = leer(c.length), unten = leer(c.length), i, j, m, q, sd;
    for (i = n - 1; i < c.length; i++) {
      m = mitte[i];
      q = 0;
      for (j = i - n + 1; j <= i; j++) q += (c[j] - m) * (c[j] - m);
      sd = Math.sqrt(q / n);
      oben[i] = m + faktor * sd;
      unten[i] = m - faktor * sd;
    }
    return { mitte: mitte, oben: oben, unten: unten };
  }

  /** Relative-Staerke-Index nach Wilder. */
  function rsi(c, n) {
    var out = leer(c.length), g = 0, v = 0, i, d, ag, av;
    if (c.length <= n) return out;
    for (i = 1; i <= n; i++) {
      d = c[i] - c[i - 1];
      if (d > 0) g += d; else v -= d;
    }
    ag = g / n;
    av = v / n;
    out[n] = (ag + av) === 0 ? 0 : 100 * ag / (ag + av);
    for (i = n + 1; i < c.length; i++) {
      d = c[i] - c[i - 1];
      ag = (ag * (n - 1) + (d > 0 ? d : 0)) / n;
      av = (av * (n - 1) + (d < 0 ? -d : 0)) / n;
      out[i] = (ag + av) === 0 ? 0 : 100 * ag / (ag + av);
    }
    return out;
  }

  /** MACD: { macd, signal, hist } mit schneller, langsamer Periode und Signal-Periode. */
  function macd(c, schnell, langsam, signal) {
    var f = ema(c, schnell), s = ema(c, langsam), m = leer(c.length), i, sig, h = leer(c.length);
    for (i = 0; i < c.length; i++) {
      if (gueltig(f[i]) && gueltig(s[i])) m[i] = f[i] - s[i];
    }
    sig = ema(m, signal);
    for (i = 0; i < c.length; i++) {
      if (gueltig(m[i]) && gueltig(sig[i])) h[i] = m[i] - sig[i];
    }
    return { macd: m, signal: sig, hist: h };
  }

  /** DMI und ADX nach Wilder: { plusDI, minusDI, dx, adx }. dx ist der ungeglaettete Wert, adx sein Wilder-Mittel. Braucht Hoch, Tief, Schluss. */
  function dmiAdx(h, l, c, n) {
    var len = c.length, pdi = leer(len), mdi = leer(len), adx = leer(len), dx = leer(len);
    var i, up, down, pdm, mdm, tr, sPdm = 0, sMdm = 0, sTr = 0, summeDx = 0;
    if (len <= n) return { plusDI: pdi, minusDI: mdi, adx: adx, dx: dx };
    for (i = 1; i < len; i++) {
      up = h[i] - h[i - 1];
      down = l[i - 1] - l[i];
      pdm = (up > down && up > 0) ? up : 0;
      mdm = (down > up && down > 0) ? down : 0;
      tr = Math.max(h[i] - l[i], Math.abs(h[i] - c[i - 1]), Math.abs(l[i] - c[i - 1]));
      if (i <= n) {
        sPdm += pdm; sMdm += mdm; sTr += tr;
      } else {
        sPdm = sPdm - sPdm / n + pdm;
        sMdm = sMdm - sMdm / n + mdm;
        sTr = sTr - sTr / n + tr;
      }
      if (i >= n) {
        pdi[i] = sTr === 0 ? 0 : 100 * sPdm / sTr;
        mdi[i] = sTr === 0 ? 0 : 100 * sMdm / sTr;
        dx[i] = (pdi[i] + mdi[i]) === 0 ? 0 : 100 * Math.abs(pdi[i] - mdi[i]) / (pdi[i] + mdi[i]);
        if (i < 2 * n) {
          summeDx += dx[i];
          if (i === 2 * n - 1) adx[i] = summeDx / n;
        } else {
          adx[i] = (adx[i - 1] * (n - 1) + dx[i]) / n;
        }
      }
    }
    return { plusDI: pdi, minusDI: mdi, adx: adx, dx: dx };
  }

  /**
   * Parabolic SAR nach Wilder: { sar, steigend }. steigend[i] ist true, wenn der Punkt unter den Kursen liegt (Aufwaertstrend).
   * Der erste Wert steht am zweiten Tag.
   */
  function parabolicSar(h, l, start, schritt, maximum) {
    var len = h.length, out = leer(len), dir = new Array(len), i, lang, ep, sar, af, vorHoch, vorTief, neuHoch, neuTief, diffP, diffM, mdm;
    for (i = 0; i < len; i++) dir[i] = null;
    if (len < 2) return { sar: out, steigend: dir };
    diffP = h[1] - h[0];
    diffM = l[0] - l[1];
    mdm = (diffM > 0 && diffP < diffM) ? diffM : 0;
    lang = !(mdm > 0);
    af = start;
    if (lang) { ep = h[1]; sar = l[0]; } else { ep = l[1]; sar = h[0]; }
    // Wie TA-Lib: Fuer den ersten Schritt gilt der zweite Tag auch als Vortag, der erste Wert wird also nicht gegen den
    // Tiefst- und Hoechstkurs des ersten Tages eingeklemmt (sonst weicht der SAR in den ersten zehn Tagen leicht ab).
    neuHoch = h[1];
    neuTief = l[1];
    for (i = 1; i < len; i++) {
      vorHoch = neuHoch;
      vorTief = neuTief;
      neuHoch = h[i];
      neuTief = l[i];
      if (lang) {
        if (neuTief <= sar) {
          lang = false;
          sar = ep;
          if (sar < vorHoch) sar = vorHoch;
          if (sar < neuHoch) sar = neuHoch;
          out[i] = sar;
          dir[i] = false;
          af = start;
          ep = neuTief;
          sar = sar + af * (ep - sar);
          if (sar < vorHoch) sar = vorHoch;
          if (sar < neuHoch) sar = neuHoch;
        } else {
          out[i] = sar;
          dir[i] = true;
          if (neuHoch > ep) {
            ep = neuHoch;
            af += schritt;
            if (af > maximum) af = maximum;
          }
          sar = sar + af * (ep - sar);
          if (sar > vorTief) sar = vorTief;
          if (sar > neuTief) sar = neuTief;
        }
      } else {
        if (neuHoch >= sar) {
          lang = true;
          sar = ep;
          if (sar > vorTief) sar = vorTief;
          if (sar > neuTief) sar = neuTief;
          out[i] = sar;
          dir[i] = true;
          af = start;
          ep = neuHoch;
          sar = sar + af * (ep - sar);
          if (sar > vorTief) sar = vorTief;
          if (sar > neuTief) sar = neuTief;
        } else {
          out[i] = sar;
          dir[i] = false;
          if (neuTief < ep) {
            ep = neuTief;
            af += schritt;
            if (af > maximum) af = maximum;
          }
          sar = sar + af * (ep - sar);
          if (sar < vorHoch) sar = vorHoch;
          if (sar < neuHoch) sar = neuHoch;
        }
      }
    }
    return { sar: out, steigend: dir };
  }

  /** Average True Range nach Wilder (in Kurseinheiten, nicht in Prozent). */
  function atr(h, l, c, n) {
    var len = c.length, out = leer(len), i, tr, s = 0, a;
    if (len <= n) return out;
    for (i = 1; i < len; i++) {
      tr = Math.max(h[i] - l[i], Math.abs(h[i] - c[i - 1]), Math.abs(l[i] - c[i - 1]));
      if (i <= n) {
        s += tr;
        if (i === n) { a = s / n; out[i] = a; }
      } else {
        a = (a * (n - 1) + tr) / n;
        out[i] = a;
      }
    }
    return out;
  }

  var api = { sma: sma, ema: ema, bollinger: bollinger, rsi: rsi, macd: macd, dmiAdx: dmiAdx, parabolicSar: parabolicSar, atr: atr };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  root.Indikatoren = api;
})(typeof window !== 'undefined' ? window : this);

package hibiscus.depot.gui;

/**
 * Bricht lange Hilfetexte (Tooltips) in Zeilen um. Ohne Umbruch zeigt Windows einen langen Satz als eine einzige Zeile,
 * die ueber den ganzen Bildschirm laeuft und an den Raendern abgeschnitten wird. Die Zeilenbreite richtet sich nach dem
 * Bildschirm, auf dem das Fenster gerade steht: eine Zeile fuellt hoechstens etwa ein Drittel seiner Breite (mindestens
 * 40, hoechstens 100 Zeichen). Reine Rechnung ohne SWT, damit sie ohne Jameica testbar ist; die Anbindung an die
 * Bedienelemente steht in {@link HilfeButton}.
 */
public class HilfeText
{
  /** Weniger Zeichen je Zeile werden nie verlangt (sehr schmaler Bildschirm). */
  public final static int MIN_ZEICHEN = 40;

  /** Mehr Zeichen je Zeile werden nie verlangt (sehr breiter Bildschirm; lange Zeilen liest man schlecht). */
  public final static int MAX_ZEICHEN = 100;

  /** Zeichen je Zeile, wenn die Breite des Bildschirms oder der Schrift unbekannt ist. */
  public final static int UNBEKANNT_ZEICHEN = 80;

  /** Anteil der Bildschirmbreite, den eine Zeile der Hilfe hoechstens fuellen soll. */
  public final static double ANTEIL = 0.33;

  /**
   * @param bildschirmBreite Breite des Bildschirms in Pixeln (nutzbarer Bereich), 0 oder weniger, wenn unbekannt.
   * @param zeichenBreite mittlere Breite eines Zeichens der Schrift in Pixeln, 0 oder weniger, wenn unbekannt.
   * @return die Zahl der Zeichen je Zeile, zwischen {@link #MIN_ZEICHEN} und {@link #MAX_ZEICHEN}.
   */
  public static int zeichenProZeile(int bildschirmBreite, double zeichenBreite)
  {
    if (bildschirmBreite <= 0 || zeichenBreite <= 0)
      return UNBEKANNT_ZEICHEN;
    int n = (int) Math.floor(bildschirmBreite * ANTEIL / zeichenBreite);
    return Math.max(MIN_ZEICHEN, Math.min(MAX_ZEICHEN, n));
  }

  /**
   * Bricht den Text an Leerzeichen um, so dass keine Zeile laenger als {@code breite} Zeichen wird. Vorhandene
   * Zeilenumbrueche bleiben, jeder Absatz wird fuer sich umgebrochen; mehrere Leerzeichen hintereinander werden zu einem.
   * Ein einzelnes Wort, das laenger ist als die Zeile, bleibt ganz und steht allein in seiner Zeile.
   * @param text der Text, auch {@code null}.
   * @param breite die groesste Zeilenlaenge; kleiner als 1 gilt als {@link #UNBEKANNT_ZEICHEN}.
   * @return der umgebrochene Text, bei {@code null} wieder {@code null}.
   */
  public static String umbrechen(String text, int breite)
  {
    if (text == null)
      return null;
    if (breite < 1)
      breite = UNBEKANNT_ZEICHEN;
    String[] absaetze = text.split("\n", -1);
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < absaetze.length; ++i)
    {
      if (i > 0)
        out.append('\n');
      out.append(absatz(absaetze[i], breite));
    }
    return out.toString();
  }

  private static String absatz(String a, int breite)
  {
    StringBuilder out = new StringBuilder();
    int laenge = 0;
    for (String wort : a.split(" "))
    {
      if (wort.length() == 0)
        continue;
      if (laenge == 0)
      {
        out.append(wort);
        laenge = wort.length();
      }
      else if (laenge + 1 + wort.length() <= breite)
      {
        out.append(' ').append(wort);
        laenge += 1 + wort.length();
      }
      else
      {
        out.append('\n').append(wort);
        laenge = wort.length();
      }
    }
    return out.toString();
  }
}

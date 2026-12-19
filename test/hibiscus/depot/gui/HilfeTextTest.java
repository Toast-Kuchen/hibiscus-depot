package hibiscus.depot.gui;

/**
 * Prueft den Umbruch der Hilfetexte: Zeilenlaenge, Woerter bleiben heil, Absaetze bleiben, die Zeichenzahl folgt der
 * Breite des Bildschirms (und bleibt in den Grenzen). Reine Rechnung, ohne SWT.
 */
public class HilfeTextTest
{
  private static int fehler = 0;

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  private static int laengste(String text)
  {
    int m = 0;
    for (String z : text.split("\n", -1))
      m = Math.max(m, z.length());
    return m;
  }

  private static String glatt(String text)
  {
    return text.replace('\n', ' ').replaceAll(" +", " ").trim();
  }

  public static void main(String[] args)
  {
    String lang = "Holt die Tageskurse fuer alle Papiere aller Depots in einem Zug, so wie Kurse holen im Reiter Kurse, nur fuer alle "
        + "Depots; ein Papier, das in mehreren Depots liegt, kommt einmal dran. Danach werden die CSV-Depots neu bewertet und die "
        + "Seite neu gelesen. Der Wert der Depots, die per FinTS oder Flex abgerufen werden, aendert sich dadurch nicht: er kommt "
        + "von der Bank. Der Anbieter ist keine offizielle Schnittstelle und kann ausfallen; gesendet werden nur die Kennungen.";

    // Umbruch
    String kurz = "Oeffnet das Cockpit im Browser.";
    pruefe("kurzer Text bleibt unveraendert", HilfeText.umbrechen(kurz, 80).equals(kurz));
    for (int b : new int[] { 40, 60, 80, 100 })
    {
      String u = HilfeText.umbrechen(lang, b);
      pruefe("Zeile hoechstens " + b + " Zeichen (ist " + laengste(u) + ")", laengste(u) <= b);
      pruefe("kein Wort geht verloren oder wird zerschnitten (" + b + ")", glatt(u).equals(glatt(lang)));
      pruefe("lange Zeilen werden wirklich umgebrochen (" + b + ")", u.indexOf('\n') > 0 && u.split("\n").length >= lang.length() / b);
      pruefe("Zeilen sind gut gefuellt: keine ausser der letzten kuerzer als die Haelfte (" + b + ")", gutGefuellt(u, b));
    }
    pruefe("schmaler gibt mehr Zeilen", HilfeText.umbrechen(lang, 40).split("\n").length > HilfeText.umbrechen(lang, 100).split("\n").length);
    pruefe("Zeilen enden nie mit einem Leerzeichen und beginnen nie mit einem", keinLeerraumAmRand(HilfeText.umbrechen(lang, 60)));

    // Absaetze und Sonderfaelle
    String mehr = "Erster Absatz mit einigen Woertern darin.\nZweiter Absatz, der etwas laenger ist als der erste Absatz hier.\n\nNach Leerzeile.";
    String um = HilfeText.umbrechen(mehr, 30);
    pruefe("vorhandene Zeilenumbrueche bleiben (Leerzeile auch)", um.contains("\n\n") && um.startsWith("Erster Absatz mit einigen") && um.endsWith("\nNach Leerzeile."));
    pruefe("jeder Absatz wird fuer sich umgebrochen", laengste(um) <= 30 && um.split("\n", -1).length > mehr.split("\n", -1).length);
    pruefe("mehrere Leerzeichen werden eins", HilfeText.umbrechen("a   b    c", 80).equals("a b c"));
    pruefe("null bleibt null", HilfeText.umbrechen(null, 80) == null);
    pruefe("leerer Text bleibt leer", HilfeText.umbrechen("", 80).equals(""));
    String wort = "Kurz AbcdefghijklmnopqrstuvwxyzAbcdefghijklmnopqrstuvwxyz kurz";
    String uw = HilfeText.umbrechen(wort, 20);
    pruefe("ein zu langes Wort bleibt ganz und steht allein", uw.equals("Kurz\nAbcdefghijklmnopqrstuvwxyzAbcdefghijklmnopqrstuvwxyz\nkurz"));
    pruefe("Breite 0 oder negativ gilt als unbekannt (80)", HilfeText.umbrechen(lang, 0).equals(HilfeText.umbrechen(lang, 80)) && HilfeText.umbrechen(lang, -5).equals(HilfeText.umbrechen(lang, 80)));
    pruefe("genau passende Zeile bleibt eine Zeile", HilfeText.umbrechen("aaaa bbbb", 9).equals("aaaa bbbb") && HilfeText.umbrechen("aaaa bbbb", 8).equals("aaaa\nbbbb"));

    // Zeichen je Zeile nach Bildschirmbreite
    pruefe("1920 Pixel, Zeichen 7 Pixel: 90 Zeichen", HilfeText.zeichenProZeile(1920, 7.0) == 90);
    pruefe("1366 Pixel, Zeichen 7 Pixel: 64 Zeichen", HilfeText.zeichenProZeile(1366, 7.0) == 64);
    pruefe("sehr breit (3840): hoechstens 100", HilfeText.zeichenProZeile(3840, 7.0) == HilfeText.MAX_ZEICHEN);
    pruefe("sehr schmal (800): mindestens 40", HilfeText.zeichenProZeile(800, 7.0) == HilfeText.MIN_ZEICHEN);
    pruefe("groessere Schrift gibt weniger Zeichen", HilfeText.zeichenProZeile(1920, 9.0) < HilfeText.zeichenProZeile(1920, 7.0));
    pruefe("breiterer Bildschirm gibt nicht weniger Zeichen", HilfeText.zeichenProZeile(2560, 7.0) >= HilfeText.zeichenProZeile(1920, 7.0)
        && HilfeText.zeichenProZeile(1920, 7.0) >= HilfeText.zeichenProZeile(1366, 7.0));
    pruefe("unbekannte Breite oder Schrift: 80", HilfeText.zeichenProZeile(0, 7.0) == 80 && HilfeText.zeichenProZeile(1920, 0) == 80
        && HilfeText.zeichenProZeile(-1, -1) == 80);
    boolean alleInGrenzen = true;
    for (int w = 320; w <= 7680; w += 40)
      for (double z = 4.0; z <= 14.0; z += 0.5)
      {
        int n = HilfeText.zeichenProZeile(w, z);
        if (n < HilfeText.MIN_ZEICHEN || n > HilfeText.MAX_ZEICHEN)
          alleInGrenzen = false;
      }
    pruefe("immer zwischen 40 und 100", alleInGrenzen);
    pruefe("auf dem 1920er Bildschirm braucht der lange Text hoechstens sieben Zeilen",
        HilfeText.umbrechen(lang, HilfeText.zeichenProZeile(1920, 7.0)).split("\n").length <= 7);

    if (fehler > 0)
    {
      System.out.println(fehler + " FEHLER");
      System.exit(1);
    }
    System.out.println("HilfeTextTest: alles in Ordnung");
  }

  private static boolean gutGefuellt(String u, int b)
  {
    String[] z = u.split("\n");
    for (int i = 0; i < z.length - 1; ++i)
      if (z[i].length() < b / 2)
        return false;
    return true;
  }

  private static boolean keinLeerraumAmRand(String u)
  {
    for (String z : u.split("\n", -1))
      if (z.startsWith(" ") || z.endsWith(" "))
        return false;
    return true;
  }
}

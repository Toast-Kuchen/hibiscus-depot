package hibiscus.depot.kurse;

import java.io.IOException;

/**
 * Baut die HTML-Seite der Analyse zusammen: In die Vorlage kommen der Code der Indikatoren und der Startwert (Schnellwahl und gemerkter
 * Zustand). Reine Textarbeit; das Schreiben der Datei und das Laden der Vorlagen erledigt die Ansicht.
 */
public final class AnalyseSeite
{
  /** Stelle in der Vorlage fuer den Code der Indikatoren. */
  public final static String PLATZHALTER_INDIKATOREN = "/*INDIKATOREN*/";
  /** Stelle in der Vorlage fuer den Startwert (steht dort als "null", das heisst: Prototyp ohne Hibiscus). */
  public final static String PLATZHALTER_START = "/*ANALYSE_START*/null";

  private AnalyseSeite()
  {
  }

  /**
   * @param vorlage die Seite mit den beiden Platzhaltern.
   * @param indikatoren der Code der Indikatoren (JavaScript).
   * @param startJson der Startwert als JSON.
   * @return die fertige Seite.
   * @throws IOException wenn ein Platzhalter fehlt oder der Code der Indikatoren das umgebende script-Element beenden koennte.
   */
  public static String bauen(String vorlage, String indikatoren, String startJson) throws IOException
  {
    int a = vorlage.indexOf(PLATZHALTER_INDIKATOREN);
    int b = vorlage.indexOf(PLATZHALTER_START);
    if (a < 0 || b < 0)
      throw new IOException("Platzhalter in der Vorlage der Analyse fehlt.");
    if (indikatoren.toLowerCase().contains("</script"))
      throw new IOException("Der Code der Indikatoren darf kein script-Ende enthalten.");
    String mitCode = vorlage.substring(0, a) + indikatoren + vorlage.substring(a + PLATZHALTER_INDIKATOREN.length());
    int c = mitCode.indexOf(PLATZHALTER_START);
    return mitCode.substring(0, c) + sicher(startJson) + mitCode.substring(c + PLATZHALTER_START.length());
  }

  /**
   * JSON ist (bis auf U+2028/2029) gueltiger JavaScript-Code. "</" wird entschaerft, damit die Daten das umgebende script-Element nie
   * beenden koennen.
   * @param json der JSON-Text.
   * @return der Text, der in eine Seite eingebettet werden kann.
   */
  public static String sicher(String json)
  {
    return json.replace("</", "<\\/").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
  }
}

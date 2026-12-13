package hibiscus.depot.kurse;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.List;

/**
 * Test der Yahoo-Antwortleser mit erfundenen Antworten (kein Netzzugriff).
 */
public class YahooQuelleTest
{
  private static int fehler = 0;
  private final static SimpleDateFormat F = new SimpleDateFormat("yyyy-MM-dd");

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  public static void main(String[] args) throws Exception
  {
    // ---- Suche: deutsche Boersen zuerst
    String suche = "{\"quotes\":[" + "{\"symbol\":\"ABC\",\"exchDisp\":\"NASDAQ\",\"shortname\":\"Beispiel Inc\"},"
        + "{\"symbol\":\"ABC.F\",\"exchDisp\":\"Frankfurt\",\"longname\":\"Beispiel AG\"}," + "{\"symbol\":\"ABC.DE\",\"exchange\":\"GER\",\"shortname\":\"Beispiel AG kurz\"},"
        + "{\"symbol\":\"\"}," + "{\"nichts\":1}]}";
    List<Kursquelle.Treffer> t = YahooQuelle.parseSuche(suche);
    pruefe("drei brauchbare Treffer", t.size() == 3);
    pruefe("Xetra zuerst", "ABC.DE".equals(t.get(0).getSymbol()) && "GER".equals(t.get(0).getBoerse()) && "Beispiel AG kurz".equals(t.get(0).getName()));
    pruefe("Frankfurt danach", "ABC.F".equals(t.get(1).getSymbol()) && "Beispiel AG".equals(t.get(1).getName()));
    pruefe("Ausland zuletzt", "ABC".equals(t.get(2).getSymbol()));
    // Rangfolge: Xetra, Frankfurt, Euro-Boersen, kleine deutsche Plaetze, Rest, ohne Endung und Fremdplaetze zuletzt
    pruefe("Rang Xetra vor Frankfurt vor Euro-Boerse", YahooQuelle.rang("A.DE") < YahooQuelle.rang("A.F") && YahooQuelle.rang("A.F") < YahooQuelle.rang("A.MI")
        && YahooQuelle.rang("A.MI") == YahooQuelle.rang("A.AS"));
    pruefe("Rang kleine deutsche Plaetze nach Euro-Boersen", YahooQuelle.rang("A.MI") < YahooQuelle.rang("A.SG") && YahooQuelle.rang("A.SG") == YahooQuelle.rang("A.BE"));
    pruefe("Rang London nach den deutschen Plaetzen", YahooQuelle.rang("A.SG") < YahooQuelle.rang("A.L"));
    pruefe("Rang ohne Endung und Schweiz zuletzt", YahooQuelle.rang("A.L") < YahooQuelle.rang("A") && YahooQuelle.rang("A") == YahooQuelle.rang("A.SW"));
    String gemischt = "{\"quotes\":[{\"symbol\":\"E.L\"},{\"symbol\":\"E.SG\"},{\"symbol\":\"E\"},{\"symbol\":\"E.MI\"},{\"symbol\":\"E.DE\"}]}";
    List<Kursquelle.Treffer> g = YahooQuelle.parseSuche(gemischt);
    pruefe("Reihenfolge nach Rang", g.size() == 5 && "E.DE".equals(g.get(0).getSymbol()) && "E.MI".equals(g.get(1).getSymbol()) && "E.SG".equals(g.get(2).getSymbol())
        && "E.L".equals(g.get(3).getSymbol()) && "E".equals(g.get(4).getSymbol()));
    pruefe("leere Suche", YahooQuelle.parseSuche("{\"quotes\":[]}").size() == 0 && YahooQuelle.parseSuche("{}").size() == 0);
    try
    {
      YahooQuelle.parseSuche("<html>");
      pruefe("kaputte Suche muss IOException werfen", false);
    }
    catch (IOException e)
    {
      pruefe("kaputte Suche meldet lesbaren Fehler", e.getMessage().contains("nicht lesbar"));
    }

    // ---- Verlauf: Zeitstempel 08:00 Ortszeit (gmtoffset 7200), ein Tag ohne Kurs, ein Tag doppelt, Reihenfolge durcheinander
    String chart = "{\"chart\":{\"result\":[{\"meta\":{\"symbol\":\"ABC.DE\",\"currency\":\"EUR\",\"gmtoffset\":7200},"
        + "\"timestamp\":[1904022000,1903849200,1903935600,1903935700,1904281200],"
        + "\"indicators\":{\"quote\":[{\"close\":[12.5,10.25,null,11.0,0]}]}}],\"error\":null}}";
    Kursquelle.Verlauf v = YahooQuelle.parseVerlauf(chart);
    pruefe("Symbol und Waehrung", "ABC.DE".equals(v.getSymbol()) && "EUR".equals(v.getWaehrung()));
    pruefe("ohne instrumentType kein Typ", v.getTyp() == null);
    String mitTyp = "{\"chart\":{\"result\":[{\"meta\":{\"symbol\":\"ABC.DE\",\"currency\":\"EUR\",\"instrumentType\":\"ETF\",\"gmtoffset\":7200},"
        + "\"timestamp\":[1904022000],\"indicators\":{\"quote\":[{\"close\":[12.5]}]}}],\"error\":null}}";
    pruefe("instrumentType wird gelesen", "ETF".equals(YahooQuelle.parseVerlauf(mitTyp).getTyp()));
    pruefe("drei Tage (Null und 0 fehlen)", v.getTage().size() == 3 && v.getKurse().size() == 3);
    pruefe("aufsteigend sortiert", F.format(v.getTage().get(0)).equals("2030-05-01") && F.format(v.getTage().get(1)).equals("2030-05-02")
        && F.format(v.getTage().get(2)).equals("2030-05-03"));
    pruefe("Kurs 1.5.", v.getKurse().get(0).compareTo(new BigDecimal("10.25")) == 0);
    pruefe("doppelter Tag: der letzte gilt", v.getKurse().get(1).compareTo(new BigDecimal("11.0")) == 0);
    pruefe("Kurs 3.5.", v.getKurse().get(2).compareTo(new BigDecimal("12.5")) == 0);

    // spaeter Zeitstempel kurz vor Mitternacht UTC faellt mit gmtoffset auf den Folgetag
    String nacht = "{\"chart\":{\"result\":[{\"meta\":{\"symbol\":\"X.DE\",\"currency\":\"EUR\",\"gmtoffset\":7200},"
        + "\"timestamp\":[1903903200],\"indicators\":{\"quote\":[{\"close\":[5.5]}]}}],\"error\":null}}";
    Kursquelle.Verlauf vn = YahooQuelle.parseVerlauf(nacht);
    pruefe("gmtoffset bestimmt den Tag", vn.getTage().size() == 1 && F.format(vn.getTage().get(0)).equals("2030-05-02"));

    String ohneDaten = "{\"chart\":{\"result\":[{\"meta\":{\"symbol\":\"X.DE\",\"currency\":\"EUR\"},\"indicators\":{\"quote\":[{}]}}],\"error\":null}}";
    pruefe("ohne Zeitstempel leerer Verlauf", YahooQuelle.parseVerlauf(ohneDaten).getTage().size() == 0);

    String err = "{\"chart\":{\"result\":null,\"error\":{\"code\":\"Not Found\",\"description\":\"No data found, symbol may be delisted\"}}}";
    try
    {
      YahooQuelle.parseVerlauf(err);
      pruefe("Fehlerobjekt muss IOException werfen", false);
    }
    catch (IOException e)
    {
      pruefe("Fehlertext von Yahoo wird gezeigt", e.getMessage().startsWith("Yahoo meldet: ") && e.getMessage().contains("No data found"));
    }
    try
    {
      YahooQuelle.parseVerlauf("{\"chart\":{\"result\":[],\"error\":null}}");
      pruefe("leeres Ergebnis muss IOException werfen", false);
    }
    catch (IOException e)
    {
      pruefe("leeres Ergebnis hat Text", e.getMessage().length() > 0);
    }
    try
    {
      YahooQuelle.parseVerlauf("kein json");
      pruefe("Unsinn muss IOException werfen", false);
    }
    catch (IOException e)
    {
      pruefe("Unsinn hat Text", e.getMessage().contains("nicht lesbar"));
    }

    // ---- Eingaben werden geprueft, bevor etwas gesendet wird
    YahooQuelle q = new YahooQuelle();
    pruefe("Name", "Yahoo".equals(q.getName()));
    try
    {
      q.suche("keine isin & q=1");
      pruefe("ungueltige ISIN muss abgelehnt werden", false);
    }
    catch (IOException e)
    {
      pruefe("ungueltige ISIN abgelehnt", e.getMessage().contains("ISIN"));
    }
    try
    {
      q.sucheWkn("12345");
      pruefe("zu kurze WKN muss abgelehnt werden", false);
    }
    catch (IOException e)
    {
      pruefe("ungueltige WKN abgelehnt", e.getMessage().contains("WKN"));
    }
    try
    {
      q.sucheWkn("A1B2C3&q=");
      pruefe("WKN mit Sonderzeichen muss abgelehnt werden", false);
    }
    catch (IOException e)
    {
      pruefe("WKN mit Sonderzeichen abgelehnt", e.getMessage().contains("WKN"));
    }
    try
    {
      q.verlauf("A B/../C", F.parse("2030-05-01"), F.parse("2030-05-03"));
      pruefe("ungueltiges Symbol muss abgelehnt werden", false);
    }
    catch (IOException e)
    {
      pruefe("ungueltiges Symbol abgelehnt", e.getMessage().contains("Symbol"));
    }

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in YahooQuelleTest");
      System.exit(1);
    }
    System.out.println("YahooQuelleTest: alles in Ordnung");
  }
}

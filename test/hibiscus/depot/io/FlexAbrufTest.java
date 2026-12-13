package hibiscus.depot.io;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Test des Flex-Abrufs mit erfundenen Antworten, ohne Netz und ohne Wartezeit.
 */
public class FlexAbrufTest
{
  private static int fehler = 0;

  private final static String TOKEN = "ABCDEF0123456789";
  private final static String QUERY = "123456";

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  private final static String BERICHT = "<?xml version=\"1.0\"?><FlexQueryResponse><FlexStatements/></FlexQueryResponse>";

  private static String antwort(String status, String referenz, String code, String text)
  {
    return "<FlexStatementResponse timestamp=\"05 March, 2030 10:00 AM EST\"><Status>" + status + "</Status>"
        + (referenz != null ? "<ReferenceCode>" + referenz + "</ReferenceCode><Url>https://example.invalid/x</Url>" : "")
        + (code != null ? "<ErrorCode>" + code + "</ErrorCode><ErrorMessage>" + text + "</ErrorMessage>" : "")
        + "</FlexStatementResponse>";
  }

  /** Eine Attrappe des Netzes: beantwortet die Anfragen der Reihe nach und merkt sich die Adressen. */
  private static class Attrappe implements FlexAbruf.Verbindung
  {
    final List<String> adressen = new ArrayList<String>();
    final List<String> sende = new ArrayList<String>();
    final List<String> hole = new ArrayList<String>();

    public String hole(String adresse) throws IOException
    {
      this.adressen.add(adresse);
      List<String> liste = adresse.contains("/SendRequest?") ? this.sende : this.hole;
      if (liste.size() == 0)
        throw new IOException("Keine Antwort vorbereitet.");
      return liste.size() > 1 ? liste.remove(0) : liste.get(0);
    }
  }

  private static class Zaehler implements FlexAbruf.Pause
  {
    int mal = 0;

    public void warte(long ms)
    {
      ++this.mal;
    }
  }

  private static String fehlerBei(FlexAbruf a, String token, String query)
  {
    try
    {
      a.bericht(token, query);
      return null;
    }
    catch (IOException e)
    {
      return e.getMessage();
    }
  }

  public static void main(String[] args) throws Exception
  {
    // Erfolg: SendRequest, dann GetStatement mit dem Referenzcode
    Attrappe n = new Attrappe();
    n.sende.add(antwort("Success", "9988776655", null, null));
    n.hole.add(BERICHT);
    Zaehler z = new Zaehler();
    String xml = new FlexAbruf(n, z, 4, 1000L).bericht("  " + TOKEN + " ", QUERY + " ");
    pruefe("Bericht kommt unveraendert zurueck", BERICHT.equals(xml));
    pruefe("zwei Anfragen", n.adressen.size() == 2);
    pruefe("SendRequest mit Token, Query-ID und Version 3", n.adressen.get(0).equals(FlexAbruf.BASIS + "/SendRequest?t=" + TOKEN + "&q=" + QUERY + "&v=3"));
    pruefe("GetStatement mit Token und Referenzcode", n.adressen.get(1).equals(FlexAbruf.BASIS + "/GetStatement?t=" + TOKEN + "&q=9988776655&v=3"));
    pruefe("eine Pause vor der Abholung", z.mal == 1);
    pruefe("feste Adresse von IBKR", n.adressen.get(0).startsWith("https://ndcdyn.interactivebrokers.com/"));

    // Bericht noch in Arbeit: erneut fragen
    n = new Attrappe();
    n.sende.add(antwort("Success", "111", null, null));
    n.hole.add(antwort("Warn", null, "1019", "Statement generation in progress. Please try again shortly."));
    n.hole.add(antwort("Warn", null, "1019", "Statement generation in progress. Please try again shortly."));
    n.hole.add(BERICHT);
    z = new Zaehler();
    xml = new FlexAbruf(n, z, 5, 1000L).bericht(TOKEN, QUERY);
    pruefe("nach zwei Wartefaellen kommt der Bericht", BERICHT.equals(xml) && n.adressen.size() == 4 && z.mal == 3);

    // Zu lange in Arbeit
    n = new Attrappe();
    n.sende.add(antwort("Success", "111", null, null));
    n.hole.add(antwort("Warn", null, "1019", "Statement generation in progress. Please try again shortly."));
    z = new Zaehler();
    String f = fehlerBei(new FlexAbruf(n, z, 3, 1000L), TOKEN, QUERY);
    pruefe("nach drei Versuchen Meldung, nicht endlos", f != null && f.contains("noch nicht fertig") && n.hole.size() == 1 && n.adressen.size() == 4);

    // Wiederholbarer Fehler bei SendRequest
    n = new Attrappe();
    n.sende.add(antwort("Fail", null, "1018", "Too many requests"));
    n.sende.add(antwort("Success", "222", null, null));
    n.hole.add(BERICHT);
    xml = new FlexAbruf(n, new Zaehler(), 3, 1000L).bericht(TOKEN, QUERY);
    pruefe("zu viele Anfragen: zweiter Versuch gelingt", BERICHT.equals(xml));

    // Fehler, die nicht von selbst vergehen
    n = new Attrappe();
    n.sende.add(antwort("Fail", null, "1012", "Token has expired."));
    f = fehlerBei(new FlexAbruf(n, new Zaehler(), 3, 1000L), TOKEN, QUERY);
    pruefe("abgelaufenes Token: klare Meldung, kein zweiter Versuch", f != null && f.contains("abgelaufen") && n.adressen.size() == 1);
    n = new Attrappe();
    n.sende.add(antwort("Fail", null, "1015", "Token is invalid."));
    f = fehlerBei(new FlexAbruf(n, new Zaehler(), 3, 1000L), TOKEN, QUERY);
    pruefe("ungueltiges Token: Meldung", f != null && f.contains("Token"));
    n = new Attrappe();
    n.sende.add(antwort("Fail", null, "1014", "Query is invalid."));
    f = fehlerBei(new FlexAbruf(n, new Zaehler(), 3, 1000L), TOKEN, QUERY);
    pruefe("ungueltige Query-ID: Meldung", f != null && f.contains("Query-ID"));
    n = new Attrappe();
    n.sende.add(antwort("Fail", null, "1013", "IP restriction."));
    f = fehlerBei(new FlexAbruf(n, new Zaehler(), 3, 1000L), TOKEN, QUERY);
    pruefe("IP-Beschraenkung: Meldung", f != null && f.contains("IP"));
    n = new Attrappe();
    n.sende.add(antwort("Fail", null, "4711", "Etwas Unbekanntes."));
    f = fehlerBei(new FlexAbruf(n, new Zaehler(), 3, 1000L), TOKEN, QUERY);
    pruefe("unbekannter Code: Code und Text von IBKR", f != null && f.contains("4711") && f.contains("Etwas Unbekanntes"));
    n = new Attrappe();
    n.sende.add(antwort("Success", "333", null, null));
    n.hole.add(antwort("Fail", null, "1003", "Statement is not available."));
    f = fehlerBei(new FlexAbruf(n, new Zaehler(), 3, 1000L), TOKEN, QUERY);
    pruefe("Fehler bei GetStatement: Meldung", f != null && f.contains("nicht bereit"));

    // Weder Token noch Query-ID stehen je in einer Meldung
    boolean ohneGeheimnis = true;
    String[] codes = new String[] {"1012", "1015", "1014", "1013", "1018", "1019", "4711", "1003"};
    for (String code : codes)
    {
      Attrappe a = new Attrappe();
      a.sende.add(antwort("Fail", null, code, "Meldung ohne Geheimnis"));
      String m = fehlerBei(new FlexAbruf(a, new Zaehler(), 2, 1L), TOKEN, QUERY);
      if (m == null || m.contains(TOKEN) || m.contains("t=") || m.contains("http"))
        ohneGeheimnis = false;
    }
    pruefe("keine Meldung enthaelt Token oder Adresse", ohneGeheimnis);

    // Eingaben pruefen, bevor etwas gesendet wird
    n = new Attrappe();
    pruefe("leeres Token abgelehnt", fehlerBei(new FlexAbruf(n, new Zaehler(), 2, 1L), "", QUERY) != null);
    pruefe("Token mit Sonderzeichen abgelehnt", fehlerBei(new FlexAbruf(n, new Zaehler(), 2, 1L), "abc&q=1&v=3 xx", QUERY) != null);
    pruefe("Query-ID mit Buchstaben abgelehnt", fehlerBei(new FlexAbruf(n, new Zaehler(), 2, 1L), TOKEN, "12ab") != null);
    pruefe("fehlende Query-ID abgelehnt", fehlerBei(new FlexAbruf(n, new Zaehler(), 2, 1L), TOKEN, null) != null);
    pruefe("bei falschen Eingaben geht nichts raus", n.adressen.size() == 0);

    // Antwort ist kein XML (zum Beispiel eine Fehlerseite)
    n = new Attrappe();
    n.sende.add("<html><body>Service Unavailable</body></html >");
    f = fehlerBei(new FlexAbruf(n, new Zaehler(), 2, 1L), TOKEN, QUERY);
    pruefe("unerwartete Antwort: Meldung", f != null);
    n = new Attrappe();
    n.sende.add("Datum;Wert");
    f = fehlerBei(new FlexAbruf(n, new Zaehler(), 2, 1L), TOKEN, QUERY);
    pruefe("Text statt XML: Meldung nennt das Format", f != null && f.contains("XML"));

    // Netzfehler: die Meldung der Verbindung wird unveraendert weitergegeben
    FlexAbruf.Verbindung kaputt = new FlexAbruf.Verbindung()
    {
      public String hole(String adresse) throws IOException
      {
        throw new IOException("Keine Verbindung zu Interactive Brokers m\u00f6glich (SocketTimeoutException).");
      }
    };
    f = fehlerBei(new FlexAbruf(kaputt, new Zaehler(), 2, 1L), TOKEN, QUERY);
    pruefe("Netzfehler kommt als Meldung an", f != null && f.contains("Verbindung"));

    // Abbruch beim Warten
    FlexAbruf.Pause abbruch = new FlexAbruf.Pause()
    {
      public void warte(long ms) throws InterruptedException
      {
        throw new InterruptedException();
      }
    };
    n = new Attrappe();
    n.sende.add(antwort("Success", "444", null, null));
    n.hole.add(BERICHT);
    f = fehlerBei(new FlexAbruf(n, abbruch, 2, 1L), TOKEN, QUERY);
    pruefe("Abbruch beim Warten: Meldung", f != null && f.contains("Abgebrochen"));
    Thread.interrupted(); // Unterbrechungsmerkmal fuer den Rest des Tests zuruecksetzen

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in FlexAbrufTest");
      System.exit(1);
    }
    System.out.println("FlexAbrufTest: alles in Ordnung");
  }
}

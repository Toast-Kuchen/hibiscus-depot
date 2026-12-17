package hibiscus.depot.konto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import hibiscus.depot.konto.AusgeblendeteQuellen.Bestand;
import hibiscus.depot.model.Depot;

/** Prueft das Ausblenden der Quellen (erfundene Zahlen und Namen, kein Hibiscus noetig). */
public class AusgeblendeteQuellenTest
{
  private static int fehler = 0;

  private static void pruefe(boolean ok, String text)
  {
    if (ok)
      System.out.println("ok   " + text);
    else
    {
      System.out.println("FEHL " + text);
      fehler++;
    }
  }

  /** Ein Speicher im Arbeitsspeicher. */
  private static class Mem implements AusgeblendeteQuellen.Speicher
  {
    String[] inhalt;
    int geschrieben = 0;
    boolean wirft = false;

    public String[] lesen()
    {
      if (this.wirft)
        throw new IllegalStateException("kaputt");
      return this.inhalt;
    }

    public void schreiben(String[] werte)
    {
      this.inhalt = werte;
      this.geschrieben++;
    }
  }

  private static List<String> namen(String... n)
  {
    return new ArrayList<String>(Arrays.asList(n));
  }

  public static void main(String[] args)
  {
    // Anfang: nichts ausgeblendet
    Mem m = new Mem();
    AusgeblendeteQuellen a = new AusgeblendeteQuellen(m);
    pruefe(a.alle().isEmpty(), "ohne gespeicherte Namen ist nichts ausgeblendet");
    for (Quelle q : Quelle.values())
      pruefe(!a.istAusgeblendet(q), "anfangs nicht ausgeblendet: " + q.getAnzeige());
    pruefe(a.depotNummern().isEmpty(), "anfangs keine Depotnummern");

    // Ausblenden ohne Daten
    pruefe(a.ausblenden(Quelle.INTERACTIVE_BROKERS, Bestand.leer()) == null, "leere Quelle laesst sich ausblenden");
    pruefe(a.istAusgeblendet(Quelle.INTERACTIVE_BROKERS), "Interactive Brokers ist danach ausgeblendet");
    pruefe(!a.istAusgeblendet(Quelle.BITPANDA), "andere Quellen bleiben sichtbar");
    pruefe(a.ausblenden(Quelle.OPENBANK, null) == null, "null als Bestand zaehlt wie leer");
    pruefe(a.ausblenden(Quelle.BITPANDA, Bestand.leer()) == null, "Bitpanda ausgeblendet");
    pruefe(a.ausblenden(Quelle.TRADE_REPUBLIC, Bestand.leer()) == null, "Trade Republic ausgeblendet");
    pruefe(a.alle().size() == 4, "vier Quellen ausgeblendet");

    // Depotnummern: nur die mit Platzhalter-Depot
    Set<Integer> nr = a.depotNummern();
    pruefe(nr.size() == 3 && nr.contains(Integer.valueOf(Depot.ID_IBKR)) && nr.contains(Integer.valueOf(Depot.ID_TRADE_REPUBLIC))
        && nr.contains(Integer.valueOf(Depot.ID_BITPANDA)), "Depotnummern der drei Broker, Openbank hat keines");
    pruefe(Quelle.OPENBANK.getDepotId() == null && Quelle.ING.getDepotId() == null && Quelle.EASYBANK.getDepotId() == null,
        "Openbank, ING und easyBank haben keine Depotnummer");
    for (Quelle q : Quelle.values())
    {
      if (q.getDepotId() != null)
        pruefe(Quelle.fuerDepot(q.getDepotId().intValue()) == q, "Depotnummer und Quelle passen zusammen: " + q.getAnzeige());
    }

    // Einblenden
    a.einblenden(Quelle.BITPANDA);
    pruefe(!a.istAusgeblendet(Quelle.BITPANDA) && a.alle().size() == 3, "Einblenden holt nur diese Quelle zurueck");
    int vor = m.geschrieben;
    a.einblenden(Quelle.BITPANDA);
    pruefe(m.geschrieben == vor, "Einblenden einer sichtbaren Quelle schreibt nichts");
    a.alleEinblenden();
    pruefe(a.alle().isEmpty() && a.depotNummern().isEmpty(), "alle wieder eingeblendet");
    vor = m.geschrieben;
    a.alleEinblenden();
    pruefe(m.geschrieben == vor, "alle einblenden ohne Ausgeblendete schreibt nichts");

    // Hindernisse: Daten
    Mem m2 = new Mem();
    AusgeblendeteQuellen b = new AusgeblendeteQuellen(m2);
    String g = b.ausblenden(Quelle.TRADE_REPUBLIC, new Bestand(3, 12, 0, 40, 0, null));
    pruefe(g != null && !b.istAusgeblendet(Quelle.TRADE_REPUBLIC), "Quelle mit Staenden wird nicht ausgeblendet");
    pruefe(m2.geschrieben == 0, "bei einem Hindernis wird nichts geschrieben");
    pruefe(g != null && g.contains("3 St\u00e4nde") && g.contains("12 Positionen") && g.contains("40 CSV-Zeilen") && g.contains("Trade Republic"),
        "der Grund nennt die Zahlen: " + g);
    pruefe(g != null && g.contains("nichts gel\u00f6scht"), "der Grund sagt, dass nichts geloescht wird");
    pruefe(AusgeblendeteQuellen.hindernis(Quelle.ING, new Bestand(0, 0, 1, 0, 0, null)) != null, "ein einziger Umsatz genuegt als Hindernis");
    pruefe(AusgeblendeteQuellen.hindernis(Quelle.ING, new Bestand(1, 0, 0, 0, 0, null)) != null, "ein einziger Stand genuegt als Hindernis");
    pruefe(AusgeblendeteQuellen.hindernis(Quelle.ING, new Bestand(0, 1, 0, 0, 0, null)) != null, "eine einzige Position genuegt als Hindernis");
    pruefe(AusgeblendeteQuellen.hindernis(Quelle.ING, new Bestand(0, 0, 0, 1, 0, null)) != null, "eine einzige CSV-Zeile genuegt als Hindernis");
    String eins = AusgeblendeteQuellen.hindernis(Quelle.ING, new Bestand(1, 0, 1, 0, 0, null));
    pruefe(eins != null && eins.contains("1 Stand ") && eins.contains("1 Umsatz)") && eins.contains("1 Stand und 1 Umsatz"), "Einzahl und und-Verbindung: " + eins);

    // Hindernisse: Zuordnung der Salden
    String z = AusgeblendeteQuellen.hindernis(Quelle.BITPANDA, new Bestand(0, 0, 0, 0, 1, null));
    pruefe(z != null && z.contains("Salden in Hibiscus"), "Zuordnung der Salden ist ein Hindernis");

    // Hindernisse: Konto in Hibiscus
    String k1 = AusgeblendeteQuellen.hindernis(Quelle.OPENBANK, new Bestand(0, 0, 0, 0, 0, namen("Testkonto Alpha")));
    pruefe(k1 != null && k1.contains("Testkonto Alpha") && k1.contains("Deaktiviere"), "ein Konto in Hibiscus ist ein Hindernis, der Weg steht dabei");
    String k2 = AusgeblendeteQuellen.hindernis(Quelle.OPENBANK, new Bestand(0, 0, 0, 0, 0, namen("Testkonto Alpha", "Testkonto Beta")));
    pruefe(k2 != null && k2.contains("mehrere") && k2.contains("Testkonto Beta"), "mehrere Konten werden alle genannt");
    pruefe(b.ausblenden(Quelle.OPENBANK, new Bestand(0, 0, 0, 0, 0, namen("Testkonto Alpha"))) != null && !b.istAusgeblendet(Quelle.OPENBANK),
        "Quelle mit Konto in Hibiscus bleibt sichtbar");
    pruefe(AusgeblendeteQuellen.hindernis(Quelle.OPENBANK, new Bestand(0, 0, 0, 0, 0, new ArrayList<String>())) == null, "leere Kontenliste ist kein Hindernis");

    // Robustheit beim Lesen
    Mem m3 = new Mem();
    m3.inhalt = new String[] {"BITPANDA", " ING ", "gibtsNicht", null, ""};
    AusgeblendeteQuellen c = new AusgeblendeteQuellen(m3);
    pruefe(c.alle().size() == 2 && c.istAusgeblendet(Quelle.BITPANDA) && c.istAusgeblendet(Quelle.ING), "unbekannte Namen und null werden uebergangen, Leerraum auch");
    c.einblenden(Quelle.BITPANDA);
    pruefe(m3.inhalt.length == 1 && "ING".equals(m3.inhalt[0]), "beim Schreiben bleiben nur gueltige Namen: " + Arrays.toString(m3.inhalt));
    m3.wirft = true;
    pruefe(c.alle().isEmpty() && c.depotNummern().isEmpty(), "ist der Speicher nicht lesbar, ist nichts ausgeblendet (es verschwindet nichts)");
    m3.inhalt = null;
    m3.wirft = false;
    pruefe(c.alle().isEmpty(), "null im Speicher heisst nichts ausgeblendet");

    // Mehrfaches Ausblenden derselben Quelle
    Mem m4 = new Mem();
    AusgeblendeteQuellen d = new AusgeblendeteQuellen(m4);
    d.ausblenden(Quelle.EASYBANK, Bestand.leer());
    d.ausblenden(Quelle.EASYBANK, Bestand.leer());
    pruefe(m4.inhalt.length == 1 && "EASYBANK".equals(m4.inhalt[0]), "doppeltes Ausblenden legt den Namen nur einmal ab");

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler");
      System.exit(1);
    }
    System.out.println("alles in Ordnung");
  }
}

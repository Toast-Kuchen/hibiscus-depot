package hibiscus.depot.model;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import hibiscus.depot.io.BitpandaLeser;
import hibiscus.depot.io.BitpandaLeserTest;
import hibiscus.depot.io.TradeRepublicLeser;
import hibiscus.depot.io.TradeRepublicLeserTest;

/**
 * Test der Berechnung von Bestand, Bargeld und Bewertung aus den Zeilen des Exports, mit erfundenen Daten
 * (die kleine Beispieldatei aus TradeRepublicLeserTest; die Zahlen sind von Hand nachgerechnet).
 */
public class CsvRechnerTest
{
  private static int fehler = 0;
  private final static SimpleDateFormat TAG = new SimpleDateFormat("yyyy-MM-dd");

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  private static BigDecimal d(String s)
  {
    return new BigDecimal(s);
  }

  private static boolean gleich(String soll, BigDecimal ist)
  {
    return ist != null && new BigDecimal(soll).compareTo(ist) == 0;
  }

  private static Date tag(String s) throws Exception
  {
    return TAG.parse(s);
  }

  private static FlexBericht.Tag tagVon(FlexBericht b, String s)
  {
    for (FlexBericht.Tag t : b.getTage())
    {
      if (s.equals(TAG.format(t.getTag())))
        return t;
    }
    return null;
  }

  private static Position position(FlexBericht.Tag t, String schluessel)
  {
    for (Position p : t.getPositionen())
    {
      if (schluessel.equals(p.getIsin()))
        return p;
    }
    return null;
  }

  private static Position bargeld(FlexBericht.Tag t)
  {
    for (Position p : t.getPositionen())
    {
      if (CsvQuelle.TRADE_REPUBLIC.getBargeldName().equals(p.getName()))
        return p;
    }
    return null;
  }

  private static Kurs kurs(String isin, String tag, String kurs, String quelle) throws Exception
  {
    Kurs k = new Kurs();
    k.setIsin(isin);
    k.setTag(TAG.parse(tag));
    k.setKurs(new BigDecimal(kurs));
    k.setEinheit("EUR");
    k.setQuelle(quelle);
    return k;
  }

  private static Map<String, Kurs> kurse(Kurs... k)
  {
    Map<String, Kurs> m = new HashMap<String, Kurs>();
    for (Kurs x : k)
      m.put(Rueckrechnung.kursSchluessel(x.getIsin(), x.getTag()), x);
    return m;
  }

  public static void main(String[] args) throws Exception
  {
    List<CsvBuchung> b = TradeRepublicLeser.lies(TradeRepublicLeserTest.beispiel()).buchungen;
    pruefe("Beispiel hat 7 Zeilen", b.size() == 7);
    FlexBericht r = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, b, null, tag("2030-02-01"));

    // Tage: eine Zeile je Tag mit Buchungen plus der heutige
    pruefe("8 Tage", r.getTage().size() == 8);
    String[] tage = {"2030-01-02", "2030-01-03", "2030-01-04", "2030-01-10", "2030-01-11", "2030-01-12", "2030-01-15", "2030-02-01"};
    String[] summen = {"1000.00", "999.00", "999.00", "1003.00", "1025.00", "1027.00", "1076.00", "1076.00"};
    for (int i = 0; i < tage.length; ++i)
    {
      FlexBericht.Tag t = tagVon(r, tage[i]);
      pruefe("Tag " + tage[i] + " vorhanden mit Summe " + summen[i] + ", ist " + (t == null ? "fehlt" : t.getNettovermoegen()), t != null && gleich(summen[i], t.getNettovermoegen()));
      pruefe("Waehrung EUR am " + tage[i], t != null && "EUR".equals(t.getWaehrung()));
      BigDecimal posSumme = BigDecimal.ZERO;
      if (t != null)
      {
        for (Position pp : t.getPositionen())
          posSumme = posSumme.add(pp.getWert());
      }
      pruefe("jeder Tag hat Positionen, ihre Summe ist die Summe des Standes: " + tage[i], t != null && t.getPositionen().size() > 0 && posSumme.compareTo(t.getNettovermoegen()) == 0);
    }
    pruefe("keine Hinweise: " + r.getHinweise(), r.getHinweise().size() == 0);

    FlexBericht.Tag neu = tagVon(r, "2030-02-01");
    pruefe("neuester Tag: 2 Papiere plus Bargeld", neu.getPositionen().size() == 3);
    Position aktie = position(neu, "XX0000000001");
    pruefe("Aktie: Bestand 6, Kurs 25 vom Verkauf, Wert 150", aktie != null && gleich("6", aktie.getStueck()) && gleich("25.00", aktie.getKurs()) && gleich("150.00", aktie.getWert()));
    pruefe("Aktie: Einstandskurs 20.10 (201 Kosten, nach Verkauf von 4 von 10 noch 120.60)", aktie != null && gleich("20.10", aktie.getEinstandskurs()) && "EUR".equals(aktie.getEinstandEinheit()));
    pruefe("Aktie: Herkunft des Kurses genannt", aktie != null && aktie.getKursArt().contains("Trade Republic") && aktie.getKursArt().contains("15.01.2030"));
    Position coin = position(neu, "AAA");
    pruefe("Krypto unter dem Code der Bank: Bestand 0.6, Kurs 120, Wert 72", coin != null && gleich("0.6", coin.getStueck()) && gleich("120.00", coin.getKurs()) && gleich("72.00", coin.getWert()));
    pruefe("Krypto: Einstandskurs 103.333333 (62 durch 0.6)", coin != null && gleich("103.333333", coin.getEinstandskurs()));
    pruefe("Krypto: Name aus dem Export mit Kuerzel", coin != null && "Beispielcoin (AAA)".equals(coin.getName()));
    pruefe("Krypto: Klasse Krypto", coin != null && Anlageklasse.KRYPTO.getName().equals(coin.getKlasse()));
    FlexBericht.Tag frueh = tagVon(r, "2030-01-02");
    pruefe("erster Tag: nur das Bargeld, Klasse Bargeld", frueh != null && frueh.getPositionen().size() == 1 && frueh.getPositionen().get(0).getIsin() == null
        && Anlageklasse.BARGELD.getName().equals(frueh.getPositionen().get(0).getKlasse()));
    FlexBericht.Tag mitte = tagVon(r, "2030-01-11");
    Position coinMitte = position(mitte, "AAA");
    pruefe("fruehe Tage kennen die Muenze mit Namen und Klasse", coinMitte != null && "Beispielcoin (AAA)".equals(coinMitte.getName())
        && Anlageklasse.KRYPTO.getName().equals(coinMitte.getKlasse()));
    Position geld = bargeld(neu);
    pruefe("Bargeld 854.00 ohne ISIN", geld != null && gleich("854.00", geld.getWert()) && geld.getIsin() == null && "EUR".equals(geld.getWertWaehrung()));
    pruefe("Bargeld hat keinen Einstandskurs", geld != null && geld.getEinstandskurs() == null && geld.getStueck() == null);
    pruefe("Summe der Positionen ist die Summe des Tages", gleich("1076.00", Auswertung.summe(neu.getPositionen())));
    pruefe("Quelle CSV", aktie != null && CsvRechner.QUELLE.equals(aktie.getQuelle()) && "CSV".equals(CsvRechner.QUELLE));

    // Reihenfolge der Zeilen und doppelte Berechnung aendern nichts
    List<CsvBuchung> gemischt = new ArrayList<CsvBuchung>(b);
    Collections.reverse(gemischt);
    FlexBericht r2 = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, gemischt, null, tag("2030-02-01"));
    pruefe("Reihenfolge der Eingabe egal", r2.getTage().size() == 8 && gleich("1076.00", tagVon(r2, "2030-02-01").getNettovermoegen()));

    // Gespeicherte Kurse: ein neuerer gilt, ein Kurs nach dem Tag nie rueckwirkend, bei gleichem Tag gewinnt der gespeicherte
    FlexBericht r3 = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, b, kurse(kurs("XX0000000001", "2030-01-31", "30.00", "Yahoo")), tag("2030-02-01"));
    Position a3 = position(tagVon(r3, "2030-02-01"), "XX0000000001");
    pruefe("neuerer gespeicherter Kurs gilt: " + (a3 != null ? a3.getKurs() : null), a3 != null && gleich("30.00", a3.getKurs()) && gleich("180.00", a3.getWert()));
    pruefe("Kursart nennt Yahoo und den Tag", a3 != null && a3.getKursArt().contains("Yahoo") && a3.getKursArt().contains("31.01.2030"));
    pruefe("neuer Gesamtwert 1106", gleich("1106.00", tagVon(r3, "2030-02-01").getNettovermoegen()));
    pruefe("fruehere Tage bleiben, wie sie waren", gleich("1076.00", tagVon(r3, "2030-01-15").getNettovermoegen()) && gleich("1027.00", tagVon(r3, "2030-01-12").getNettovermoegen()));
    FlexBericht r4 = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, b, kurse(kurs("XX0000000001", "2030-01-15", "26.00", "Yahoo")), tag("2030-02-01"));
    pruefe("gleicher Tag: gespeicherter Kurs gewinnt", gleich("26.00", position(tagVon(r4, "2030-02-01"), "XX0000000001").getKurs()));
    pruefe("gleicher Tag: auch am Tag selbst", gleich("156.00", position(tagVon(r4, "2030-02-01"), "XX0000000001").getWert())
        && gleich("1082.00", tagVon(r4, "2030-01-15").getNettovermoegen()));
    FlexBericht r5 = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, b, kurse(kurs("XX0000000001", "2030-01-10", "10.00", "Yahoo")), tag("2030-02-01"));
    pruefe("aelterer gespeicherter Kurs verdraengt den Kurs aus dem Export nicht", gleich("25.00", position(tagVon(r5, "2030-02-01"), "XX0000000001").getKurs()));
    pruefe("... gilt aber an dem Tag, an dem er der juengste ist", gleich("10.00", tagVon(r5, "2030-01-10").getNettovermoegen().subtract(d("753")).subtract(d("50")).divide(d("10"))));
    // Kurse in fremder Einheit werden nicht benutzt
    Kurs fremd = kurs("XX0000000001", "2030-01-31", "99.00", "Yahoo");
    fremd.setEinheit("USD");
    FlexBericht r6 = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, b, kurse(fremd), tag("2030-02-01"));
    pruefe("Kurs in USD wird nicht benutzt", gleich("25.00", position(tagVon(r6, "2030-02-01"), "XX0000000001").getKurs()));

    // Der heutige Tag liegt vor dem letzten Eintrag: dann gilt der letzte Eintrag
    FlexBericht r7 = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, b, null, tag("2030-01-01"));
    pruefe("heute vor der letzten Zeile: der Tag der letzten Zeile ist der neueste", r7.getTage().size() == 7 && tagVon(r7, "2030-01-15").getPositionen().size() == 3);

    // Ohne Kurs: Papier steht ohne Wert in der Aufstellung, Summe ohne das Papier, Hinweis
    CsvBuchung ohne = new CsvBuchung();
    ohne.setTransaktion("o-1");
    ohne.setTag(tag("2030-01-20"));
    ohne.setZeit("2030-01-20T09:00:00.000Z");
    ohne.setArt("FREE_RECEIPT");
    ohne.setKlasse("STOCK");
    ohne.setName("Beispiel Ohne Kurs");
    ohne.setSymbol("XX0000000009");
    ohne.setSchluessel("XX0000000009");
    ohne.setStueck(d("3"));
    List<CsvBuchung> mitOhne = new ArrayList<CsvBuchung>(b);
    mitOhne.add(ohne);
    FlexBericht r8 = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, mitOhne, null, tag("2030-02-01"));
    Position p8 = position(tagVon(r8, "2030-02-01"), "XX0000000009");
    pruefe("Papier ohne Kurs bleibt in der Aufstellung ohne Wert", p8 != null && p8.getWert() == null && p8.getKurs() == null && "kein Kurs".equals(p8.getKursArt()));
    pruefe("Summe ohne das Papier ohne Kurs", gleich("1076.00", tagVon(r8, "2030-02-01").getNettovermoegen()));
    pruefe("fruehere Tage mit einem Papier ohne Kurs werden nicht gespeichert", tagVon(r8, "2030-01-20") == null);
    pruefe("Hinweis zu fehlenden Kursen", String.valueOf(r8.getHinweise()).contains("ohne Kurs"));

    // Negativer Bestand und negatives Bargeld werden gemeldet
    CsvBuchung verkauf = new CsvBuchung();
    verkauf.setTransaktion("n-1");
    verkauf.setTag(tag("2030-03-01"));
    verkauf.setZeit("2030-03-01T09:00:00.000Z");
    verkauf.setArt("SELL");
    verkauf.setKlasse("STOCK");
    verkauf.setName("Beispiel Fehlt");
    verkauf.setSymbol("XX0000000008");
    verkauf.setSchluessel("XX0000000008");
    verkauf.setStueck(d("-2"));
    verkauf.setKurs(d("10"));
    verkauf.setBetrag(d("20"));
    CsvBuchung abbuchung = new CsvBuchung();
    abbuchung.setTransaktion("n-2");
    abbuchung.setTag(tag("2030-03-02"));
    abbuchung.setZeit("2030-03-02T09:00:00.000Z");
    abbuchung.setArt("TRANSFER_OUTBOUND");
    abbuchung.setBetrag(d("-5000"));
    List<CsvBuchung> neg = new ArrayList<CsvBuchung>();
    neg.add(verkauf);
    neg.add(abbuchung);
    FlexBericht r9 = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, neg, null, tag("2030-03-02"));
    String h9 = String.valueOf(r9.getHinweise());
    pruefe("negativer Bestand gemeldet: " + h9, h9.contains("negativ") && h9.contains("Beispiel Fehlt"));
    pruefe("negatives Bargeld gemeldet", h9.contains("Bargeld w") && h9.contains("-4980.00"));
    pruefe("Papier mit negativem Bestand steht nicht in der Aufstellung", position(tagVon(r9, "2030-03-02"), "XX0000000008") == null);

    // Krypto ohne Code der Bank: das Kuerzel ist der Schluessel
    CsvBuchung k1 = new CsvBuchung();
    k1.setTransaktion("k-1");
    k1.setTag(tag("2030-04-01"));
    k1.setZeit("2030-04-01T09:00:00.000Z");
    k1.setArt("FREE_RECEIPT");
    k1.setKlasse("CRYPTO");
    k1.setName("Beispielcoin B");
    k1.setSymbol("BBB");
    k1.setStueck(d("2"));
    k1.setKurs(d("5"));
    List<CsvBuchung> kr = new ArrayList<CsvBuchung>();
    kr.add(k1);
    FlexBericht r10 = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, kr, null, tag("2030-04-01"));
    pruefe("Krypto ohne Code: Kuerzel als Schluessel", position(tagVon(r10, "2030-04-01"), "BBB") != null && gleich("10.00", position(tagVon(r10, "2030-04-01"), "BBB").getWert()));
    Map<String, String> kk = CsvRechner.kryptoKuerzel(b);
    pruefe("Kuerzel der Kryptowerte", kk.size() == 1 && "AAA".equals(kk.get("AAA")));

    // Bitpanda: Beispieldatei aus BitpandaLeserTest (Bargeld 50, AAA 0.603 mit Einstand 60.30, BBB 2 mit Einstand 40)
    List<CsvBuchung> bp = BitpandaLeser.lies(BitpandaLeserTest.beispiel()).buchungen;
    FlexBericht rb = CsvRechner.berechne(CsvQuelle.BITPANDA, bp, null, tag("2030-03-01"));
    pruefe("Bitpanda: 4 Tage (3 Buchungstage plus heute)", rb.getTage().size() == 4);
    FlexBericht.Tag bt = tagVon(rb, "2030-03-01");
    Position ba = bt != null ? position(bt, "AAA") : null;
    Position bbb = bt != null ? position(bt, "BBB") : null;
    pruefe("Bitpanda: AAA 0.603, Kurs aus dem Kauf, Wert 60.30", ba != null && gleich("0.603", ba.getStueck()) && gleich("100", ba.getKurs()) && gleich("60.30", ba.getWert()));
    pruefe("Bitpanda: AAA Einstand = Kaufbetrag plus Belohnung zum Euro-Wert: 60.30, Einstandskurs 100", ba != null && gleich("100", ba.getEinstandskurs())
        && ba.getKursArt() != null && ba.getKursArt().startsWith("Bitpanda vom 05.01.2030"));
    pruefe("Bitpanda: BBB 2, Wert 40.00, Einstandskurs 20", bbb != null && gleich("2", bbb.getStueck()) && gleich("40.00", bbb.getWert()) && gleich("20", bbb.getEinstandskurs()));
    Position gutha = null;
    if (bt != null)
    {
      for (Position p : bt.getPositionen())
      {
        if (CsvQuelle.BITPANDA.getBargeldName().equals(p.getName()))
          gutha = p;
      }
    }
    pruefe("Bitpanda: Guthaben 50.00 unter dem Namen der Bank, ohne ISIN", gutha != null && gleich("50.00", gutha.getWert()) && gutha.getIsin() == null);
    pruefe("Bitpanda: Summe heute 150.30", bt != null && gleich("150.30", bt.getNettovermoegen()));
    pruefe("Bitpanda: Summen der Tage 100.00, 100.30, 150.30, 150.30", gleich("100.00", tagVon(rb, "2030-01-05").getNettovermoegen())
        && gleich("100.30", tagVon(rb, "2030-01-12").getNettovermoegen()) && gleich("150.30", tagVon(rb, "2030-02-05").getNettovermoegen()));
    pruefe("Bitpanda: Belohnung hebt den Wert um 0.30 (0.003 * 100), das Guthaben bleibt 50.00 (Einzahlungen 150 minus Kaeufe 100)",
        gleich("0.30", tagVon(rb, "2030-01-12").getNettovermoegen().subtract(tagVon(rb, "2030-01-05").getNettovermoegen())) && gutha != null && gleich("50.00", gutha.getWert()));
    pruefe("Bitpanda: keine Hinweise", rb.getHinweise().size() == 0);
    // Ein gespeicherter Kurs, der juenger ist als der Kauf, gewinnt
    FlexBericht rb2 = CsvRechner.berechne(CsvQuelle.BITPANDA, bp, kurse(kurs("AAA", "2030-02-20", "110", "Yahoo")), tag("2030-03-01"));
    pruefe("Bitpanda: Kurs von Yahoo vom 20.02. gewinnt (0.603 * 110 = 66.33)", gleich("66.33", position(tagVon(rb2, "2030-03-01"), "AAA").getWert())
        && position(tagVon(rb2, "2030-03-01"), "AAA").getKursArt().startsWith("Yahoo vom 20.02.2030"));
    // Dieselbe Muenze in Trade Republic und Bitpanda hat denselben Schluessel
    FlexBericht rt = CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, b, null, tag("2030-02-01"));
    pruefe("Schluessel einer Muenze ist in beiden Banken gleich (AAA)", position(tagVon(rt, "2030-02-01"), "AAA") != null && position(tagVon(rb, "2030-03-01"), "AAA") != null);
    // Eine Belohnung ohne Euro-Wert hat den Einstand 0, keinen Kurs
    CsvBuchung nul = new CsvBuchung();
    nul.setTransaktion("r-1");
    nul.setTag(tag("2030-05-01"));
    nul.setZeit("2030-05-01T09:00:00");
    nul.setArt("REWARD");
    nul.setKlasse("CRYPTO");
    nul.setSymbol("CCC");
    nul.setName("CCC");
    nul.setStueck(d("3"));
    List<CsvBuchung> nl = new ArrayList<CsvBuchung>();
    nl.add(nul);
    FlexBericht rn = CsvRechner.berechne(CsvQuelle.BITPANDA, nl, null, tag("2030-05-01"));
    Position pn = position(tagVon(rn, "2030-05-01"), "CCC");
    pruefe("Belohnung ohne Wert: Bestand da, kein Kurs, kein Einstand, Hinweis", pn != null && gleich("3", pn.getStueck()) && pn.getKurs() == null && pn.getEinstandskurs() == null
        && String.valueOf(rn.getHinweise()).contains("ohne Kurs"));

    // Leere Eingabe
    pruefe("keine Zeilen: keine Tage", CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, new ArrayList<CsvBuchung>(), null, tag("2030-02-01")).getTage().size() == 0);
    pruefe("null: keine Tage", CsvRechner.berechne(CsvQuelle.TRADE_REPUBLIC, null, null, null).getTage().size() == 0);

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in CsvRechnerTest");
      System.exit(1);
    }
    System.out.println("CsvRechnerTest: alles in Ordnung");
  }
}

package hibiscus.depot.konto;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Prueft den Leser fuer easybank-Kontoauszuege mit einem erfundenen Auszug (Jahr 2030, erfundene Namen, Haendler und Betraege), der den
 * Aufbau der echten Auszuege nachbildet: Kopf in Spalten, Umsatzuebersicht ueber einen Seitenumbruch, Fremdwaehrung mit Folgezeilen,
 * Erstattung, Aufladung unter "Sonstige Umsaetze" und der Zahlplan-Abschnitt, der Umsaetze wiederholt. Dazu Gegenproben mit
 * absichtlich kaputten Auszuegen und die Pruefung mehrerer Auszuege gegeneinander.
 * Aufruf: AuszugTest (benoetigt PDFBox im Klassenpfad)
 */
public class AuszugTest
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

  /** Der erfundene Auszug, Seite 1 und 2 getrennt ("\f" trennt die Seiten). */
  static List<String> zeilen()
  {
    String[] z = {
      "BAWAG AG Niederlassung Deutschland | 22792 Hamburg",
      "Erika Beispiel",
      "Musterweg 1",
      "12345 Beispielstadt",
      "Kontoauszug zu Ihrer easybank Kreditkarte vom 11. Oktober 2030",
      "Abrechnungszeitraum: 11.09.2030 - 11.10.2030          Alter Saldo:             EUR             1.000,00 +",
      "Kontonummer: 1234567890                               Neuer Saldo:             EUR                499,50 +",
      "IBAN: DE00 1234 5678 1234 5678 90                     Kreditrahmen:            EUR             2.000,00",
      "BIC: XXXXDEXXXXX                                      Offener Verf\u00fcgungsrahmen: EUR             2.499,50",
      "Konto-Saldo und R\u00fcckzahlung",
      "Allgemeine Ums\u00e4tze                                   499,50+",
      "Gesamt (EUR)                                          499,50+",
      "Ums\u00e4tze\u00fcbersicht",
      "Beleg-     Buchungs-/      Beschreibung                      Karte        Betrag (EUR)",
      "datum      Valutadatum",
      "                           Alter Saldo vom 10. September 2030                           1.000,00+",
      "Hauptkarte/n, Erika Beispiel",
      "21.09.2030 22.09.2030 Autovermietung ABCDE1      Musterdorf     DE            Visa          500,00-",
      "23.09.2030 24.09.2030 Webshop Beispiel   Zug   CH                            Visa           10,00-",
      "ORIGINAL UMSATZ CHF          9,50",
      "WECHSELKURS 1 EUR =         0,950 CHF",
      "01.10.2030 02.10.2030 Hotel Beispiel AG   Seeburg   CH                       Visa        1.250,50-",
      "ORIGINAL UMSATZ CHF      1.200,00",
      "WECHSELKURS 1 EUR =         0,960 CHF",
      "B A",
      "02.10.2030 03.10.2030 Hotel Beispiel AG   Seeburg   CH                       Visa          130,00+",
      "ORIGINAL UMSATZ CHF        124,80",
      "WECHSELKURS 1 EUR =         0,960 CHF",
      "Seite 1 von 3",
      "\f",
      "BAWAG AG Niederlassung Deutschland | Gasstra\u00dfe 4 c | 22761 Hamburg | Amtsgericht Hamburg HRB 1 |",
      "Hauptniederlassung: BAWAG P.S.K. Bank f\u00fcr Arbeit und Wirtschaft, Wiedner G\u00fcrtel 11, 1100 Wien | Firmenbuchgericht:",
      "Handelsgericht Wien | FB-Nummer: 1x | Vorstand: Beispiel (CEO) | Aufsichtsratvorsitzender: Muster",
      "Fennebresque.",
      "Ums\u00e4tze\u00fcbersicht",
      "Beleg-     Buchungs-/      Beschreibung                      Karte        Betrag (EUR)",
      "datum      Valutadatum",
      "03.10.2030 04.10.2030 Markt Beispiel 12   Seeburg   CH                       Visa           21,00-",
      "ORIGINAL UMSATZ CHF         20,16",
      "WECHSELKURS 1 EUR =         0,960 CHF",
      "Sonstige Ums\u00e4tze",
      "21.09.2030 21.09.2030 Erika Beispiel                                                        1.151,00+",
      "                      Gutschrift \u00dcberweisung",
      "                           Neuer Saldo am 11. Oktober 2030                                 499,50+",
      "Hauptkarte/n, Erika Beispiel",
      "Ums\u00e4tze Visa      Karten-Nr. 123456XXXXXX7890                                    EUR     1.651,50",
      "Der easybank Zahlplan",
      "F\u00fcr folgende Ums\u00e4tze aus diesem Kontoauszug k\u00f6nnen Sie einen easybank Zahlplan einrichten:",
      "Belegdatum   Beschreibung                                                      Betrag (EUR)     Einrichtung",
      "21.09.2030   Autovermietung ABCDE1      Musterdorf    DE                          500,00-     08.11.2030",
      "01.10.2030   Hotel Beispiel AG   Seeburg   CH                                   1.250,50-     08.11.2030",
      "Seite 2 von 3",
    };
    return new ArrayList<String>(Arrays.asList(z));
  }

  static List<String> ohne(List<String> l, String teil)
  {
    List<String> r = new ArrayList<String>();
    for (String s : l)
      if (!s.contains(teil))
        r.add(s);
    return r;
  }

  static List<String> ersetze(List<String> l, String alt, String neu)
  {
    List<String> r = new ArrayList<String>();
    for (String s : l)
      r.add(s.replace(alt, neu));
    return r;
  }

  static void pruefeAuszug(Auszug a, String wo)
  {
    pruefe(a.getVon().equals(LocalDate.of(2030, 9, 11)) && a.getBis().equals(LocalDate.of(2030, 10, 11)), wo + ": Zeitraum 11.09. bis 11.10.2030");
    pruefe(a.getErstellt().equals(LocalDate.of(2030, 10, 11)), wo + ": Datum des Auszugs");
    pruefe("1234567890".equals(a.getKontonummer()), wo + ": Kontonummer");
    pruefe("12345678".equals(a.getBlz()), wo + ": Bankleitzahl aus der IBAN");
    pruefe("Erika Beispiel".equals(a.getInhaber()), wo + ": Karteninhaber");
    pruefe(a.getAlterSaldoCent() == 100000 && a.getNeuerSaldoCent() == 49950, wo + ": Salden");
    pruefe(a.getKreditrahmenCent() != null && a.getKreditrahmenCent().longValue() == 200000
        && a.getVerfuegungsrahmenCent() != null && a.getVerfuegungsrahmenCent().longValue() == 249950, wo + ": Kreditrahmen und Verfuegungsrahmen");
    pruefe(a.getBuchungen().size() == 6, wo + ": sechs Buchungen (der Zahlplan zaehlt nicht mit), gefunden " + a.getBuchungen().size());
    pruefe(a.getSummeCent() == -50050, wo + ": Summe der Buchungen -500,50");
    pruefe(a.isGeprueft() && a.getPruefHinweise().isEmpty(), wo + ": Kontrollen bestanden " + a.getPruefHinweise());
    pruefe(a.getHinweise().isEmpty(), wo + ": nichts Unbekanntes im Buchungsbereich " + a.getHinweise());
    if (a.getBuchungen().size() != 6)
      return;
    Buchung b1 = a.getBuchungen().get(0);
    pruefe(b1.getBeleg().equals(LocalDate.of(2030, 9, 21)) && b1.getValuta().equals(LocalDate.of(2030, 9, 22)), wo + ": Beleg- und Buchungsdatum der ersten Buchung");
    pruefe("Autovermietung ABCDE1 Musterdorf DE".equals(b1.getBeschreibung()) && "Visa".equals(b1.getKarte()) && "DE".equals(b1.getLand()),
        wo + ": Beschreibung, Karte und Land der ersten Buchung: " + b1.getBeschreibung());
    pruefe(b1.getBetragCent() == -50000 && !b1.isFremdwaehrung() && b1.getOriginalCent() == null, wo + ": Euro-Buchung ohne Original");
    Buchung b2 = a.getBuchungen().get(1);
    pruefe(b2.isFremdwaehrung() && "CHF".equals(b2.getOriginalWaehrung()) && b2.getOriginalCent().longValue() == 950 && "0,950".equals(b2.getKurs()),
        wo + ": Fremdwaehrung mit Originalbetrag und Kurs");
    pruefe(b2.getBetragCent() == -1000 && "CH".equals(b2.getLand()), wo + ": zweite Buchung -10,00, Land CH");
    Buchung b3 = a.getBuchungen().get(2);
    pruefe(b3.getBetragCent() == -125050 && b3.getOriginalCent().longValue() == 120000, wo + ": Tausenderpunkt wird gelesen");
    Buchung b4 = a.getBuchungen().get(3);
    pruefe(b4.isGutschrift() && !b4.isAufladung() && b4.getGruppe() == Buchung.Gruppe.KARTE && b4.getBetragCent() == 13000,
        wo + ": Erstattung ist eine Gutschrift der Karte, keine Aufladung");
    Buchung b5 = a.getBuchungen().get(4);
    pruefe(b5.getBetragCent() == -2100 && b5.getNummer() == 5 && b5.getBeleg().equals(LocalDate.of(2030, 10, 3)), wo + ": Buchung nach dem Seitenumbruch");
    Buchung b6 = a.getBuchungen().get(5);
    pruefe(b6.isAufladung() && b6.getGruppe() == Buchung.Gruppe.SONSTIGE && b6.getKarte() == null && b6.getLand() == null && b6.getBetragCent() == 115100,
        wo + ": Aufladung unter Sonstige Umsaetze");
    pruefe("Erika Beispiel".equals(b6.getBeschreibung()) && "Gutschrift \u00dcberweisung".equals(b6.getZusatz()), wo + ": Aufladung mit Zusatzzeile");
  }

  /** Schreibt die Zeilen als PDF mit Text (Helvetica); ein Formfeed in der Zeile beginnt eine neue Seite. */
  static void pdfSchreiben(List<String> zeilen, File datei) throws Exception
  {
    PDDocument doc = new PDDocument();
    try
    {
      PDPage page = null;
      PDPageContentStream cs = null;
      PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
      for (String z : zeilen)
      {
        if (page == null || z.equals("\f"))
        {
          if (cs != null)
          {
            cs.endText();
            cs.close();
          }
          page = new PDPage(PDRectangle.A4);
          doc.addPage(page);
          cs = new PDPageContentStream(doc, page);
          cs.beginText();
          cs.setFont(font, 7);
          cs.setLeading(10);
          cs.newLineAtOffset(20, 800);
          if (z.equals("\f"))
            continue;
        }
        cs.showText(z);
        cs.newLine();
      }
      cs.endText();
      cs.close();
      doc.save(datei);
    }
    finally
    {
      doc.close();
    }
  }

  static List<String> folgemonat(String von, String bis, String alt, String neu, String buchung, String neuText)
  {
    List<String> l = new ArrayList<String>(Arrays.asList(
      "Kontoauszug zu Ihrer easybank Kreditkarte vom 11. November 2030",
      "Abrechnungszeitraum: " + von + " - " + bis + "   Alter Saldo: EUR " + alt + " +",
      "Kontonummer: 1234567890   Neuer Saldo: EUR " + neu + " +",
      "Alter Saldo vom 11. Oktober 2030      " + alt + "+",
      "Hauptkarte/n, Erika Beispiel",
      buchung,
      "Neuer Saldo am 11. November 2030      " + neuText + "+"));
    return l;
  }

  public static void main(String[] args) throws Exception
  {
    // 1. Der gute Auszug.
    Auszug a = AuszugParser.lesen(zeilen());
    pruefeAuszug(a, "Auszug");

    // 2. Derselbe Auszug als echte PDF-Datei: das Lesen mit PDFBox ergibt dasselbe.
    File pdf = File.createTempFile("auszug-test", ".pdf");
    try
    {
      pdfSchreiben(zeilen(), pdf);
      List<String> gelesen = PdfText.lesen(pdf);
      Auszug b = AuszugParser.lesen(gelesen);
      pruefeAuszug(b, "PDF");
    }
    finally
    {
      pdf.delete();
    }

    // 3. Gegenproben: Der Auszug darf nie still falsch gelesen werden.
    Auszug ohneBuchung = AuszugParser.lesen(ohne(zeilen(), "Webshop Beispiel"));
    pruefe(!ohneBuchung.isGeprueft() && ohneBuchung.getPruefHinweise().get(0).contains("Kontrollsumme"), "fehlende Buchung: Kontrollsumme schlaegt an");
    Auszug ohneZeileMitOriginal = AuszugParser.lesen(ohne(zeilen(), "Hotel Beispiel AG   Seeburg   CH                       Visa        1.250,50-"));
    pruefe(!ohneZeileMitOriginal.isGeprueft(), "fehlende Buchung mit Folgezeilen: Kontrollsumme schlaegt an");
    Auszug falschRahmen = AuszugParser.lesen(ersetze(zeilen(), "EUR             2.499,50", "EUR             2.500,50"));
    pruefe(!falschRahmen.isGeprueft() && falschRahmen.getPruefHinweise().get(0).contains("Verfuegungsrahmen"), "falscher Verfuegungsrahmen wird gemeldet");
    Auszug falscheZahl = AuszugParser.lesen(ersetze(zeilen(), "1.250,50-", "1.205,50-"));
    pruefe(!falscheZahl.isGeprueft(), "vertauschte Ziffern im Betrag schlagen an der Kontrollsumme an");
    Auszug falschesVorzeichen = AuszugParser.lesen(ersetze(zeilen(), "130,00+", "130,00-"));
    pruefe(!falschesVorzeichen.isGeprueft(), "falsches Vorzeichen schlaegt an der Kontrollsumme an");

    List<String> mitUnbekannt = new ArrayList<String>(zeilen());
    mitUnbekannt.add(mitUnbekannt.indexOf("Sonstige Ums\u00e4tze"), "Seltsame neue Zeile der Bank");
    Auszug unbekannt = AuszugParser.lesen(mitUnbekannt);
    pruefe(unbekannt.getHinweise().contains("Seltsame neue Zeile der Bank"), "unbekannte Zeile wird als Hinweis gemeldet");
    pruefe(unbekannt.isGeprueft(), "eine unbekannte Zeile ohne Betrag stoert die Kontrollen nicht");

    List<String> nbsp = new ArrayList<String>();
    for (String s : zeilen())
      nbsp.add(s.replace(' ', '\u00a0'));
    pruefeAuszug(AuszugParser.lesen(nbsp), "geschuetzte Leerzeichen");

    String[][] kaputt = {
      {"kein Auszug", "Das ist ein ganz anderes Dokument", "ohne Salden"},
      {"ohne Neuer Saldo am", null},
      {"verdrehter Zeitraum", null},
    };
    boolean f1 = false, f2 = false, f3 = false;
    try
    {
      AuszugParser.lesen(Arrays.asList(kaputt[0]));
    }
    catch (AuszugFehler e)
    {
      f1 = e.getMessage().contains("kein easybank-Kontoauszug");
    }
    try
    {
      AuszugParser.lesen(ohne(zeilen(), "Neuer Saldo am"));
    }
    catch (AuszugFehler e)
    {
      f2 = e.getMessage().contains("Neuer Saldo am");
    }
    try
    {
      AuszugParser.lesen(ersetze(zeilen(), "11.09.2030 - 11.10.2030", "11.10.2030 - 11.09.2030"));
    }
    catch (AuszugFehler e)
    {
      f3 = e.getMessage().contains("verkehrt");
    }
    pruefe(f1, "fremdes Dokument wird abgelehnt");
    pruefe(f2, "Auszug ohne die Zeile Neuer Saldo am wird abgelehnt (unvollstaendige Seiten)");
    pruefe(f3, "verdrehter Zeitraum wird abgelehnt");

    // 4. Geld.
    pruefe(Geld.cent("1.234,56", "-") == -123456 && Geld.cent("0,05", "+") == 5 && Geld.cent("12,00", null) == 1200, "Betraege in Cent");
    boolean g = false;
    try
    {
      Geld.cent("12,3", "+");
    }
    catch (NumberFormatException e)
    {
      g = true;
    }
    pruefe(g, "Betrag mit einer Nachkommastelle wird abgelehnt");
    pruefe(Geld.text(-123456).replace('\u00a0', ' ').equals("-1.234,56 EUR"), "Betrag als Text: " + Geld.text(-123456));

    // 5. Mehrere Auszuege gegeneinander.
    Auszug m1 = AuszugParser.lesen(folgemonat("12.10.2030", "11.11.2030", "499,50", "489,50", "20.10.2030 21.10.2030 Markt Beispiel Seeburg DE Visa 10,00-", "489,50"));
    pruefe(m1.isGeprueft() && m1.getBuchungen().size() == 1, "Folgemonat gelesen");
    List<Auszug> kette = new ArrayList<Auszug>(Arrays.asList(m1, a));
    pruefe(AuszugKette.pruefen(null, kette).isEmpty(), "passende Auszuege (auch in falscher Reihenfolge) ohne Meldung: " + AuszugKette.pruefen(null, kette));
    pruefe(AuszugKette.sortiert(kette).get(0) == a, "sortiert nach Beginn des Zeitraums");
    pruefe(AuszugKette.pruefen(a, Arrays.asList(m1)).isEmpty(), "Folgemonat passt an den vorigen Auszug");
    Auszug luecke = AuszugParser.lesen(folgemonat("12.11.2030", "11.12.2030", "489,50", "479,50", "20.11.2030 21.11.2030 Markt Beispiel Seeburg DE Visa 10,00-", "479,50"));
    pruefe(!AuszugKette.pruefen(null, Arrays.asList(a, luecke)).isEmpty() && AuszugKette.pruefen(null, Arrays.asList(a, luecke)).get(0).contains("fehlt"),
        "fehlender Monat wird gemeldet");
    pruefe(AuszugKette.pruefen(null, Arrays.asList(a, a)).get(0).contains("doppelt"), "doppelt gewaehlter Auszug wird gemeldet");
    Auszug falscherSaldo = AuszugParser.lesen(folgemonat("12.10.2030", "11.11.2030", "99,00", "89,00", "20.10.2030 21.10.2030 Markt Beispiel Seeburg DE Visa 10,00-", "89,00"));
    pruefe(AuszugKette.pruefen(null, Arrays.asList(a, falscherSaldo)).get(0).contains("Alte Saldo"), "nicht passender Saldo wird gemeldet");
    Auszug ueber = AuszugParser.lesen(folgemonat("01.10.2030", "05.11.2030", "499,50", "489,50", "20.10.2030 21.10.2030 Markt Beispiel Seeburg DE Visa 10,00-", "489,50"));
    pruefe(AuszugKette.pruefen(null, Arrays.asList(a, ueber)).get(0).contains("ueberschneidet"), "Ueberschneidung wird gemeldet");

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler");
      System.exit(1);
    }
    System.out.println("AuszugTest: alles in Ordnung");
  }
}

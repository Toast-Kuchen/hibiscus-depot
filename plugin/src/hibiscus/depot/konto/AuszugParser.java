package hibiscus.depot.konto;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Liest die Textzeilen eines easybank-Kontoauszugs (Kreditkarte, "Kontoauszug zu Ihrer easybank Kreditkarte") in einen {@link Auszug}.
 * Gelesen wird nur der Bereich zwischen "Alter Saldo vom" und "Neuer Saldo am"; der Abschnitt "Zahlplan" weiter hinten
 * wiederholt Umsaetze ab 95 Euro und wird nie gelesen. Was im Buchungsbereich nicht erkannt wird, landet in den Hinweisen; ob dabei
 * etwas verloren ging, zeigt die Kontrollsumme des Auszugs.
 */
public final class AuszugParser
{
  private static final String BETRAG = "(\\d{1,3}(?:\\.\\d{3})*,\\d\\d|\\d+,\\d\\d)";

  private static final Pattern ZEITRAUM = Pattern.compile("Abrechnungszeitraum:\\s*(\\d\\d\\.\\d\\d\\.\\d{4})\\s*-\\s*(\\d\\d\\.\\d\\d\\.\\d{4})");
  private static final Pattern KONTONUMMER = Pattern.compile("Kontonummer:\\s*(\\d+)");
  private static final Pattern IBAN = Pattern.compile("IBAN:\\s*(DE\\d\\d(?: ?\\d{4}){4} ?\\d\\d)");
  private static final Pattern ALT = Pattern.compile("Alter Saldo:\\s*EUR\\s*" + BETRAG + "\\s*([+-])");
  private static final Pattern NEU = Pattern.compile("Neuer Saldo:\\s*EUR\\s*" + BETRAG + "\\s*([+-])");
  private static final Pattern KREDIT = Pattern.compile("Kreditrahmen:\\s*EUR\\s*" + BETRAG);
  private static final Pattern VERFUEGUNG = Pattern.compile("Offener Verf.gungsrahmen:\\s*EUR\\s*" + BETRAG);
  private static final Pattern ERSTELLT = Pattern.compile("Kontoauszug zu Ihrer .*? vom (\\d{1,2})\\.\\s*([A-Za-z\\u00e4\\u00c4]+)\\s+(\\d{4})");

  private static final Pattern ALT_ZEILE = Pattern.compile("^Alter Saldo vom .*?" + BETRAG + "\\s*([+-])$");
  private static final Pattern NEU_ZEILE = Pattern.compile("^Neuer Saldo am .*?" + BETRAG + "\\s*([+-])$");
  private static final Pattern BUCHUNG = Pattern.compile("^(\\d\\d\\.\\d\\d\\.\\d{4})\\s+(\\d\\d\\.\\d\\d\\.\\d{4})\\s+(.+?)\\s+" + BETRAG + "\\s*([+-])$");
  private static final Pattern KARTE = Pattern.compile("^(.*\\S)\\s+(Visa|Mastercard|Maestro|Girocard|V PAY)$", Pattern.CASE_INSENSITIVE);
  private static final Pattern LAND = Pattern.compile("^(.*\\S)\\s+([A-Z]{2})$");
  private static final Pattern ORIGINAL = Pattern.compile("^ORIGINAL UMSATZ\\s+([A-Z]{3})\\s+" + BETRAG + "\\s*([+-])?$");
  private static final Pattern KURS = Pattern.compile("^WECHSELKURS\\s+1\\s+EUR\\s*=\\s*([\\d.,]+)\\s+([A-Z]{3})$");
  private static final Pattern KARTENGRUPPE = Pattern.compile("^(Hauptkarte|Partnerkarte|Zusatzkarte)/n,.*$");
  private static final Pattern SONSTIGE = Pattern.compile("^Sonstige Ums.tze$");
  private static final Pattern ZUSATZ = Pattern.compile("^(Gutschrift|Belastung|Lastschrift|Zinsen|Entgelt|Geb.hr|Jahresgeb.hr).*$");

  /** Zeilen, die im Buchungsbereich immer wieder vorkommen (Seitenkopf und -fuss, Tabellenkopf, Ueberschriften) und nichts bedeuten. */
  private static final Pattern[] RAUSCHEN = new Pattern[] {
    Pattern.compile("^Seite \\d+ von \\d+$"),
    Pattern.compile("^BAWAG AG Niederlassung.*$"),
    Pattern.compile("^Hauptniederlassung:.*$"),
    Pattern.compile(".*Handelsgericht Wien.*"),
    Pattern.compile("^Fennebresque\\.$"),
    Pattern.compile("^Ums.tze.bersicht$"),
    Pattern.compile("^Beleg-.*$"),
    Pattern.compile("^datum\\s+Valutadatum$"),
    Pattern.compile("^Allgemeine Ums.tze$"),
    Pattern.compile("^B A$"),
  };

  private static final Map<String, Integer> MONATE = new HashMap<String, Integer>();
  static
  {
    String[] m = {"januar", "februar", "m\u00e4rz", "april", "mai", "juni", "juli", "august", "september", "oktober", "november", "dezember"};
    for (int i = 0; i < m.length; ++i)
      MONATE.put(m[i], Integer.valueOf(i + 1));
    MONATE.put("maerz", Integer.valueOf(3));
  }

  private AuszugParser()
  {
  }

  /**
   * @param roh die Textzeilen des Auszugs in Lesereihenfolge (alle Seiten)
   * @return der gelesene Auszug; ob die Kontrollen bestehen, sagt {@link Auszug#isGeprueft()}
   * @throws AuszugFehler wenn es kein easybank-Kontoauszug ist oder Kopf oder Salden fehlen
   */
  public static Auszug lesen(List<String> roh) throws AuszugFehler
  {
    try
    {
      return lesenIntern(roh);
    }
    catch (DateTimeException e)
    {
      throw new AuszugFehler("Ein Datum im Auszug ist nicht lesbar: " + e.getMessage(), e);
    }
    catch (NumberFormatException e)
    {
      throw new AuszugFehler("Eine Zahl im Auszug ist nicht lesbar: " + e.getMessage(), e);
    }
    catch (ArithmeticException e)
    {
      throw new AuszugFehler("Ein Betrag im Auszug ist zu gross: " + e.getMessage(), e);
    }
  }

  private static Auszug lesenIntern(List<String> roh) throws AuszugFehler
  {
    List<String> zeilen = new ArrayList<String>();
    StringBuilder alles = new StringBuilder();
    for (String z : roh)
    {
      String t = z == null ? "" : z.replace('\u00a0', ' ').trim();
      if (t.length() == 0)
        continue;
      zeilen.add(t);
      alles.append(t).append('\n');
    }
    String text = alles.toString();
    if (!text.contains("Kontoauszug zu Ihrer") || !text.contains("Alter Saldo vom"))
      throw new AuszugFehler("Das ist kein easybank-Kontoauszug einer Kreditkarte (die Zeilen \"Kontoauszug zu Ihrer ...\" und "
          + "\"Alter Saldo vom ...\" fehlen). Gelesen wird nur der monatliche Kontoauszug als PDF mit Text, kein Scan.");

    Matcher m = ZEITRAUM.matcher(text);
    if (!m.find())
      throw new AuszugFehler("Im Kopf des Auszugs fehlt der Abrechnungszeitraum.");
    LocalDate von = datum(m.group(1));
    LocalDate bis = datum(m.group(2));
    if (von.isAfter(bis))
      throw new AuszugFehler("Der Abrechnungszeitraum ist verkehrt herum: " + m.group(1) + " - " + m.group(2));

    m = KONTONUMMER.matcher(text);
    String kontonummer = m.find() ? m.group(1) : null;
    m = IBAN.matcher(text);
    String blz = m.find() ? m.group(1).replace(" ", "").substring(4, 12) : null;
    String inhaber = null;

    long alt = saldo(ALT, text, "Alter Saldo");
    long neu = saldo(NEU, text, "Neuer Saldo");

    m = KREDIT.matcher(text);
    Long kredit = m.find() ? Long.valueOf(Geld.cent(m.group(1), "+")) : null;
    m = VERFUEGUNG.matcher(text);
    Long verfuegung = m.find() ? Long.valueOf(Geld.cent(m.group(1), "+")) : null;

    LocalDate erstellt = bis;
    m = ERSTELLT.matcher(text);
    if (m.find())
    {
      Integer mon = MONATE.get(m.group(2).toLowerCase());
      if (mon != null)
      {
        try
        {
          erstellt = LocalDate.of(Integer.parseInt(m.group(3)), mon.intValue(), Integer.parseInt(m.group(1)));
        }
        catch (DateTimeException e)
        {
          // Das Datum des Auszugs ist nur Zierde; sonst gilt das Ende des Zeitraums.
        }
      }
    }

    List<Buchung> buchungen = new ArrayList<Buchung>();
    List<String> hinweise = new ArrayList<String>();
    boolean drin = false;
    boolean fertig = false;
    Buchung.Gruppe gruppe = Buchung.Gruppe.KARTE;
    Buchung letzte = null;
    for (String z : zeilen)
    {
      if (fertig)
        break;
      if (!drin)
      {
        Matcher a = ALT_ZEILE.matcher(z);
        if (a.matches())
        {
          drin = true;
          long a2 = Geld.cent(a.group(1), a.group(2));
          if (a2 != alt)
            hinweise.add("Alter Saldo im Kopf und in der Umsatzuebersicht sind verschieden: " + Geld.text(alt) + " und " + Geld.text(a2));
        }
        continue;
      }
      Matcher n = NEU_ZEILE.matcher(z);
      if (n.matches())
      {
        long n2 = Geld.cent(n.group(1), n.group(2));
        if (n2 != neu)
          hinweise.add("Neuer Saldo im Kopf und in der Umsatzuebersicht sind verschieden: " + Geld.text(neu) + " und " + Geld.text(n2));
        fertig = true;
        continue;
      }
      if (rauschen(z))
        continue;
      if (KARTENGRUPPE.matcher(z).matches())
      {
        gruppe = Buchung.Gruppe.KARTE;
        letzte = null;
        if (inhaber == null && z.indexOf(',') >= 0 && z.substring(z.indexOf(',') + 1).trim().length() > 0)
          inhaber = z.substring(z.indexOf(',') + 1).trim();
        continue;
      }
      if (SONSTIGE.matcher(z).matches())
      {
        gruppe = Buchung.Gruppe.SONSTIGE;
        letzte = null;
        continue;
      }
      Matcher b = BUCHUNG.matcher(z);
      if (b.matches())
      {
        letzte = buchung(b, gruppe, buchungen.size() + 1);
        buchungen.add(letzte);
        continue;
      }
      Matcher o = ORIGINAL.matcher(z);
      if (o.matches() && letzte != null)
      {
        letzte.setOriginal(o.group(1), Geld.cent(o.group(2), o.group(3)));
        continue;
      }
      Matcher k = KURS.matcher(z);
      if (k.matches() && letzte != null)
      {
        letzte.setKurs(k.group(1));
        continue;
      }
      if (letzte != null && letzte.getZusatz() == null && ZUSATZ.matcher(z).matches())
      {
        letzte.setZusatz(z);
        continue;
      }
      hinweise.add(z);
    }
    if (!drin)
      throw new AuszugFehler("Die Zeile \"Alter Saldo vom ...\" in der Umsatzuebersicht fehlt oder hat eine unbekannte Form.");
    if (!fertig)
      throw new AuszugFehler("Die Zeile \"Neuer Saldo am ...\" fehlt. Ist die Datei unvollstaendig (nicht alle Seiten)?");

    return new Auszug(von, bis, erstellt, kontonummer, blz, inhaber, alt, neu, kredit, verfuegung, buchungen, hinweise);
  }

  private static boolean rauschen(String z)
  {
    for (Pattern p : RAUSCHEN)
      if (p.matcher(z).matches())
        return true;
    return false;
  }

  private static Buchung buchung(Matcher b, Buchung.Gruppe gruppe, int nummer)
  {
    String mitte = b.group(3).replaceAll("\\s+", " ").trim();
    String karte = null;
    Matcher k = KARTE.matcher(mitte);
    if (k.matches())
    {
      mitte = k.group(1);
      karte = k.group(2);
    }
    String land = null;
    Matcher l = LAND.matcher(mitte);
    if (l.matches() && karte != null)
      land = l.group(2);
    long cent = Geld.cent(b.group(4), b.group(5));
    return new Buchung(datum(b.group(1)), datum(b.group(2)), mitte, karte, land, cent, gruppe, nummer);
  }

  private static long saldo(Pattern p, String text, String name) throws AuszugFehler
  {
    Matcher m = p.matcher(text);
    if (!m.find())
      throw new AuszugFehler("Im Kopf des Auszugs fehlt der Betrag zu \"" + name + "\".");
    return Geld.cent(m.group(1), m.group(2));
  }

  private static LocalDate datum(String s)
  {
    return LocalDate.of(Integer.parseInt(s.substring(6)), Integer.parseInt(s.substring(3, 5)), Integer.parseInt(s.substring(0, 2)));
  }
}

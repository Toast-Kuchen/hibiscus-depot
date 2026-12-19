package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Die Stillhalter-Information: Welche Optionen sind verkauft, mit welchem Strike, und wie viel Geld waere bei Ausuebung gebunden
 * (Strike mal Kontraktfaktor mal Kontrakte). Das ist eine Information neben dem Vermoegen, keine Wertung: Der Wert der Optionen selbst
 * steht schon im Depotwert.
 * <p>
 * Strike, Put oder Call und Verfall werden aus der Beschreibung der Position gelesen, wie Interactive Brokers sie schreibt, zum
 * Beispiel "ABC 20DEC30 100 P" oder mit dem Optionskuerzel dahinter "ABC 20DEC30 100 P [ABC   301220P00100000 100]"; steht nur das
 * Optionskuerzel da (Symbol statt Beschreibung), wird dieses gelesen. Was sich nicht sicher lesen laesst, ergibt keinen Eintrag; es
 * wird nichts geschaetzt: Ohne bekannten Kontraktfaktor (Hinweistext "Faktor 100" des Imports, oder die Zahl hinter dem Optionskuerzel)
 * bleibt das Volumen leer, ohne bekannten Wechselkurs das Volumen in Euro. Reine Rechnung ohne Oberflaeche.
 */
public final class Stillhalter
{
  /** "ABC 20DEC30 100 P": Basiswert, Tag, Monat (englisch, drei Buchstaben), Jahr (zwei oder vier Stellen), Strike, P oder C. */
  private final static Pattern BESCHREIBUNG = Pattern.compile("^\\s*(.+?)\\s+(\\d{1,2})([A-Za-z]{3})(\\d{2}|\\d{4})\\s+(\\d+(?:[.,]\\d+)?)\\s+([PpCc])(?![A-Za-z0-9])");
  /** Optionskuerzel: Basiswert (bis sechs Zeichen), JJMMTT, P oder C, Strike mal 1000 in acht Stellen; danach optional der Faktor. */
  private final static Pattern KUERZEL = Pattern.compile("(?<![A-Z0-9.])([A-Z0-9.]{1,6})\\s*(\\d{2})(\\d{2})(\\d{2})([PC])(\\d{8})(?!\\d)(?:\\s+(\\d+(?:\\.\\d+)?))?");
  private final static String[] MONATE = {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};
  private final static int MAX_BASISWERT = 40;

  private Stillhalter()
  {
  }

  /** Eine verkaufte Option. */
  public final static class Eintrag
  {
    private final String name;
    private final String basiswert;
    private final boolean put;
    private final BigDecimal strike;
    private final LocalDate verfall;
    private final BigDecimal kontrakte;
    private final BigDecimal faktor;
    private final String waehrung;
    private final BigDecimal wechselkurs;

    private Eintrag(String name, String basiswert, boolean put, BigDecimal strike, LocalDate verfall, BigDecimal kontrakte, BigDecimal faktor, String waehrung,
        BigDecimal wechselkurs)
    {
      this.name = name;
      this.basiswert = basiswert;
      this.put = put;
      this.strike = strike;
      this.verfall = verfall;
      this.kontrakte = kontrakte;
      this.faktor = faktor;
      this.waehrung = waehrung;
      this.wechselkurs = wechselkurs;
    }

    /** @return die Bezeichnung der Position, wie sie im Depot steht. */
    public String getName()
    {
      return this.name;
    }

    /** @return das Papier, auf das die Option geht (zum Beispiel "ABC"). */
    public String getBasiswert()
    {
      return this.basiswert;
    }

    /** @return true bei einem Put, false bei einem Call. */
    public boolean isPut()
    {
      return this.put;
    }

    /** @return der Strike in der Waehrung der Option. */
    public BigDecimal getStrike()
    {
      return this.strike;
    }

    /** @return der letzte Handelstag der Option. */
    public LocalDate getVerfall()
    {
      return this.verfall;
    }

    /** @return die Zahl der verkauften Kontrakte (positiv). */
    public BigDecimal getKontrakte()
    {
      return this.kontrakte;
    }

    /** @return die Stueckzahl je Kontrakt (zum Beispiel 100) oder null, wenn sie nicht bekannt ist. */
    public BigDecimal getFaktor()
    {
      return this.faktor;
    }

    /** @return die Waehrung der Option (zum Beispiel "USD") oder null, wenn sie nicht bekannt ist. */
    public String getWaehrung()
    {
      return this.waehrung;
    }

    /** @return Strike mal Faktor mal Kontrakte in der Waehrung der Option; null, wenn der Faktor nicht bekannt ist. */
    public BigDecimal getVolumen()
    {
      return this.faktor == null ? null : this.strike.multiply(this.faktor).multiply(this.kontrakte);
    }

    /** @return das Volumen in Euro (Wechselkurs des Berichtstags); null, wenn Faktor oder Wechselkurs nicht bekannt sind. */
    public BigDecimal getVolumenEuro()
    {
      BigDecimal v = getVolumen();
      return v == null || this.wechselkurs == null ? null : v.multiply(this.wechselkurs).setScale(2, RoundingMode.HALF_UP);
    }
  }

  /**
   * @param p die Position.
   * @return die verkaufte Option; null, wenn die Position keine verkaufte Option ist (Bestand nicht kleiner 0, andere Anlageklasse als
   *         Option, Beschreibung nicht lesbar).
   */
  public static Eintrag von(Position p)
  {
    if (p == null || p.getStueck() == null || p.getStueck().signum() >= 0 || p.getName() == null)
      return null;
    if (p.getKlasse() != null && p.getKlasse().length() > 0 && !Anlageklasse.OPTION.getName().equals(p.getKlasse()))
      return null;
    String text = p.getName();
    boolean put;
    BigDecimal strike;
    LocalDate verfall;
    String basis;
    BigDecimal faktor = null;
    Matcher k = KUERZEL.matcher(text.toUpperCase(Locale.ROOT));
    boolean kuerzel = k.find();
    if (kuerzel && k.group(7) != null)
      faktor = positiv(k.group(7));
    Matcher b = BESCHREIBUNG.matcher(text);
    if (b.find() && datum(b) != null && zahl(b.group(5)) != null)
    {
      basis = b.group(1).trim();
      put = b.group(6).equalsIgnoreCase("P");
      strike = zahl(b.group(5));
      verfall = datum(b);
    }
    else if (kuerzel)
    {
      try
      {
        verfall = LocalDate.of(2000 + Integer.parseInt(k.group(2)), Integer.parseInt(k.group(3)), Integer.parseInt(k.group(4)));
      }
      catch (DateTimeException e)
      {
        return null;
      }
      basis = k.group(1);
      put = "P".equals(k.group(5));
      strike = new BigDecimal(k.group(6)).movePointLeft(3);
    }
    else
      return null;
    if (strike.signum() <= 0 || basis.length() == 0)
      return null;
    if (basis.length() > MAX_BASISWERT)
      basis = basis.substring(0, MAX_BASISWERT);
    // Der Faktor aus dem Hinweistext des Imports gilt vor dem hinter dem Optionskuerzel.
    BigDecimal angegeben = Unrealisiert.faktorAngegeben(p);
    if (angegeben != null)
      faktor = angegeben;
    Umrechnung u = Umrechnung.von(p);
    String waehrung = u != null ? u.getWaehrung() : null;
    BigDecimal fx = u != null ? u.getWechselkurs() : null;
    return new Eintrag(p.getName(), basis, put, strike, verfall, p.getStueck().abs(), faktor, waehrung, fx);
  }

  /**
   * @param positionen die Positionen eines Depots.
   * @return die verkauften Optionen, nach Verfall, Basiswert und Strike geordnet; leer, wenn es keine gibt.
   */
  public static List<Eintrag> sammeln(List<Position> positionen)
  {
    List<Eintrag> l = new ArrayList<Eintrag>();
    if (positionen != null)
    {
      for (Position p : positionen)
      {
        Eintrag e = von(p);
        if (e != null)
          l.add(e);
      }
    }
    Collections.sort(l, new Comparator<Eintrag>()
    {
      public int compare(Eintrag a, Eintrag b)
      {
        int c = a.verfall.compareTo(b.verfall);
        if (c == 0)
          c = a.basiswert.compareToIgnoreCase(b.basiswert);
        if (c == 0)
          c = a.strike.compareTo(b.strike);
        if (c == 0)
          c = Boolean.compare(b.put, a.put);
        return c;
      }
    });
    return l;
  }

  /**
   * Die Summe des gebundenen Kapitals der verkauften Puts in Euro. Calls zaehlen nicht mit (ein verkaufter Call ist durch Papiere im
   * Depot gedeckt oder nicht; das lesen wir hier nicht); Puts ohne Euro-Volumen auch nicht, sie werden mit {@link #ohneEuro} gezaehlt.
   * @param liste die Eintraege.
   * @return die Summe; 0, wenn es keinen Put mit Euro-Volumen gibt.
   */
  public static BigDecimal summePutsEuro(List<Eintrag> liste)
  {
    BigDecimal s = BigDecimal.ZERO;
    for (Eintrag e : liste)
    {
      if (e.put && e.getVolumenEuro() != null)
        s = s.add(e.getVolumenEuro());
    }
    return s;
  }

  /**
   * @param liste die Eintraege.
   * @return die Zahl der Puts, deren Volumen sich nicht in Euro angeben laesst (Faktor oder Wechselkurs unbekannt).
   */
  public static int ohneEuro(List<Eintrag> liste)
  {
    int n = 0;
    for (Eintrag e : liste)
    {
      if (e.put && e.getVolumenEuro() == null)
        ++n;
    }
    return n;
  }

  private static BigDecimal positiv(String s)
  {
    try
    {
      BigDecimal z = new BigDecimal(s);
      return z.signum() > 0 ? z : null;
    }
    catch (NumberFormatException e)
    {
      return null;
    }
  }

  private static BigDecimal zahl(String s)
  {
    return positiv(s.replace(',', '.'));
  }

  /** @return das Datum der Beschreibung (Tag, Monat, Jahr) oder null. */
  private static LocalDate datum(Matcher b)
  {
    String mon = b.group(3).toUpperCase(Locale.ROOT);
    int monat = 0;
    for (int i = 0; i < MONATE.length; ++i)
    {
      if (MONATE[i].equals(mon))
        monat = i + 1;
    }
    if (monat == 0)
      return null;
    int jahr = Integer.parseInt(b.group(4));
    if (b.group(4).length() == 2)
      jahr += 2000;
    try
    {
      return LocalDate.of(jahr, monat, Integer.parseInt(b.group(2)));
    }
    catch (DateTimeException e)
    {
      return null;
    }
  }
}

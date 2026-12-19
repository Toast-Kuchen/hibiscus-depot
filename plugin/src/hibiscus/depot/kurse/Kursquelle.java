package hibiscus.depot.kurse;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Eine Quelle fuer Tageskurse. Jede Quelle sucht zu einer ISIN moegliche Symbole und liefert zu einem Symbol
 * die Schlusskurse je Handelstag. Sie bekommt nie Bestaende oder Betraege zu sehen, nur Symbole und Daten.
 */
public interface Kursquelle
{
  /**
   * @return der Name der Quelle, wie er bei gespeicherten Kursen steht.
   */
  public String getName();

  /**
   * Sucht Symbole zu einer ISIN.
   * @param isin die ISIN.
   * @return Treffer, der wahrscheinlichste zuerst; leer, wenn es nichts gibt.
   * @throws IOException bei Netz- oder Quellenfehlern.
   */
  public List<Treffer> suche(String isin) throws IOException;

  /**
   * Sucht Symbole zu einer WKN. Das ist nur eine Hilfe fuer Vorschlaege: Eine WKN-Suche kann unscharf treffen,
   * ihre Treffer werden deshalb nie ohne Zutun gespeichert.
   * @param wkn die WKN.
   * @return Treffer; standardmaessig leer, wenn die Quelle keine WKN-Suche kann.
   * @throws IOException bei Netz- oder Quellenfehlern.
   */
  public default List<Treffer> sucheWkn(String wkn) throws IOException
  {
    return new java.util.ArrayList<Treffer>();
  }

  /**
   * Sucht Symbole zu einem frei getippten Text (Symbol oder Name). Nur fuer die Analyse gedacht; standardmaessig leer, wenn die
   * Quelle keine Textsuche kann.
   * @param text der Text.
   * @return Treffer, der wahrscheinlichste zuerst; leer, wenn es nichts gibt.
   * @throws IOException bei Netz- oder Quellenfehlern.
   */
  public default List<Treffer> sucheText(String text) throws IOException
  {
    return new java.util.ArrayList<Treffer>();
  }

  /**
   * Holt die Tageskerzen (Eroeffnung, Hoch, Tief, Schluss, Volumen) eines Symbols fuer die Analyse.
   * @param symbol das Symbol.
   * @param von erster gewuenschter Tag.
   * @param bis letzter gewuenschter Tag.
   * @return die Kerzen, ohne Tage ohne Kurs.
   * @throws IOException bei Netz- oder Quellenfehlern, oder wenn die Quelle keine Kerzen liefert (Standard).
   */
  public default Kerzen kerzen(String symbol, Date von, Date bis) throws IOException
  {
    throw new IOException("Diese Kursquelle liefert keine Kerzen.");
  }

  /**
   * Holt aktuelle Schlagzeilen zu einem Symbol (nur Titel, Quelle, Zeitpunkt und Link, der juengste zuerst). Nur fuer die Analyse gedacht.
   * @param symbol das Symbol.
   * @return die Schlagzeilen; leer, wenn es keine gibt.
   * @throws IOException bei Netz- oder Quellenfehlern, oder wenn die Quelle keine Schlagzeilen liefert (Standard).
   */
  public default List<Nachricht> nachrichten(String symbol) throws IOException
  {
    throw new IOException("Diese Kursquelle liefert keine Nachrichten.");
  }

  /**
   * Holt die Schlusskurse eines Symbols.
   * @param symbol das Symbol.
   * @param von erster gewuenschter Tag.
   * @param bis letzter gewuenschter Tag.
   * @return der Verlauf, ohne Tage ohne Kurs.
   * @throws IOException bei Netz- oder Quellenfehlern.
   */
  public Verlauf verlauf(String symbol, Date von, Date bis) throws IOException;

  /**
   * Ein Suchtreffer.
   */
  public static class Treffer
  {
    private final String symbol;
    private final String boerse;
    private final String name;

    public Treffer(String symbol, String boerse, String name)
    {
      this.symbol = symbol;
      this.boerse = boerse;
      this.name = name;
    }

    public String getSymbol()
    {
      return this.symbol;
    }

    public String getBoerse()
    {
      return this.boerse;
    }

    public String getName()
    {
      return this.name;
    }
  }

  /**
   * Schlusskurse eines Symbols, aufsteigend nach Tag.
   */
  public static class Verlauf
  {
    private String symbol;
    private String waehrung;
    private String typ;
    private final List<Date> tage = new ArrayList<Date>();
    private final List<BigDecimal> kurse = new ArrayList<BigDecimal>();

    public String getSymbol()
    {
      return this.symbol;
    }

    public void setSymbol(String symbol)
    {
      this.symbol = symbol;
    }

    public String getWaehrung()
    {
      return this.waehrung;
    }

    public void setWaehrung(String waehrung)
    {
      this.waehrung = waehrung;
    }

    /** @return der Typ des Papiers laut Quelle (Yahoo: instrumentType, zum Beispiel EQUITY, ETF) oder null. */
    public String getTyp()
    {
      return this.typ;
    }

    public void setTyp(String typ)
    {
      this.typ = typ;
    }

    public List<Date> getTage()
    {
      return this.tage;
    }

    public List<BigDecimal> getKurse()
    {
      return this.kurse;
    }
  }
}

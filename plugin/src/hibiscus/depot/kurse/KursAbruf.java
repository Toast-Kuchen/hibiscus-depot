package hibiscus.depot.kurse;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import hibiscus.depot.model.Kurs;

/**
 * Holt die Tageskurse eines Papiers aus einer {@link Kursquelle}. Ohne vorgegebenes Symbol wird per ISIN gesucht
 * und das erste Symbol genommen, das Kurse in Euro liefert. Fremdwaehrungen werden nicht umgerechnet und
 * deshalb abgelehnt.
 */
public class KursAbruf
{
  private final static int MAX_KANDIDATEN = 4;

  /**
   * Ergebnis eines Abrufs.
   */
  public static class Ergebnis
  {
    private final String isin;
    private String symbol;
    private String fehler;
    private final List<Kurs> kurse = new ArrayList<Kurs>();

    Ergebnis(String isin)
    {
      this.isin = isin;
    }

    public String getIsin()
    {
      return this.isin;
    }

    /** @return das benutzte Symbol, sonst null. */
    public String getSymbol()
    {
      return this.symbol;
    }

    /** @return die Fehlermeldung oder null, wenn Kurse da sind. */
    public String getFehler()
    {
      return this.fehler;
    }

    /** @return die Kurse, aufsteigend nach Tag. */
    public List<Kurs> getKurse()
    {
      return this.kurse;
    }

    public boolean isOk()
    {
      return this.fehler == null && this.kurse.size() > 0;
    }

    /** @return der letzte Kurs oder null. */
    public Kurs letzter()
    {
      return this.kurse.size() > 0 ? this.kurse.get(this.kurse.size() - 1) : null;
    }
  }

  /**
   * Holt Kurse.
   * @param quelle die Quelle.
   * @param isin die ISIN, unter der die Kurse gespeichert werden.
   * @param symbol ein bekanntes Symbol oder null fuer "per ISIN suchen".
   * @param von erster Tag.
   * @param bis letzter Tag.
   * @return das Ergebnis; bei Misserfolg steht ein Fehlertext darin.
   */
  public static Ergebnis hole(Kursquelle quelle, String isin, String symbol, Date von, Date bis)
  {
    Ergebnis erg = new Ergebnis(isin);
    List<String> kandidaten = new ArrayList<String>();
    boolean vorgegeben = symbol != null && symbol.trim().length() > 0;
    String meldung = null;
    if (vorgegeben)
    {
      kandidaten.add(symbol.trim());
    }
    else
    {
      try
      {
        for (Kursquelle.Treffer t : quelle.suche(isin))
        {
          if (kandidaten.size() < MAX_KANDIDATEN)
            kandidaten.add(t.getSymbol());
        }
      }
      catch (IOException e)
      {
        erg.fehler = e.getMessage();
        return erg;
      }
      if (kandidaten.size() == 0)
      {
        erg.fehler = "Kein Symbol zur ISIN gefunden. Du kannst das Symbol von Hand eintragen.";
        return erg;
      }
    }

    for (String sym : kandidaten)
    {
      try
      {
        Kursquelle.Verlauf v = quelle.verlauf(sym, von, bis);
        if (v.getWaehrung() != null && !"EUR".equalsIgnoreCase(v.getWaehrung()))
        {
          if (meldung == null)
            meldung = sym + " notiert in " + v.getWaehrung() + ". Fremdw\u00e4hrungen werden nicht umgerechnet.";
          continue;
        }
        if (v.getTage().size() == 0)
        {
          if (meldung == null)
            meldung = "F\u00fcr " + sym + " gibt es im Zeitraum keine Kurse.";
          continue;
        }
        erg.symbol = sym;
        for (int i = 0; i < v.getTage().size(); ++i)
        {
          Kurs k = new Kurs();
          k.setIsin(isin);
          k.setTag(v.getTage().get(i));
          BigDecimal b = v.getKurse().get(i);
          k.setKurs(b);
          k.setEinheit("EUR");
          k.setQuelle(quelle.getName());
          erg.kurse.add(k);
        }
        return erg;
      }
      catch (IOException e)
      {
        if (meldung == null)
          meldung = e.getMessage();
      }
    }
    erg.fehler = meldung != null ? meldung : "Keine Kurse gefunden.";
    return erg;
  }
}

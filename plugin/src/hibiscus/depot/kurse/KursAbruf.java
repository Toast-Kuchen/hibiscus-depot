package hibiscus.depot.kurse;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import hibiscus.depot.model.Kurs;

/**
 * Holt die Tageskurse eines Papiers aus einer {@link Kursquelle}. Ohne vorgegebenes Symbol wird per ISIN gesucht
 * und das erste Symbol genommen, das Kurse in Euro liefert (hoechstens acht Kandidaten, deutsche und Euro-Boersen zuerst). Fremdwaehrungen werden nicht umgerechnet und
 * deshalb abgelehnt.
 */
public class KursAbruf
{
  private final static int MAX_KANDIDATEN = 8;
  private final static int MAX_VORSCHLAEGE = 4;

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
   * Holt Kurse ohne WKN-Vorschlaege.
   * @see #hole(Kursquelle, String, String, String, Date, Date)
   */
  public static Ergebnis hole(Kursquelle quelle, String isin, String symbol, Date von, Date bis)
  {
    return hole(quelle, isin, null, symbol, von, bis);
  }

  /**
   * Holt Kurse.
   * @param quelle die Quelle.
   * @param isin die ISIN, unter der die Kurse gespeichert werden.
   * @param wkn die WKN oder null. Sie wird nur gebraucht, wenn die Suche per ISIN nichts in Euro findet: Dann nennt
   * der Fehlertext Symbole aus einer WKN-Suche als Vorschlag. Vorschlaege werden nie gespeichert.
   * @param symbol ein bekanntes Symbol oder null fuer "per ISIN suchen".
   * @param von erster Tag.
   * @param bis letzter Tag.
   * @return das Ergebnis; bei Misserfolg steht ein Fehlertext darin, der alle Versuche nennt.
   */
  public static Ergebnis hole(Kursquelle quelle, String isin, String wkn, String symbol, Date von, Date bis)
  {
    Ergebnis erg = new Ergebnis(isin);
    List<String> kandidaten = new ArrayList<String>();
    boolean vorgegeben = symbol != null && symbol.trim().length() > 0;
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
          if (kandidaten.size() < MAX_KANDIDATEN && !kandidaten.contains(t.getSymbol()))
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
        erg.fehler = "Yahoo kennt keine Symbole zu dieser ISIN." + vorschlaege(quelle, wkn, kandidaten, von, bis)
            + " Du kannst ein Symbol von Hand eintragen.";
        return erg;
      }
    }

    // Je Versuch: (Symbol, ausfuehrlicher Grund, kurzer Grund fuer die Liste)
    List<String[]> versuche = new ArrayList<String[]>();
    for (String sym : kandidaten)
    {
      try
      {
        Kursquelle.Verlauf v = quelle.verlauf(sym, von, bis);
        if (v.getWaehrung() != null && !"EUR".equalsIgnoreCase(v.getWaehrung()))
        {
          versuche.add(new String[] {sym, sym + " notiert in " + v.getWaehrung() + ". Fremdw\u00e4hrungen werden nicht umgerechnet.", v.getWaehrung()});
          continue;
        }
        if (v.getTage().size() == 0)
        {
          String zuletzt = letzteDaten(quelle, sym, bis);
          if (zuletzt != null)
            versuche.add(new String[] {sym, "F\u00fcr " + sym + " gibt es im Zeitraum keine Kurse, die letzten sind vom " + zuletzt + ".", "zuletzt " + zuletzt});
          else
            versuche.add(new String[] {sym, "F\u00fcr " + sym + " gibt es im Zeitraum keine Kurse.", "keine Kurse"});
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
        versuche.add(new String[] {sym, e.getMessage(), e.getMessage()});
      }
    }

    String vorschlag = vorgegeben ? "" : vorschlaege(quelle, wkn, kandidaten, von, bis);
    if (versuche.size() == 1)
    {
      erg.fehler = versuche.get(0)[1] + vorschlag;
      return erg;
    }
    StringBuilder sb = new StringBuilder("Kein Euro-Kurs gefunden. Versucht: ");
    for (int i = 0; i < versuche.size(); ++i)
    {
      if (i > 0)
        sb.append(", ");
      sb.append(versuche.get(i)[0]).append(" (").append(versuche.get(i)[2]).append(")");
    }
    sb.append(".").append(vorschlag).append(" Du kannst ein Symbol von Hand eintragen.");
    erg.fehler = sb.toString();
    return erg;
  }

  /**
   * Fragt die WKN-Suche der Quelle und nennt Symbole, die Kurse in Euro liefern und noch nicht probiert wurden.
   * Das sind nur Vorschlaege: die Namen dienen der Pruefung durch den Nutzer, gespeichert wird nichts.
   * @return leer oder " Vorschlag aus der WKN-Suche (bitte pruefen, wird nicht gespeichert): X.DE (Name), ...".
   */
  private static String vorschlaege(Kursquelle quelle, String wkn, List<String> probiert, Date von, Date bis)
  {
    if (wkn == null || wkn.trim().length() == 0)
      return "";
    StringBuilder sb = new StringBuilder();
    try
    {
      int geprueft = 0;
      for (Kursquelle.Treffer t : quelle.sucheWkn(wkn.trim()))
      {
        if (geprueft >= MAX_VORSCHLAEGE)
          break;
        if (probiert.contains(t.getSymbol()))
          continue;
        ++geprueft;
        try
        {
          Kursquelle.Verlauf v = quelle.verlauf(t.getSymbol(), von, bis);
          if ((v.getWaehrung() != null && !"EUR".equalsIgnoreCase(v.getWaehrung())) || v.getTage().size() == 0)
            continue;
          sb.append(sb.length() > 0 ? ", " : "").append(t.getSymbol());
          if (t.getName() != null)
            sb.append(" (").append(t.getName()).append(")");
        }
        catch (IOException e)
        {
          // dieser Vorschlag geht nicht, der naechste vielleicht
        }
      }
    }
    catch (IOException e)
    {
      return "";
    }
    if (sb.length() == 0)
      return "";
    return " Vorschlag aus der WKN-Suche (bitte pr\u00fcfen, wird nicht gespeichert): " + sb + ".";
  }

  /**
   * Sucht, wann ein Symbol zuletzt einen Kurs hatte (bis zu drei Jahre zurueck), damit der Fehlertext sagt, ob es nur
   * im Zeitraum fehlt oder die Quelle das Symbol gar nicht mehr fuehrt. Fehler dabei werden ignoriert.
   * @return der Tag als TT.MM.JJJJ oder null.
   */
  private static String letzteDaten(Kursquelle quelle, String symbol, Date bis)
  {
    try
    {
      Calendar c = Calendar.getInstance();
      c.setTime(bis);
      c.add(Calendar.YEAR, -3);
      Kursquelle.Verlauf v = quelle.verlauf(symbol, c.getTime(), bis);
      if (v.getTage().size() == 0)
        return null;
      return new SimpleDateFormat("dd.MM.yyyy").format(v.getTage().get(v.getTage().size() - 1));
    }
    catch (IOException e)
    {
      return null;
    }
  }
}

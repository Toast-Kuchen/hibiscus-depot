package hibiscus.depot.store;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import hibiscus.depot.model.Depot;
import hibiscus.depot.model.SpiegelWerte;
import hibiscus.depot.model.SpiegelZuordnung;

/**
 * Traegt die Absolutwerte der Depots als Saldo in die zugeordneten Konten von Hibiscus ein (der "Spiegel", siehe {@link SpiegelZuordnung}).
 * Je Zuordnung zaehlt der neueste echte Abruf oder Import des Depots. Was nicht sicher ist (kein Stand, nicht in Euro, Cash nicht vom Rest
 * zu trennen, Kurse fehlen), wird nicht geschrieben; der Saldo des Kontos bleibt dann, wie er ist. Es entstehen keine Buchungen.
 * Der Zugriff auf Hibiscus steckt hinter {@link Konten}, damit die Klasse ohne Hibiscus getestet werden kann.
 */
public final class SpiegelEintrag
{
  private SpiegelEintrag()
  {
  }

  /** Der Zugriff auf die Konten in Hibiscus. */
  public interface Konten
  {
    /**
     * @param kontoId die Nummer des Kontos.
     * @return die Bezeichnung des Kontos oder null, wenn es das Konto nicht (mehr) gibt.
     * @throws Exception
     */
    String name(int kontoId) throws Exception;

    /**
     * @param kontoId die Nummer des Kontos.
     * @return die Waehrung des Kontos oder null, wenn keine eingetragen ist (gilt als Euro).
     * @throws Exception
     */
    String waehrung(int kontoId) throws Exception;

    /**
     * Setzt den Saldo des Kontos (nur das Feld Saldo und sein Datum; es entsteht keine Buchung).
     * @param kontoId die Nummer des Kontos.
     * @param wert der neue Saldo in Euro.
     * @throws Exception
     */
    void setzeSaldo(int kontoId, BigDecimal wert) throws Exception;
  }

  /** Was beim Eintragen geschehen ist. */
  public static final class Ergebnis
  {
    private final List<String> zeilen = new ArrayList<String>();
    private int geschrieben = 0;
    private int nichtGeschrieben = 0;

    /** @return eine Zeile je Zuordnung, was geschehen ist oder warum nichts geschrieben wurde. */
    public List<String> getZeilen()
    {
      return this.zeilen;
    }

    /** @return die Zahl der Konten, deren Saldo gesetzt wurde. */
    public int getGeschrieben()
    {
      return this.geschrieben;
    }

    /** @return die Zahl der Zuordnungen, bei denen nichts geschrieben wurde. */
    public int getNichtGeschrieben()
    {
      return this.nichtGeschrieben;
    }

    /** @return ein kurzer Satz fuer die Statuszeile. */
    public String kurz()
    {
      if (this.geschrieben == 0 && this.nichtGeschrieben == 0)
        return "Keine Konten zugeordnet.";
      StringBuilder sb = new StringBuilder();
      sb.append(this.geschrieben).append(this.geschrieben == 1 ? " Saldo gesetzt" : " Salden gesetzt");
      if (this.nichtGeschrieben > 0)
        sb.append(", ").append(this.nichtGeschrieben).append(" nicht (Gr\u00fcnde im Reiter Konten)");
      return sb.toString() + ".";
    }

    /** @return alle Zeilen als ein Text mit Zeilenumbruechen. */
    public String text()
    {
      StringBuilder sb = new StringBuilder();
      for (String z : this.zeilen)
      {
        if (sb.length() > 0)
          sb.append('\n');
        sb.append(z);
      }
      return sb.toString();
    }
  }

  /**
   * Schreibt die Werte aller Zuordnungen.
   * @param speicher der Speicher des Plugins.
   * @param konten der Zugriff auf Hibiscus.
   * @return was geschehen ist.
   * @throws Exception wenn der Speicher nicht gelesen werden kann; Fehler an einzelnen Konten stehen im Ergebnis.
   */
  public static Ergebnis eintragen(DepotSpeicher speicher, Konten konten) throws Exception
  {
    Ergebnis erg = new Ergebnis();
    Map<Integer, String> namen = new HashMap<Integer, String>();
    for (Depot d : speicher.depots())
      namen.put(Integer.valueOf(d.getId()), d.getName());
    Map<Integer, SpiegelWerte> werte = new HashMap<Integer, SpiegelWerte>();
    Map<Integer, String> tage = new HashMap<Integer, String>();

    for (SpiegelZuordnung z : speicher.spiegel())
    {
      Integer id = Integer.valueOf(z.getDepotId());
      String depot = namen.containsKey(id) ? namen.get(id) : "Depot " + id;
      String was = depot + (z.isCash() ? ", Cash" : ", Depotwert");
      if (!werte.containsKey(id))
      {
        StandInfo st = speicher.neuesterAbruf(z.getDepotId());
        werte.put(id, st == null ? SpiegelWerte.berechne(false, null, null, null, 0)
            : SpiegelWerte.berechne(true, st.getWaehrung(), st.getSumme(), st.getBargeld(), st.getOhneKurs()));
        tage.put(id, st == null ? null : st.getTag());
      }
      SpiegelWerte w = werte.get(id);
      BigDecimal wert = w.wert(z.getArt());
      if (wert == null)
      {
        erg.nichtGeschrieben++;
        erg.zeilen.add(was + ": nicht geschrieben. " + w.hinweis(z.getArt()));
        continue;
      }
      String name;
      try
      {
        name = konten.name(z.getKontoId());
      }
      catch (Exception e)
      {
        name = null;
      }
      if (name == null)
      {
        erg.nichtGeschrieben++;
        erg.zeilen.add(was + ": nicht geschrieben. Das zugeordnete Konto gibt es in Hibiscus nicht mehr; ordne ein anderes zu.");
        continue;
      }
      try
      {
        String kw = konten.waehrung(z.getKontoId());
        if (kw != null && kw.trim().length() > 0 && !"EUR".equalsIgnoreCase(kw.trim()))
        {
          erg.nichtGeschrieben++;
          erg.zeilen.add(was + ": nicht geschrieben. Das Konto \"" + name + "\" f\u00fchrt die W\u00e4hrung " + kw.trim() + ".");
          continue;
        }
        konten.setzeSaldo(z.getKontoId(), wert);
        erg.geschrieben++;
        erg.zeilen.add(was + ": Saldo von \"" + name + "\" auf " + zahl(wert) + " EUR gesetzt" + stand(tage.get(id)) + ".");
      }
      catch (Exception e)
      {
        erg.nichtGeschrieben++;
        erg.zeilen.add(was + ": nicht geschrieben. Der Saldo von \"" + name + "\" konnte nicht gesetzt werden: " + e.getMessage());
      }
    }
    return erg;
  }

  /** @return die Zahl mit Komma und zwei Stellen, Tausenderpunkt. */
  static String zahl(BigDecimal b)
  {
    DecimalFormat f = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.GERMANY));
    return f.format(b);
  }

  /** @return " (Stand vom 04.03.2030)" aus dem Tag yyyy-MM-dd, sonst leer. */
  private static String stand(String tag)
  {
    if (tag == null || tag.length() != 10)
      return "";
    return " (Stand vom " + tag.substring(8, 10) + "." + tag.substring(5, 7) + "." + tag.substring(0, 4) + ")";
  }
}

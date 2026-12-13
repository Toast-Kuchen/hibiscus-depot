package hibiscus.depot.io;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.kapott.hbci.GV_Result.GVRWPDepotList.Entry;
import org.kapott.hbci.GV_Result.GVRWPDepotList.Entry.Gattung;
import org.kapott.hbci.structures.BigDecimalValue;

import hibiscus.depot.model.Position;

/**
 * Wandelt die Depotaufstellung einer Bank (HBCI4Java) in {@link Position}en um.
 * Nichts wird erfunden oder berechnet: Was die Bank nicht liefert, bleibt leer.
 */
public class DepotListMapper
{
  /**
   * Wandelt einen Depot-Eintrag der Bank in Positionen um. Nichts wird erfunden:
   * Was die Bank nicht liefert, bleibt leer.
   */
  public static List<Position> convert(Entry e)
  {
    List<Position> list = new ArrayList<Position>();
    String depot = (e.depot != null) ? e.depot.number : null;
    Date stichtag = e.timestamp;

    Gattung[] gattungen = e.getEntries();
    if (gattungen == null)
      return list;

    for (Gattung g : gattungen)
    {
      Position p = new Position();
      p.setQuelle("FinTS");
      p.setDepot(depot);
      p.setStichtag(stichtag);
      p.setIsin(g.isin);
      p.setWkn(g.wkn);
      p.setName(g.name);

      if (g.saldo != null)
      {
        p.setStueck(g.saldo.getValue());
        p.setBestandsart(g.saldo_type == Entry.SALDO_TYPE_STCK ? "St\u00fcck" : (g.saldo_type == Entry.SALDO_TYPE_WERT ? "Nennwert" : null));
      }

      if (g.price != null)
      {
        p.setKurs(g.price.getValue());
        p.setKursEinheit(g.pricetype == Gattung.PRICE_TYPE_PRCT ? "%" : emptyToNull(g.price.getCurr()));
      }
      p.setKursZeit(g.timestamp_price);
      p.setKursArt(kursArt(g));

      BigDecimalValue w = g.depotwert;
      if (w != null)
      {
        p.setWert(w.getValue());
        String curr = emptyToNull(w.getCurr());
        p.setWertWaehrung(curr != null ? curr : emptyToNull(g.curr));
      }

      // Einstandskurs: nur uebernehmen, was die Bank liefert. Ob und in welcher Einheit, entscheidet die Bank.
      BigDecimalValue ep = g.einstandspreis;
      if (ep != null && ep.getValue() != null)
      {
        p.setEinstandskurs(ep.getValue());
        p.setEinstandEinheit(emptyToNull(ep.getCurr()));
      }
      list.add(p);
    }
    return list;
  }

  private static String kursArt(Gattung g)
  {
    StringBuilder sb = new StringBuilder();
    if (g.pricequalifier == Gattung.PRICE_QUALIF_MRKT)
      sb.append("Marktpreis");
    else if (g.pricequalifier == Gattung.PRICE_QUALIF_HINT)
      sb.append("Hinweispreis");

    String quelle = null;
    if (g.source == Gattung.SOURCE_LOC)
      quelle = "B\u00f6rse";
    else if (g.source == Gattung.SOURCE_THEOR)
      quelle = "theoretischer Wert";
    else if (g.source == Gattung.SOURCE_SELLER)
      quelle = "Verk\u00e4ufer";

    if (quelle != null)
    {
      if (sb.length() > 0)
        sb.append(", ");
      sb.append(quelle);
      String kommentar = emptyToNull(g.source_comment);
      if (kommentar != null)
        sb.append(" ").append(kommentar);
    }
    return sb.length() > 0 ? sb.toString() : null;
  }

  private static String emptyToNull(String s)
  {
    if (s == null)
      return null;
    s = s.trim();
    return s.length() > 0 ? s : null;
  }
}

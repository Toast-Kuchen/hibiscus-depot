package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.datasource.rmi.ResultSetExtractor;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.KontoType;
import hibiscus.depot.konto.KontoInhalt;

/** Liest die Offline-Konten (auf Wunsch auch die Online-Konten) von Hibiscus mit dem, was darin steht (Zahl und Zeitraum der Umsaetze). Es wird nur gelesen. */
class OfflineKontenLeser
{
  private OfflineKontenLeser()
  {
  }

  /** @return die Offline-Konten ohne die deaktivierten, nach Bezeichnung. */
  static List<KontoInhalt> lesen() throws Exception
  {
    return lesen(false);
  }

  /** @return alle Konten ohne die deaktivierten (Offline- und Online-Konten), nach Bezeichnung; nur fuer die Suche im Reiter "Konten". */
  static List<KontoInhalt> lesenAlle() throws Exception
  {
    return lesen(true);
  }

  private static List<KontoInhalt> lesen(boolean auchOnline) throws Exception
  {
    List<KontoInhalt> r = new ArrayList<KontoInhalt>();
    DBIterator<Konto> it = Settings.getDBService().createList(Konto.class);
    while (it.hasNext())
    {
      Konto k = it.next();
      boolean offline = k.hasFlag(Konto.FLAG_OFFLINE);
      if ((!offline && !auchOnline) || k.hasFlag(Konto.FLAG_DISABLED))
        continue;
      String art = null;
      try
      {
        KontoType t = KontoType.find(k.getAccountType());
        art = t != null ? t.getName() : null;
      }
      catch (Exception e)
      {
        // Die Art ist nur Zierde.
      }
      String name = k.getBezeichnung();
      if (name == null || name.trim().length() == 0)
        name = k.getName();
      Long saldo = Long.valueOf(BigDecimal.valueOf(k.getSaldo()).movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValue());
      long[] anzahl = new long[1];
      LocalDate[] zeitraum = new LocalDate[2];
      statistik(k.getID(), anzahl, zeitraum);
      r.add(new KontoInhalt(k.getID(), name, k.getKontonummer(), k.getIban(), art, saldo, anzahl[0], zeitraum[0], zeitraum[1], offline));
    }
    java.util.Collections.sort(r, new java.util.Comparator<KontoInhalt>()
    {
      public int compare(KontoInhalt a, KontoInhalt b)
      {
        return String.valueOf(a.getName()).compareToIgnoreCase(String.valueOf(b.getName()));
      }
    });
    return r;
  }

  private static void statistik(String kontoId, final long[] anzahl, final LocalDate[] zeitraum) throws Exception
  {
    Settings.getDBService().execute("select count(*), min(datum), max(datum) from umsatz where konto_id = ?", new Object[] {Integer.valueOf(kontoId)},
        new ResultSetExtractor()
        {
          public Object extract(ResultSet rs) throws RemoteException, SQLException
          {
            if (rs.next())
            {
              anzahl[0] = rs.getLong(1);
              java.sql.Date von = rs.getDate(2);
              java.sql.Date bis = rs.getDate(3);
              zeitraum[0] = von != null ? von.toLocalDate() : null;
              zeitraum[1] = bis != null ? bis.toLocalDate() : null;
            }
            return null;
          }
        });
  }
}

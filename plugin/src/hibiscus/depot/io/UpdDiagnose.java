package hibiscus.depot.io;

import java.rmi.RemoteException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import de.willuhn.datasource.rmi.ResultSetExtractor;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.rmi.Konto;

/**
 * Diagnose: Liest die Kontenliste (UPD), die die Bank an Hibiscus gemeldet hat und die Hibiscus in
 * seiner Datenbank zwischenspeichert. Daran sehen wir, unter welcher Nummer die Bank das Depot fuehrt
 * und ob der Depotabruf (HKWPD) fuer das Konto erlaubt ist.
 * Nummern und IBAN werden verdeckt ausgegeben (Laenge, fuehrende Nullen und letzte Stellen bleiben sichtbar),
 * Namen von Kontoinhabern werden nicht ausgegeben.
 */
public class UpdDiagnose
{
  /** Zwischenspeicher der gelesenen Kontenliste. */
  private static class Daten
  {
    Map<String, Map<String, String>> elemente;
    Map<String, List<String>> codes;
    String usage;
  }

  private static Daten laden(Konto k) throws RemoteException
  {
    String blz = k.getBLZ() != null ? k.getBLZ().trim() : "";
    String user = k.getKundennummer() != null ? k.getKundennummer().trim() : "";
    final String prefix = "upd." + blz + "." + user + ".";

    final Map<String, Map<String, String>> elemente = new TreeMap<String, Map<String, String>>(new java.util.Comparator<String>()
    {
      public int compare(String a, String b)
      {
        return Integer.valueOf(nr(a)).compareTo(Integer.valueOf(nr(b)));
      }
    });
    final Map<String, List<String>> codes = new TreeMap<String, List<String>>();

    Settings.getDBService().execute("select name,content from property where name like ? order by name",
        new String[] {prefix + "KInfo%"}, new ResultSetExtractor()
    {
      public Object extract(ResultSet rs) throws RemoteException, SQLException
      {
        while (rs.next())
        {
          String name = rs.getString(1);
          String value = rs.getString(2);
          if (name == null || !name.startsWith(prefix))
            continue;
          String rest = name.substring(prefix.length());
          int pos = rest.indexOf('.');
          if (pos < 0)
            continue;
          String el = rest.substring(0, pos);
          String key = rest.substring(pos + 1);
          if (key.startsWith("AllowedGV") && key.endsWith(".code"))
          {
            List<String> l = codes.get(el);
            if (l == null)
            {
              l = new ArrayList<String>();
              codes.put(el, l);
            }
            if (value != null)
              l.add(value);
            continue;
          }
          Map<String, String> m = elemente.get(el);
          if (m == null)
          {
            m = new TreeMap<String, String>();
            elemente.put(el, m);
          }
          m.put(key, value);
        }
        return null;
      }
    });

    final String[] usage = new String[1];
    Settings.getDBService().execute("select content from property where name = ?",
        new String[] {prefix + "UPA.usage"}, new ResultSetExtractor()
    {
      public Object extract(ResultSet rs) throws RemoteException, SQLException
      {
        if (rs.next())
          usage[0] = rs.getString(1);
        return null;
      }
    });

    Daten d = new Daten();
    d.elemente = elemente;
    d.codes = codes;
    d.usage = usage[0];
    return d;
  }

  /**
   * Liefert die Eintraege der Kontenliste der Bank, fuer die der Depotabruf (HKWPD) erlaubt ist.
   * Jeder Eintrag ist {Nummer, Unterkonto}; Unterkonto kann null sein.
   * Liefert eine leere Liste, wenn die Bank dazu nichts sagt oder keine Kontenliste gespeichert ist.
   * @param k ein Konto desselben Bankzugangs.
   * @return Liste der Adressen.
   * @throws RemoteException
   */
  public static List<String[]> depotEintraege(Konto k) throws RemoteException
  {
    Daten d = laden(k);
    List<String[]> result = new ArrayList<String[]>();
    if ("1".equals(d.usage))
      return result;
    for (Map.Entry<String, Map<String, String>> e : d.elemente.entrySet())
    {
      List<String> cl = d.codes.get(e.getKey());
      if (cl == null || !cl.contains("HKWPD"))
        continue;
      String nummer = e.getValue().get("KTV.number");
      if (nummer == null || nummer.trim().length() == 0)
        continue;
      String uk = e.getValue().get("KTV.subnumber");
      result.add(new String[] {nummer.trim(), (uk == null || uk.trim().length() == 0) ? null : uk.trim()});
    }
    return result;
  }

  /**
   * Liefert den Diagnosetext fuer den Bankzugang des Kontos.
   * @param k das gewaehlte Konto.
   * @return der Text, nie null.
   * @throws RemoteException
   */
  public static String lese(Konto k) throws RemoteException
  {
    Daten d = laden(k);
    final Map<String, Map<String, String>> elemente = d.elemente;
    final Map<String, List<String>> codes = d.codes;
    final String[] usage = new String[] {d.usage};

    StringBuilder sb = new StringBuilder();
    if (elemente.size() == 0)
    {
      sb.append("Keine Kontenliste der Bank (UPD) f\u00fcr diesen Zugang in Hibiscus gefunden.\n");
      sb.append("Hibiscus speichert sie nach einer Synchronisierung. Einmal normal synchronisieren (oder die Kontenliste der Bank abrufen) und die Diagnose wiederholen.");
      return sb.toString();
    }

    sb.append("Die Bank meldet ").append(elemente.size()).append(" Konto/Konten f\u00fcr diesen Zugang:\n");
    if ("1".equals(usage[0]))
      sb.append("Hinweis: Die Bank sagt in der Kontenliste nicht, welche Gesch\u00e4ftsvorf\u00e4lle je Konto erlaubt sind (UPA.usage = 1).\n");

    String gewaehlt = k.getKontonummer();
    for (Map.Entry<String, Map<String, String>> e : elemente.entrySet())
    {
      Map<String, String> m = e.getValue();
      String nummer = m.get("KTV.number");
      List<String> wp = new ArrayList<String>();
      boolean hkwpd = false;
      List<String> cl = codes.get(e.getKey());
      if (cl != null)
      {
        for (String c : cl)
        {
          if ("HKWPD".equals(c))
            hkwpd = true;
          if (c.startsWith("HKWP") || c.startsWith("HKWD"))
            wp.add(c);
        }
      }
      sb.append("\n").append(e.getKey().replace("KInfo_", "Konto ")).append(": ");
      sb.append("Nummer ").append(verdecke(nummer));
      sb.append(", Unterkonto ").append(leer(m.get("KTV.subnumber")));
      sb.append(", IBAN ").append(verdeckeIban(m.get("iban")));
      sb.append(", Kontoart ").append(leer(m.get("acctype")));
      sb.append(", Bezeichnung ").append(leer(m.get("konto")));
      sb.append(", Zusatz ").append(leer(m.get("extension")));
      sb.append(", W\u00e4hrung ").append(leer(m.get("cur")));
      if (cl != null)
        sb.append("\n    Depotabruf (HKWPD) erlaubt: ").append(hkwpd ? "JA" : "nein").append(", Wertpapier-Auftr\u00e4ge: ").append(wp.isEmpty() ? "keine" : wp.toString());
      if (nummer != null && gewaehlt != null && nummer.equals(gewaehlt))
        sb.append("\n    <== entspricht dem gew\u00e4hlten Konto in Hibiscus");
    }
    return sb.toString();
  }

  private static int nr(String el)
  {
    try
    {
      return Integer.parseInt(el.substring(el.indexOf('_') + 1));
    }
    catch (Exception e)
    {
      return 0;
    }
  }

  private static String leer(String s)
  {
    return (s == null || s.length() == 0) ? "leer" : "\"" + s + "\"";
  }

  /**
   * Fuehrende Nullen und die letzten drei Stellen bleiben sichtbar, der Rest wird durch Sterne ersetzt.
   */
  public static String verdecke(String s)
  {
    if (s == null || s.length() == 0)
      return "leer";
    int n = s.length();
    if (n <= 3)
      return "*** (" + n + " Stellen)";
    StringBuilder sb = new StringBuilder();
    boolean fuehrend = true;
    for (int i = 0; i < n; ++i)
    {
      char c = s.charAt(i);
      if (i >= n - 3)
        sb.append(c);
      else if (fuehrend && c == '0')
        sb.append('0');
      else
      {
        fuehrend = false;
        sb.append('*');
      }
    }
    return sb.toString() + " (" + n + " Stellen)";
  }

  static String verdeckeIban(String s)
  {
    if (s == null || s.length() == 0)
      return "leer";
    int n = s.length();
    if (n <= 8)
      return "***";
    StringBuilder sb = new StringBuilder();
    sb.append(s.substring(0, 2));
    for (int i = 2; i < n - 6; ++i)
      sb.append('*');
    sb.append(s.substring(n - 6));
    return sb.toString();
  }
}

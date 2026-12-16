package hibiscus.depot.konto;

import java.util.ArrayList;
import java.util.List;

/**
 * Sucht unter den Offline-Konten die, die nach der easybank-Kreditkarte aussehen: Die Kontonummer (oder die Endung der IBAN) stimmt mit
 * einem gewaehlten PDF ueberein, oder die Bezeichnung enthaelt "easy". Findet sich keines, darf das Plugin ein Konto anlegen.
 */
public final class KontoSuche
{
  private KontoSuche()
  {
  }

  /**
   * @param konten die Offline-Konten von Hibiscus.
   * @param auszuege die gelesenen Auszuege (darf leer sein).
   * @return die Konten, die zur easybank-Kreditkarte passen koennten.
   */
  public static List<KontoInhalt> kandidaten(List<KontoInhalt> konten, List<Auszug> auszuege)
  {
    List<KontoInhalt> r = new ArrayList<KontoInhalt>();
    for (KontoInhalt k : konten)
    {
      if (passt(k, auszuege))
        r.add(k);
    }
    return r;
  }

  /**
   * @param konten die Offline-Konten von Hibiscus.
   * @param auszuege die gelesenen Auszuege (darf leer sein).
   * @return die Konten, die im Reiter Konten der easyBank-Seite stehen: Kreditkartenkonten und die, die zu den Auszuegen passen
   *         (Name mit "easy", gleiche Kontonummer). Andere Offline-Konten, zum Beispiel die Bargeldkasse, gehoeren dort nicht hin.
   */
  public static List<KontoInhalt> zeigen(List<KontoInhalt> konten, List<Auszug> auszuege)
  {
    List<KontoInhalt> r = new ArrayList<KontoInhalt>();
    for (KontoInhalt k : konten)
    {
      if (istKreditkarte(k) || passt(k, auszuege))
        r.add(k);
    }
    return r;
  }

  static boolean istKreditkarte(KontoInhalt k)
  {
    return k.getArt() != null && k.getArt().toLowerCase().contains("kreditkarte");
  }

  static boolean passt(KontoInhalt k, List<Auszug> auszuege)
  {
    if (k.getName() != null && k.getName().toLowerCase().contains("easy"))
      return true;
    String eigene = k.getKontonummer() != null ? k.getKontonummer().replaceAll("\\s", "") : "";
    String iban = k.getIban() != null ? k.getIban().replaceAll("\\s", "") : "";
    for (Auszug a : auszuege)
    {
      String nr = a.getKontonummer();
      if (nr == null || nr.length() == 0)
        continue;
      if (eigene.equals(nr) || (iban.length() > 0 && iban.endsWith(nr)))
        return true;
    }
    return false;
  }
}

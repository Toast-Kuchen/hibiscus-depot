package hibiscus.depot.konto;

import java.util.ArrayList;
import java.util.List;

import hibiscus.depot.model.SpiegelZuordnung;

/**
 * Das Urteil ueber das Konto einer Quelle: keines gefunden, genau eines oder mehrere. Daraus folgt, ob der Knopf "Konto anlegen"
 * aktiv ist: nur wenn die Quelle sich ohne weitere Daten anlegen laesst und gar kein passendes Konto da ist.
 * Kennt das Plugin die Zuordnung der Salden (Reiter "Salden in Hibiscus"), gilt sie vor der Suche nach dem Namen: Ein Konto, das nur den
 * Depotwert eines Depots bekommt, ist nicht das Konto der Quelle (zum Beispiel "Bitpanda_Crypto" neben "Bitpanda_Cash"), und sind
 * trotzdem mehrere Konten uebrig, gilt das Konto, das dem Depot der Quelle fuer das Cash zugeordnet ist.
 */
public final class QuellenBefund
{
  private final Quelle quelle;
  private final List<KontoInhalt> kandidaten;
  private final boolean ausZuordnung;

  /**
   * @param quelle die Quelle.
   * @param konten alle Offline-Konten von Hibiscus.
   */
  public QuellenBefund(Quelle quelle, List<KontoInhalt> konten)
  {
    this(quelle, konten, new ArrayList<SpiegelZuordnung>());
  }

  /**
   * @param quelle die Quelle.
   * @param konten alle Offline-Konten von Hibiscus.
   * @param zuordnungen die Zuordnungen der Salden (Cash- und Depotwert-Konten der Depots); darf leer sein.
   */
  public QuellenBefund(Quelle quelle, List<KontoInhalt> konten, List<SpiegelZuordnung> zuordnungen)
  {
    this.quelle = quelle;
    List<KontoInhalt> gefunden = new ArrayList<KontoInhalt>(quelle.kandidaten(konten));

    // Ein Konto, das nur den Depotwert eines Depots bekommt, nimmt keine Umsaetze der Quelle auf.
    for (SpiegelZuordnung z : zuordnungen)
    {
      if (!z.isCash())
        entferne(gefunden, z.getKontoId());
    }

    boolean zugeordnet = false;
    if (gefunden.size() > 1)
    {
      for (SpiegelZuordnung z : zuordnungen)
      {
        if (z.isCash() && Quelle.fuerDepot(z.getDepotId()) == quelle)
        {
          KontoInhalt cash = suche(gefunden, z.getKontoId());
          if (cash != null)
          {
            gefunden.clear();
            gefunden.add(cash);
            zugeordnet = true;
            break;
          }
        }
      }
    }
    this.kandidaten = gefunden;
    this.ausZuordnung = zugeordnet;
  }

  private static KontoInhalt suche(List<KontoInhalt> konten, int kontoId)
  {
    for (KontoInhalt k : konten)
      if (String.valueOf(kontoId).equals(k.getId()))
        return k;
    return null;
  }

  private static void entferne(List<KontoInhalt> konten, int kontoId)
  {
    KontoInhalt k = suche(konten, kontoId);
    if (k != null)
      konten.remove(k);
  }

  /** @return die Befunde aller Quellen, in der Reihenfolge der Quellen (ohne Zuordnung der Salden). */
  public static List<QuellenBefund> alle(List<KontoInhalt> konten)
  {
    return alle(konten, new ArrayList<SpiegelZuordnung>());
  }

  /** @return die Befunde aller Quellen, in der Reihenfolge der Quellen, mit der Zuordnung der Salden. */
  public static List<QuellenBefund> alle(List<KontoInhalt> konten, List<SpiegelZuordnung> zuordnungen)
  {
    List<QuellenBefund> r = new ArrayList<QuellenBefund>();
    for (Quelle q : Quelle.values())
      r.add(new QuellenBefund(q, konten, zuordnungen));
    return r;
  }

  public Quelle getQuelle()
  {
    return this.quelle;
  }

  /** @return die passenden Konten (leer, eines oder mehrere). */
  public List<KontoInhalt> getKandidaten()
  {
    return this.kandidaten;
  }

  /** @return das Konto, wenn es genau eines gibt, sonst null. */
  public KontoInhalt getKonto()
  {
    return this.kandidaten.size() == 1 ? this.kandidaten.get(0) : null;
  }

  /** @return true, wenn "Konto anlegen" fuer diese Quelle erlaubt ist. */
  public boolean isAnlegenMoeglich()
  {
    return this.quelle.isAnlegbar() && this.kandidaten.isEmpty();
  }

  /** @return die Erklaerung fuer die Spalte "Urteil". */
  public String getUrteil()
  {
    if (this.kandidaten.isEmpty())
    {
      if (this.quelle.isAnlegbar())
        return "Kein Konto gefunden. Mit \"Konto anlegen\" wird eines angelegt.";
      return "Kein Konto gefunden. Anlegen im Reiter easyBank (dort kommen die Daten aus dem PDF).";
    }
    if (this.kandidaten.size() == 1)
    {
      KontoInhalt k = this.kandidaten.get(0);
      long n = k.getAnzahl();
      String wo = k.isOffline() ? "Gefunden" : "Gefunden (Online-Konto)";
      if (this.ausZuordnung)
        wo += " (laut Zuordnung der Salden)";
      if (n == 0)
        return wo + ", noch leer.";
      return wo + ", enth\u00e4lt schon " + n + (n == 1 ? " Umsatz." : " Ums\u00e4tze.");
    }
    StringBuilder sb = new StringBuilder("Mehrere passende Konten (" + this.kandidaten.size() + "): ");
    for (int i = 0; i < this.kandidaten.size(); ++i)
    {
      if (i > 0)
        sb.append(", ");
      sb.append(this.kandidaten.get(i).getName());
    }
    return sb.append(". In Hibiscus pr\u00fcfen, welches gilt.").toString();
  }
}

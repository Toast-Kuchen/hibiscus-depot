package hibiscus.depot.konto;

import java.util.ArrayList;
import java.util.List;

/**
 * Das Urteil ueber das Konto einer Quelle: keines gefunden, genau eines oder mehrere. Daraus folgt, ob der Knopf "Konto anlegen"
 * aktiv ist: nur wenn die Quelle sich ohne weitere Daten anlegen laesst und gar kein passendes Konto da ist.
 */
public final class QuellenBefund
{
  private final Quelle quelle;
  private final List<KontoInhalt> kandidaten;

  /**
   * @param quelle die Quelle.
   * @param konten alle Offline-Konten von Hibiscus.
   */
  public QuellenBefund(Quelle quelle, List<KontoInhalt> konten)
  {
    this.quelle = quelle;
    this.kandidaten = quelle.kandidaten(konten);
  }

  /** @return die Befunde aller Quellen, in der Reihenfolge der Quellen. */
  public static List<QuellenBefund> alle(List<KontoInhalt> konten)
  {
    List<QuellenBefund> r = new ArrayList<QuellenBefund>();
    for (Quelle q : Quelle.values())
      r.add(new QuellenBefund(q, konten));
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

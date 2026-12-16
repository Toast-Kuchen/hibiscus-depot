package hibiscus.depot.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Was aus dem letzten echten Stand eines Depots in die Konten in Hibiscus geschrieben werden darf: das Cash und der Depotwert ohne Cash,
 * jeweils auf zwei Stellen. Es wird nichts geschaetzt und nichts umgerechnet: Ist ein Wert nicht sicher, ist er null und ein Hinweis sagt warum.
 * Die Klasse rechnet nur, ohne Hibiscus und ohne Datenbank.
 */
public final class SpiegelWerte
{
  private final BigDecimal cash;
  private final BigDecimal depot;
  private final String cashHinweis;
  private final String depotHinweis;

  private SpiegelWerte(BigDecimal cash, BigDecimal depot, String cashHinweis, String depotHinweis)
  {
    this.cash = cash;
    this.depot = depot;
    this.cashHinweis = cashHinweis;
    this.depotHinweis = depotHinweis;
  }

  /**
   * @param hatStand ob es einen echten Abruf (oder Import) gibt.
   * @param waehrung die gemeinsame Waehrung der Kurswerte des Standes, null bei gemischten Waehrungen oder ohne Kurswerte.
   * @param summe die Summe des Standes einschliesslich Cash, null wenn es keine gibt.
   * @param bargeld der Teil der Summe, der Cash ist, null wenn er sich nicht trennen laesst.
   * @param ohneKurs die Zahl der Positionen ohne Kurswert.
   * @return die Werte; ein Wert ist null, wenn er nicht geschrieben werden soll, und sein Hinweis sagt warum.
   */
  public static SpiegelWerte berechne(boolean hatStand, String waehrung, BigDecimal summe, BigDecimal bargeld, int ohneKurs)
  {
    String grund = null;
    if (!hatStand)
      grund = "Es ist noch kein Abruf oder Import gespeichert.";
    else if (summe == null)
      grund = "Der letzte Stand hat keine Summe.";
    else if (waehrung == null || !"EUR".equalsIgnoreCase(waehrung))
      grund = "Der letzte Stand ist nicht in Euro (oder hat gemischte W\u00e4hrungen); es wird nichts umgerechnet.";
    else if (bargeld == null)
      grund = "Der letzte Stand trennt das Cash nicht von den Papieren; es wird nichts gesch\u00e4tzt.";
    if (grund != null)
      return new SpiegelWerte(null, null, grund, grund);

    BigDecimal c = bargeld.setScale(2, RoundingMode.HALF_UP);
    if (ohneKurs > 0)
    {
      return new SpiegelWerte(c, null, null, "F\u00fcr " + ohneKurs + (ohneKurs == 1 ? " Papier fehlt" : " Papiere fehlen")
          + " die Kurse, die Summe w\u00e4re unvollst\u00e4ndig.");
    }
    return new SpiegelWerte(c, summe.subtract(bargeld).setScale(2, RoundingMode.HALF_UP), null, null);
  }

  /** @return das Cash in Euro auf zwei Stellen oder null, wenn es nicht geschrieben werden soll. */
  public BigDecimal getCash()
  {
    return this.cash;
  }

  /** @return der Depotwert ohne Cash in Euro auf zwei Stellen oder null, wenn er nicht geschrieben werden soll. */
  public BigDecimal getDepot()
  {
    return this.depot;
  }

  /** @return warum das Cash fehlt, sonst null. */
  public String getCashHinweis()
  {
    return this.cashHinweis;
  }

  /** @return warum der Depotwert fehlt, sonst null. */
  public String getDepotHinweis()
  {
    return this.depotHinweis;
  }

  /**
   * @param art {@link SpiegelZuordnung#CASH} oder {@link SpiegelZuordnung#DEPOT}.
   * @return der Wert zu dieser Art oder null.
   */
  public BigDecimal wert(String art)
  {
    return SpiegelZuordnung.CASH.equals(art) ? this.cash : this.depot;
  }

  /**
   * @param art {@link SpiegelZuordnung#CASH} oder {@link SpiegelZuordnung#DEPOT}.
   * @return der Hinweis zu dieser Art oder null.
   */
  public String hinweis(String art)
  {
    return SpiegelZuordnung.CASH.equals(art) ? this.cashHinweis : this.depotHinweis;
  }
}

package hibiscus.depot.konto;

import java.util.List;

/**
 * Prueft, ob ein Offline-Konto zu den gewaehlten PDF-Auszuegen passt, bevor etwas hineingeschrieben wird: ob es leer ist, ob sein Saldo
 * an den Alten Saldo des ersten Auszugs anschliesst und ob die Auszuege schon eingetragen sind. Es wird nur verglichen, nichts geschrieben.
 */
public final class KontoPruefung
{
  /** Wie gut ein Konto zu den Auszuegen passt. */
  public enum Stufe
  {
    /** Es sind noch keine Auszuege gewaehlt. */
    KEINE_AUSZUEGE,
    /** Der Import kann in dieses Konto schreiben. */
    PASST,
    /** Es ist nicht sicher, was im Konto steht; bitte lesen und entscheiden. */
    HINWEIS,
    /** Hier nicht importieren, bevor es geklaert ist. */
    PROBLEM
  }

  /** Das Ergebnis der Pruefung eines Kontos. */
  public static final class Urteil
  {
    private final Stufe stufe;
    private final String text;

    Urteil(Stufe stufe, String text)
    {
      this.stufe = stufe;
      this.text = text;
    }

    public Stufe getStufe()
    {
      return this.stufe;
    }

    public String getText()
    {
      return this.text;
    }
  }

  private KontoPruefung()
  {
  }

  /**
   * @param konto das Offline-Konto.
   * @param auszuege die gewaehlten Auszuege, nach Zeitraum sortiert (siehe {@link AuszugKette#sortiert(List)}).
   * @return das Urteil mit einem Satz Erklaerung.
   */
  public static Urteil bewerten(KontoInhalt konto, List<Auszug> auszuege)
  {
    if (auszuege == null || auszuege.isEmpty())
      return new Urteil(Stufe.KEINE_AUSZUEGE, "Noch kein PDF gew\u00e4hlt.");
    Auszug erster = auszuege.get(0);
    Auszug letzter = auszuege.get(auszuege.size() - 1);
    Long saldo = konto.getSaldoCent();
    String nummer = nummernHinweis(konto, erster);

    if (konto.getAnzahl() == 0)
    {
      if (saldo == null || saldo.longValue() == 0 || saldo.longValue() == erster.getAlterSaldoCent())
        return new Urteil(Stufe.PASST, "Leer. Der Import setzt den Saldo auf den Alten Saldo des ersten Auszugs ("
            + Geld.text(erster.getAlterSaldoCent()) + ") und tr\u00e4gt die Ums\u00e4tze ein." + nummer);
      return new Urteil(Stufe.HINWEIS, "Leer, aber der Saldo steht auf " + Geld.text(saldo.longValue())
          + "; der Alte Saldo des ersten Auszugs ist " + Geld.text(erster.getAlterSaldoCent()) + ". Zum Eintragen den Saldo des Kontos in Hibiscus auf 0,00 oder auf diesen Alten Saldo stellen."
          + nummer);
    }

    String inhalt = konto.getAnzahl() + " Ums\u00e4tze" + (konto.getErster() != null && konto.getLetzter() != null
        ? " von " + AuszugKette.tag(konto.getErster()) + " bis " + AuszugKette.tag(konto.getLetzter()) : "");
    if (saldo == null)
      return new Urteil(Stufe.HINWEIS, "Enth\u00e4lt " + inhalt + ", aber der Saldo ist unbekannt." + nummer);

    if (konto.getLetzter() != null && !konto.getLetzter().isBefore(erster.getVon()))
    {
      if (saldo.longValue() == letzter.getNeuerSaldoCent())
        return new Urteil(Stufe.HINWEIS, "Enth\u00e4lt " + inhalt + ", der Saldo " + Geld.text(saldo.longValue())
            + " ist der Neue Saldo des letzten Auszugs: Die Ums\u00e4tze sind vermutlich schon eingetragen." + nummer);
      return new Urteil(Stufe.PROBLEM, "Enth\u00e4lt " + inhalt + "; das reicht in den Zeitraum der Ausz\u00fcge (ab " + AuszugKette.tag(erster.getVon())
          + "). Nicht importieren, bevor gekl\u00e4rt ist, was schon drin steht, sonst entstehen doppelte Ums\u00e4tze." + nummer);
    }

    if (saldo.longValue() == erster.getAlterSaldoCent())
      return new Urteil(Stufe.PASST, "Enth\u00e4lt " + inhalt + ". Der Saldo " + Geld.text(saldo.longValue())
          + " ist der Alte Saldo des ersten Auszugs: Der Import schlie\u00dft an." + nummer);
    return new Urteil(Stufe.PROBLEM, "Enth\u00e4lt " + inhalt + ". Der Saldo " + Geld.text(saldo.longValue()) + " passt nicht zum Alten Saldo des ersten Auszugs ("
        + Geld.text(erster.getAlterSaldoCent()) + "); Unterschied " + Geld.text(erster.getAlterSaldoCent() - saldo.longValue()) + "." + nummer);
  }

  private static String nummernHinweis(KontoInhalt konto, Auszug a)
  {
    String nr = a.getKontonummer();
    if (nr == null || nr.length() == 0)
      return "";
    String eigene = konto.getKontonummer() != null ? konto.getKontonummer().replaceAll("\\s", "") : "";
    String iban = konto.getIban() != null ? konto.getIban().replaceAll("\\s", "") : "";
    if (eigene.equals(nr) || (iban.length() > 0 && iban.endsWith(nr)))
      return " Die Kontonummer stimmt mit dem PDF \u00fcberein.";
    return "";
  }
}

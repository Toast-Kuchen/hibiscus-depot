package hibiscus.depot.konto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import hibiscus.depot.konto.KontoPruefung.Stufe;

/**
 * Der Plan fuer das Eintragen: welche Auszuege in welches Konto kommen, welche Umsaetze daraus entstehen (mit dem Saldo nach jedem
 * Umsatz) und was am Ende im Konto stehen muss. Ist etwas nicht in Ordnung, steht der Grund in {@link #getGruende()} und es wird nichts
 * geschrieben. Reine Rechnung ohne Hibiscus, damit sie getestet werden kann.
 */
public final class Importplan
{
  /** Ein Umsatz, wie er in Hibiscus entstehen soll. */
  public static final class Posten
  {
    private final LocalDate datum;
    private final LocalDate valuta;
    private final long betragCent;
    private final String gegenkonto;
    private final String zweck;
    private final String art;
    private final long saldoDanachCent;

    Posten(LocalDate datum, LocalDate valuta, long betragCent, String gegenkonto, String zweck, String art, long saldoDanachCent)
    {
      this.datum = datum;
      this.valuta = valuta;
      this.betragCent = betragCent;
      this.gegenkonto = gegenkonto;
      this.zweck = zweck;
      this.art = art;
      this.saldoDanachCent = saldoDanachCent;
    }

    public LocalDate getDatum()
    {
      return this.datum;
    }

    public LocalDate getValuta()
    {
      return this.valuta;
    }

    public long getBetragCent()
    {
      return this.betragCent;
    }

    /** @return der Name des Gegenkontos (der Haendler mit Ort und Land). */
    public String getGegenkonto()
    {
      return this.gegenkonto;
    }

    /** @return der Verwendungszweck (bei Fremdwaehrung Originalbetrag und Kurs). */
    public String getZweck()
    {
      return this.zweck;
    }

    /** @return die Art (Kartenzahlung, Erstattung, Aufladung). */
    public String getArt()
    {
      return this.art;
    }

    /** @return der Saldo des Kontos nach diesem Umsatz in Cent. */
    public long getSaldoDanachCent()
    {
      return this.saldoDanachCent;
    }
  }

  private final List<String> gruende = new ArrayList<String>();
  private final List<Auszug> neu = new ArrayList<Auszug>();
  private final List<Auszug> schonDa = new ArrayList<Auszug>();
  private final List<Posten> posten = new ArrayList<Posten>();
  private long startSaldoCent = 0;
  private long endSaldoCent = 0;
  private boolean kontoLeer = false;

  private Importplan()
  {
  }

  /**
   * @param konto das Zielkonto mit dem, was jetzt darin steht.
   * @param auszuege die gewaehlten Auszuege.
   * @param eingetragen die Schluessel der Auszuege, die fuer das Konto schon eingetragen sind (siehe {@link AuszugRegister}).
   * @return der Plan; bei Problemen ohne Auszuege und Posten, mit Gruenden.
   */
  public static Importplan berechnen(KontoInhalt konto, List<Auszug> auszuege, Set<String> eingetragen)
  {
    Importplan p = new Importplan();
    List<Auszug> sortiert = AuszugKette.sortiert(auszuege);
    if (sortiert.isEmpty())
    {
      p.gruende.add("Es ist kein lesbarer Auszug gew\u00e4hlt.");
      return p;
    }
    for (Auszug a : sortiert)
    {
      String name = AuszugKette.zeitraum(a);
      if (!a.isGeprueft())
        p.gruende.add("Auszug " + name + ": " + a.getPruefHinweise().get(0));
      if (!a.getHinweise().isEmpty())
        p.gruende.add("Auszug " + name + ": Eine Zeile wurde nicht verstanden (" + a.getHinweise().get(0) + ").");
    }
    p.gruende.addAll(AuszugKette.pruefen(null, sortiert));
    for (Auszug a : sortiert)
    {
      if (eingetragen.contains(AuszugRegister.schluessel(a)))
        p.schonDa.add(a);
      else
        p.neu.add(a);
    }
    if (p.neu.isEmpty())
    {
      p.gruende.add("Alle gew\u00e4hlten Ausz\u00fcge sind schon eingetragen.");
      return p.leer();
    }
    // Nur die neuen Auszuege muessen an das Konto anschliessen; die schon eingetragenen sind ja bereits darin.
    KontoPruefung.Urteil u = KontoPruefung.bewerten(konto, p.neu);
    if (u.getStufe() != Stufe.PASST)
      p.gruende.add("Das Konto \"" + konto.getName() + "\" passt nicht: " + u.getText());
    if (!p.schonDa.isEmpty() && !p.neu.isEmpty())
    {
      // Ein schon eingetragener Auszug nach einem neuen waere eine Luecke in der Reihenfolge.
      Auszug erstesNeu = p.neu.get(0);
      for (Auszug a : p.schonDa)
        if (a.getVon().isAfter(erstesNeu.getVon()))
          p.gruende.add("Der Auszug " + AuszugKette.zeitraum(a) + " ist schon eingetragen, liegt aber nach einem noch nicht eingetragenen. "
              + "So kann der Saldo nicht stimmen.");
    }
    if (!p.gruende.isEmpty())
      return p.leer();

    p.kontoLeer = konto.getAnzahl() == 0;
    p.startSaldoCent = p.neu.get(0).getAlterSaldoCent();
    long saldo = p.startSaldoCent;
    for (Auszug a : p.neu)
    {
      for (Buchung b : a.getBuchungen())
      {
        saldo += b.getBetragCent();
        p.posten.add(new Posten(b.getBeleg(), b.getValuta(), b.getBetragCent(), b.getBeschreibung(), zweck(b), art(b), saldo));
      }
    }
    p.endSaldoCent = saldo;
    return p;
  }

  private Importplan leer()
  {
    this.neu.clear();
    this.posten.clear();
    return this;
  }

  static String art(Buchung b)
  {
    if (b.isAufladung())
      return "Aufladung";
    if (b.isGutschrift())
      return "Erstattung";
    return "Kartenzahlung";
  }

  static String zweck(Buchung b)
  {
    if (b.isFremdwaehrung())
    {
      StringBuilder sb = new StringBuilder();
      sb.append("Original ").append(b.getOriginalWaehrung()).append(' ').append(Geld.zahl(b.getOriginalCent().longValue()));
      if (b.getKurs() != null)
        sb.append(", Kurs 1 EUR = ").append(b.getKurs()).append(' ').append(b.getOriginalWaehrung());
      return sb.toString();
    }
    if (b.getZusatz() != null && b.getZusatz().length() > 0)
      return b.getZusatz();
    if (b.getKarte() != null)
      return b.getKarte();
    return "Kreditkarte";
  }

  /** @return die Gruende, warum nicht eingetragen werden darf; leer, wenn alles in Ordnung ist. */
  public List<String> getGruende()
  {
    return Collections.unmodifiableList(this.gruende);
  }

  /** @return true, wenn eingetragen werden kann. */
  public boolean isMoeglich()
  {
    return this.gruende.isEmpty() && !this.posten.isEmpty();
  }

  /** @return die Auszuege, die eingetragen werden, nach Zeitraum sortiert. */
  public List<Auszug> getNeue()
  {
    return Collections.unmodifiableList(this.neu);
  }

  /** @return die Auszuege, die schon eingetragen waren und uebersprungen werden. */
  public List<Auszug> getSchonDa()
  {
    return Collections.unmodifiableList(this.schonDa);
  }

  /** @return die Umsaetze in der Reihenfolge, in der sie entstehen. */
  public List<Posten> getPosten()
  {
    return Collections.unmodifiableList(this.posten);
  }

  /** @return der Saldo des Kontos vor dem ersten neuen Umsatz in Cent (der Alte Saldo des ersten neuen Auszugs). */
  public long getStartSaldoCent()
  {
    return this.startSaldoCent;
  }

  /** @return der Saldo, der nach dem Eintragen im Konto stehen muss (der Neue Saldo des letzten Auszugs) in Cent. */
  public long getEndSaldoCent()
  {
    return this.endSaldoCent;
  }

  /** @return true, wenn das Konto noch keine Umsaetze hat; dann wird sein Saldo vorher auf den Startsaldo gestellt. */
  public boolean isKontoLeer()
  {
    return this.kontoLeer;
  }
}

package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;

import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.TabFolder;

import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.jameica.hbci.gui.chart.LineChartData;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.model.Zeitraum;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Reiter mit dem Kursverlauf aus den gespeicherten Kursen: ein Papier oder, mit "Alle Positionen", alle Papiere in
 * einem Diagramm. Weil die Kurse sehr verschieden hoch sind, steht jede Linie im Vergleich auf 100 am Anfang des
 * Zeitraums. Das sind reine Kursverlaeufe: Kaeufe, Verkaeufe und Ausschuettungen sind nicht eingerechnet.
 */
public class KursverlaufTab
{
  /** Ein Papier in der Auswahl. */
  public static class Auswahl
  {
    private final String isin;
    private final String name;
    private final boolean anleihe;
    private final BigDecimal einstandskurs;
    private final String einstandEinheit;

    /**
     * @param isin die ISIN.
     * @param name die Bezeichnung.
     * @param anleihe true bei Anleihen (Kurs in Prozent).
     * @param einstandskurs der Einstandskurs oder null.
     * @param einstandEinheit die Einheit des Einstandskurses oder null.
     */
    public Auswahl(String isin, String name, boolean anleihe, BigDecimal einstandskurs, String einstandEinheit)
    {
      this.isin = isin;
      this.name = name != null && name.length() > 0 ? name : isin;
      this.anleihe = anleihe;
      this.einstandskurs = einstandskurs;
      this.einstandEinheit = einstandEinheit;
    }

    /** @return die ISIN. */
    public String getIsin()
    {
      return this.isin;
    }

    /** @return die Bezeichnung. */
    public String getName()
    {
      return this.name;
    }

    /**
     * @see java.lang.Object#toString()
     */
    public String toString()
    {
      return this.isin == null ? this.name : this.name + " (" + this.isin + ")";
    }
  }

  private final static Auswahl ALLE = new Auswahl(null, "Alle Positionen (Index 100)", false, null, null);

  private final TabFolder folder;
  private final DepotSpeicher speicher;
  private final SelectInput papier;
  private final SelectInput zeitraum;
  private final Diagramme.LinienDiagramm diagramm = new Diagramme.LinienDiagramm();
  private final List<Auswahl> papiere = new ArrayList<Auswahl>();

  /**
   * @param folder die Karteikarten, an die der Reiter gehaengt wird.
   * @param speicher der Speicher.
   */
  public KursverlaufTab(TabFolder folder, DepotSpeicher speicher)
  {
    this.folder = folder;
    this.speicher = speicher;
    TabGroup tab = new TabGroup(folder, "Kursverlauf", true);
    tab.addText("Gespeicherte Tageskurse eines Papiers. Mit \"Alle Positionen\" stehen alle Papiere in einem Diagramm, jede Linie am Anfang des "
        + "Zeitraums auf 100 gesetzt: So siehst du, welches Papier seitdem wie viel gelaufen ist. Doppelklick auf einen Legendeneintrag blendet eine Linie "
        + "aus oder ein. Es sind reine Kurse, ohne K\u00e4ufe, Verk\u00e4ufe und Aussch\u00fcttungen.", true);

    List<Auswahl> start = new ArrayList<Auswahl>();
    start.add(ALLE);
    this.papier = new SelectInput(start, ALLE);
    this.zeitraum = new SelectInput(Zeitraum.values(), Zeitraum.JAHR);
    Listener neu = new Listener()
    {
      public void handleEvent(Event event)
      {
        aktualisiere();
      }
    };
    this.papier.addListener(neu);
    this.zeitraum.addListener(neu);
    tab.addLabelPair("Papier", this.papier);
    tab.addLabelPair("Zeitraum", this.zeitraum);
    tab.addPart(this.diagramm);
  }

  /**
   * Setzt die Papiere der Auswahl. Das gewaehlte Papier bleibt gewaehlt, wenn es noch dabei ist.
   * @param neu die Papiere.
   */
  public void setzePapiere(List<Auswahl> neu)
  {
    Object alt = this.papier.getValue();
    this.papiere.clear();
    this.papiere.addAll(neu);
    List<Auswahl> liste = new ArrayList<Auswahl>();
    liste.add(ALLE);
    liste.addAll(neu);
    Object wahl = ALLE;
    for (Auswahl a : liste)
    {
      if (alt instanceof Auswahl && a.isin != null && a.isin.equals(((Auswahl) alt).isin))
        wahl = a;
    }
    this.papier.setList(liste);
    this.papier.setValue(wahl);
    aktualisiere();
  }

  /**
   * Waehlt ein Papier aus (Drill-down) und zeigt den Reiter.
   * @param isin die ISIN.
   * @return true, wenn das Papier in der Auswahl ist.
   */
  public boolean waehle(String isin)
  {
    for (Auswahl a : this.papiere)
    {
      if (a.isin != null && a.isin.equals(isin))
      {
        this.papier.setValue(a);
        aktualisiere();
        return true;
      }
    }
    return false;
  }

  /**
   * Zeichnet das Diagramm neu. Muss im Oberflaechen-Thread laufen.
   */
  public void aktualisiere()
  {
    List<LineChartData> linien = new ArrayList<LineChartData>();
    String titel = "";
    try
    {
      Zeitraum z = (Zeitraum) this.zeitraum.getValue();
      Object wahl = this.papier.getValue();
      Collection<Kurs> kurse = this.speicher.kurse().values();
      if (wahl == null || wahl == ALLE)
        titel = alle(kurse, z, linien);
      else
        titel = eines(kurse, z, (Auswahl) wahl, linien);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read prices for chart", e);
      titel = "Die Kurse konnten nicht gelesen werden";
    }
    this.diagramm.setze(titel, linien);
  }

  private String eines(Collection<Kurs> kurse, Zeitraum z, Auswahl a, List<LineChartData> linien)
  {
    Verlauf.Kursreihe r = Verlauf.kurse(kurse, a.isin, z);
    if (a.anleihe && !"%".equals(r.getEinheit()))
      return a.name + ": f\u00fcr Anleihen sind keine Kurse in Prozent gespeichert";
    if (r.getPunkte().size() == 0)
      return a.name + ": keine gespeicherten Kurse im Zeitraum";
    linien.add(Diagramme.linie(a.name, r.getPunkte(), Diagramme.farbe(0), false));
    // Einstandskurs als waagerechte Linie, wenn er in derselben Einheit vorliegt (Euro je Stueck)
    if (a.einstandskurs != null && a.einstandskurs.signum() > 0 && r.getEinheit() != null && r.getEinheit().equalsIgnoreCase(a.einstandEinheit)
        && r.getPunkte().size() > 1)
    {
      List<Punkt> ek = new ArrayList<Punkt>();
      ek.add(new Punkt(r.getPunkte().get(0).getTag(), a.einstandskurs));
      ek.add(new Punkt(r.getPunkte().get(r.getPunkte().size() - 1).getTag(), a.einstandskurs));
      linien.add(Diagramme.linie("Einstandskurs", ek, Diagramme.farbe(1), false));
    }
    return a.name + ": Kurs in " + r.getEinheit();
  }

  private String alle(Collection<Kurs> kurse, Zeitraum z, List<LineChartData> linien)
  {
    // Gemeinsames Zeitfenster: Es endet am letzten Kurs aller Papiere der Auswahl.
    Date ende = null;
    for (Auswahl a : this.papiere)
    {
      Date t = Verlauf.letzterTag(kurse, a.isin);
      if (t != null && (ende == null || t.after(ende)))
        ende = t;
    }
    Date von = z != null ? z.von(ende) : null;
    int i = 0;
    for (Auswahl a : this.papiere)
    {
      Verlauf.Kursreihe r = Verlauf.kurseAb(kurse, a.isin, von);
      if (a.anleihe && !"%".equals(r.getEinheit()))
        continue;
      List<Punkt> idx = Verlauf.indexiert(r.getPunkte());
      if (idx.size() < 2)
        continue;
      linien.add(Diagramme.linie(a.name, idx, Diagramme.farbe(i), false));
      ++i;
    }
    if (linien.size() == 0)
      return "Keine Papiere mit gespeicherten Kursen im Zeitraum";
    return "Alle Positionen: Kursverlauf, Index 100 = erster Kurs im Zeitraum (" + linien.size() + " Papiere)";
  }

  /** @return die Karteikarten, damit der Aufrufer den Reiter anzeigen kann. */
  public TabFolder getFolder()
  {
    return this.folder;
  }
}

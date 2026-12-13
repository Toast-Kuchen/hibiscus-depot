package hibiscus.depot.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.eclipse.swt.widgets.TabFolder;

import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.jameica.hbci.gui.chart.LineChartData;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Reiter mit der Entwicklung des Depotwerts: die gespeicherten Staende (Abrufe und Nachtraege) in Euro als Linie je Depot,
 * bei mehreren Depots dazu die Summe. Zwischen zwei Staenden verbindet die Linie gerade; es wird nichts geschaetzt.
 */
public class EntwicklungTab
{
  private final DepotSpeicher speicher;
  private final Supplier<List<Depot>> depots;
  private final Diagramme.LinienDiagramm diagramm = new Diagramme.LinienDiagramm();

  /**
   * @param folder die Karteikarten, an die der Reiter gehaengt wird.
   * @param speicher der Speicher.
   * @param depots liefert die Depots, die gezeigt werden.
   */
  public EntwicklungTab(TabFolder folder, DepotSpeicher speicher, Supplier<List<Depot>> depots)
  {
    this.speicher = speicher;
    this.depots = depots;
    TabGroup tab = new TabGroup(folder, "Entwicklung", true);
    tab.addText("Gespeicherte St\u00e4nde in Euro (Abrufe und Nachtr\u00e4ge). Zwischen zwei St\u00e4nden ist die Linie gerade, es wird nichts gesch\u00e4tzt. "
        + "Bei mehreren Depots zeigt \"Gesamt\" an jedem Tag den letzten bekannten Stand jedes Depots. "
        + "Doppelklick auf einen Legendeneintrag blendet die Linie aus oder ein.", true);
    tab.addPart(this.diagramm);
  }

  /**
   * Liest die Staende neu und zeichnet das Diagramm. Muss im Oberflaechen-Thread laufen.
   */
  public void aktualisiere()
  {
    List<LineChartData> linien = new ArrayList<LineChartData>();
    String titel = "Noch keine gespeicherten St\u00e4nde";
    try
    {
      List<List<Punkt>> alle = new ArrayList<List<Punkt>>();
      List<LineChartData> einzel = new ArrayList<LineChartData>();
      int i = 0;
      for (Depot d : this.depots.get())
      {
        List<Punkt> p = Verlauf.staende(this.speicher.verlauf(d.getId()));
        if (p.size() == 0)
          continue;
        alle.add(p);
        einzel.add(Diagramme.linie(d.getName(), p, Diagramme.farbe(i + 1), false));
        ++i;
      }
      if (alle.size() > 1)
        linien.add(Diagramme.linie("Gesamt", Verlauf.gesamt(alle), new int[] {0x20, 0x20, 0x20}, false));
      linien.addAll(einzel);
      if (linien.size() > 0)
        titel = "Entwicklung des Depotwerts (Euro)";
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read states for chart", e);
      titel = "Die St\u00e4nde konnten nicht gelesen werden";
    }
    this.diagramm.setze(titel, linien);
  }
}

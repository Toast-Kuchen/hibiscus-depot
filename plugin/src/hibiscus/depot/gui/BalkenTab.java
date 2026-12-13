package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.TabFolder;

import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.util.TabGroup;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.Punkt;

/**
 * Reiter mit Balken je Wertpapier: Kurswert, Gewinn oder Verlust, Gewinn in Prozent oder Anteil. Positionen, bei denen
 * der gewaehlte Wert fehlt (zum Beispiel ohne Einstandskurs), kommen nicht vor.
 */
public class BalkenTab
{
  /** Was die Balken zeigen. */
  public enum Art
  {
    KURSWERT("Kurswert"),
    GEWINN("Gewinn/Verlust"),
    PROZENT("Gewinn/Verlust in %"),
    ANTEIL("Anteil in %");

    private final String text;

    private Art(String text)
    {
      this.text = text;
    }

    /**
     * @see java.lang.Enum#toString()
     */
    public String toString()
    {
      return this.text;
    }
  }

  private final static int MAX_BALKEN = 30;

  private final SelectInput art;
  private final Diagramme.BalkenDiagramm diagramm = new Diagramme.BalkenDiagramm();
  private List<Position> positionen = new ArrayList<Position>();

  /**
   * @param folder die Karteikarten, an die der Reiter gehaengt wird.
   */
  public BalkenTab(TabFolder folder)
  {
    TabGroup tab = new TabGroup(folder, "Balken", true);
    tab.addText("Ein Balken je Wertpapier, der gr\u00f6\u00dfte Wert zuerst (h\u00f6chstens " + MAX_BALKEN + "). Gewinn und Verlust gibt es nur bei Positionen "
        + "mit Einstandskurs.", true);
    this.art = new SelectInput(Art.values(), Art.KURSWERT);
    this.art.addListener(new Listener()
    {
      public void handleEvent(Event event)
      {
        aktualisiere();
      }
    });
    tab.addLabelPair("Anzeige", this.art);
    tab.addPart(this.diagramm);
  }

  /**
   * Setzt die Positionen und zeichnet neu. Muss im Oberflaechen-Thread laufen.
   * @param list die Positionen.
   */
  public void setze(List<Position> list)
  {
    this.positionen = list != null ? list : new ArrayList<Position>();
    aktualisiere();
  }

  /**
   * Zeichnet die Balken neu. Muss im Oberflaechen-Thread laufen.
   */
  public void aktualisiere()
  {
    Art a = (Art) this.art.getValue();
    if (a == null)
      a = Art.KURSWERT;
    List<Punkt> punkte = new ArrayList<Punkt>();
    for (Position p : this.positionen)
    {
      BigDecimal w = wert(p, a);
      if (w == null)
        continue;
      String name = p.getName() != null && p.getName().length() > 0 ? p.getName() : p.getIsin();
      if (name != null && name.length() > 22)
        name = name.substring(0, 21) + "\u2026";
      punkte.add(new Punkt(null, w, name));
    }
    Collections.sort(punkte, new Comparator<Punkt>()
    {
      public int compare(Punkt x, Punkt y)
      {
        return y.getWert().compareTo(x.getWert());
      }
    });
    if (punkte.size() > MAX_BALKEN)
      punkte = new ArrayList<Punkt>(punkte.subList(0, MAX_BALKEN));
    this.diagramm.setze(punkte.size() == 0 ? a + ": keine Werte vorhanden" : a + " je Wertpapier", punkte);
  }

  private static BigDecimal wert(Position p, Art a)
  {
    switch (a)
    {
      case GEWINN:
        return p.getGewinn();
      case PROZENT:
        return p.getGewinnProzent();
      case ANTEIL:
        return p.getAnteil();
      default:
        return p.getWert();
    }
  }
}

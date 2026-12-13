package hibiscus.depot.gui;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import de.willuhn.jameica.gui.Part;
import de.willuhn.jameica.hbci.gui.chart.BarChart;
import de.willuhn.jameica.hbci.gui.chart.ChartData;
import de.willuhn.jameica.hbci.gui.chart.LineChart;
import de.willuhn.jameica.hbci.gui.chart.LineChartData;
import de.willuhn.jameica.hbci.gui.chart.LineStyle;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Punkt;

/**
 * Hilfen fuer die Diagramme. Gezeichnet wird mit den Diagrammen von Hibiscus (die gleichen wie bei den
 * Konto-Auswertungen). Geht das nicht (zum Beispiel, weil die Klassen in dieser Hibiscus-Version fehlen), steht
 * statt des Diagramms ein Hinweistext, und der Rest des Plugins laeuft weiter.
 */
public class Diagramme
{
  /** Die Linienfarben der Reihe nach, damit mehrere Linien unterscheidbar bleiben. */
  private final static int[][] FARBEN = {
      {0x25, 0x7d, 0xe0}, {0xf4, 0x72, 0x30}, {0x00, 0xb8, 0x94}, {0xf2, 0xa6, 0x00}, {0xee, 0x7f, 0xac}, {0x00, 0x8a, 0x17},
      {0x6a, 0x4c, 0xe2}, {0xec, 0x46, 0x47}, {0x7f, 0x3c, 0x00}, {0x00, 0x7a, 0x9a}, {0x80, 0x80, 0x80}, {0x40, 0x40, 0x40}};

  /**
   * @param i die laufende Nummer der Linie.
   * @return die Farbe als Rot, Gruen, Blau.
   */
  public static int[] farbe(int i)
  {
    return FARBEN[Math.abs(i) % FARBEN.length];
  }

  /**
   * Eine Linie fuer {@link LinienDiagramm}.
   * @param name der Name in der Legende.
   * @param punkte die Punkte (Tag und Wert), aufsteigend nach Tag.
   * @param farbe die Farbe oder null.
   * @param gefuellt true, wenn die Flaeche unter der Linie gefuellt wird.
   * @return die Linie.
   */
  public static LineChartData linie(final String name, final List<Punkt> punkte, final int[] farbe, final boolean gefuellt)
  {
    return new LineChartData()
    {
      public List getData() throws RemoteException
      {
        return punkte;
      }

      public String getLabel() throws RemoteException
      {
        return name;
      }

      public String getDataAttribute() throws RemoteException
      {
        return "wert";
      }

      public String getLabelAttribute() throws RemoteException
      {
        return "tag";
      }

      /** Gerade Verbindung zwischen den Punkten (nicht als Treppe). */
      public boolean getCurve() throws RemoteException
      {
        return true;
      }

      public boolean isLegendEnabled() throws RemoteException
      {
        return true;
      }

      public int getLineWidth() throws RemoteException
      {
        return 2;
      }

      public LineStyle getLineStyle() throws RemoteException
      {
        return LineStyle.SOLID;
      }

      public int[] getColor() throws RemoteException
      {
        return farbe;
      }

      public boolean isFilled() throws RemoteException
      {
        return gefuellt;
      }
    };
  }

  /**
   * Die Balken fuer {@link BalkenDiagramm}: je Punkt ein Balken mit dem Namen als Beschriftung.
   * @param punkte die Punkte (Name und Wert).
   * @return die Balken.
   */
  public static ChartData balken(final List<Punkt> punkte)
  {
    return new ChartData()
    {
      public List getData() throws RemoteException
      {
        return punkte;
      }

      public String getLabel() throws RemoteException
      {
        return "";
      }

      public String getDataAttribute() throws RemoteException
      {
        return "wert";
      }

      public String getLabelAttribute() throws RemoteException
      {
        return "name";
      }
    };
  }

  /**
   * Ein Liniendiagramm mit Datum auf der waagerechten Achse. Doppelklick auf einen Legendeneintrag blendet die Linie
   * aus oder ein, das Menue der Legende hat "alle anzeigen" und "alle ausblenden" (beides kommt von Hibiscus).
   */
  public static class LinienDiagramm implements Part
  {
    private Composite comp = null;
    private LineChart chart = null;
    private String titel = "";

    /**
     * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
     */
    public void paint(Composite parent) throws RemoteException
    {
      this.comp = huelle(parent);
      try
      {
        this.chart = new LineChart();
        this.chart.setTitle(this.titel);
        this.chart.paint(this.comp);
      }
      catch (Throwable t)
      {
        Logger.error("hibiscus.depot: unable to create line chart", t);
        this.chart = null;
        hinweis(this.comp, t);
      }
    }

    /**
     * Zeigt die Linien. Muss im Oberflaechen-Thread laufen.
     * @param titel der Titel des Diagramms.
     * @param linien die Linien; leer zeigt ein leeres Diagramm mit dem Titel.
     */
    public void setze(String titel, List<LineChartData> linien)
    {
      this.titel = titel != null ? titel : "";
      if (this.chart == null || this.comp == null || this.comp.isDisposed())
        return;
      try
      {
        this.chart.removeAllData();
        if (linien.size() == 0)
          this.chart.addData(linie("", new ArrayList<Punkt>(), null, false));
        for (LineChartData l : linien)
          this.chart.addData(l);
        this.chart.setTitle(this.titel);
        this.chart.redraw();
        this.comp.layout(true, true);
      }
      catch (Throwable t)
      {
        Logger.error("hibiscus.depot: unable to draw line chart", t);
      }
    }
  }

  /**
   * Ein Balkendiagramm; je Balken eine Beschriftung.
   */
  public static class BalkenDiagramm implements Part
  {
    private Composite comp = null;
    private BarChart chart = null;
    private String titel = "";

    /**
     * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
     */
    public void paint(Composite parent) throws RemoteException
    {
      this.comp = huelle(parent);
      try
      {
        this.chart = new BarChart();
        this.chart.setTitle(this.titel);
        this.chart.paint(this.comp);
      }
      catch (Throwable t)
      {
        Logger.error("hibiscus.depot: unable to create bar chart", t);
        this.chart = null;
        hinweis(this.comp, t);
      }
    }

    /**
     * Zeigt die Balken. Muss im Oberflaechen-Thread laufen.
     * @param titel der Titel des Diagramms.
     * @param punkte die Balken (Name und Wert); Werte unter 0,01 zeichnet Hibiscus nicht.
     */
    public void setze(String titel, List<Punkt> punkte)
    {
      this.titel = titel != null ? titel : "";
      if (this.chart == null || this.comp == null || this.comp.isDisposed())
        return;
      try
      {
        this.chart.removeAllData();
        this.chart.addData(balken(punkte));
        this.chart.setTitle(this.titel);
        this.chart.redraw();
        this.comp.layout(true, true);
      }
      catch (Throwable t)
      {
        Logger.error("hibiscus.depot: unable to draw bar chart", t);
      }
    }
  }

  private static Composite huelle(Composite parent)
  {
    Composite comp = new Composite(parent, SWT.NONE);
    comp.setLayoutData(new GridData(GridData.FILL_BOTH));
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    comp.setLayout(gl);
    return comp;
  }

  private static void hinweis(Composite comp, Throwable t)
  {
    Label l = new Label(comp, SWT.WRAP);
    l.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    l.setText("Das Diagramm kann in dieser Hibiscus-Version nicht gezeigt werden: " + t.getClass().getSimpleName()
        + (t.getMessage() != null ? " " + t.getMessage() : "") + ". Die Zahlen stehen in den Tabellen.");
  }
}

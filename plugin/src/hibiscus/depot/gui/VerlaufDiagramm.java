package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import de.willuhn.jameica.gui.Part;
import de.willuhn.jameica.hbci.gui.chart.LineChartData;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.model.Zeitraum;

/**
 * Ein Liniendiagramm mit Zeitraum-Leiste (1M bis Max) und einer Zeile mit der Aenderung im Zeitraum, zum Beispiel
 * "01.01.30 bis 13.12.30: +4,50 % Kursaenderung". Die Daten kommen von einem {@link Lieferant}, der je Zeitraum die Linien liefert.
 * <p>
 * Die Flaeche unter der Linie wird nur gefuellt, wenn genau eine Linie im Diagramm steht (Referenzlinien wie der Einstandskurs
 * zaehlen nicht mit); liegen mehrere Linien uebereinander, bliebe es bei Flaechen unleserlich.
 * <p>
 * Die Leiste ist wahlweise dabei oder wird von aussen gesteuert (zum Beispiel eine gemeinsame Leiste fuer mehrere Diagramme).
 */
public class VerlaufDiagramm implements Part
{
  private final static SimpleDateFormat TAG = new SimpleDateFormat("dd.MM.yy");

  /** Eine Linie im Diagramm. */
  public static class Linie
  {
    private final String name;
    private final List<Punkt> punkte;
    private final int[] farbe;
    private final boolean referenz;

    /**
     * @param name der Name in der Legende.
     * @param punkte die Punkte, aufsteigend nach Tag.
     * @param farbe die Farbe oder null.
     * @param referenz true bei einer Hilfslinie (zum Beispiel Einstandskurs), die nicht als eigene Kurve zaehlt.
     */
    public Linie(String name, List<Punkt> punkte, int[] farbe, boolean referenz)
    {
      this.name = name;
      this.punkte = punkte;
      this.farbe = farbe;
      this.referenz = referenz;
    }
  }

  /** Was ein Lieferant fuer einen Zeitraum liefert. */
  public static class Daten
  {
    private final String titel;
    private final List<Linie> linien;
    private final String aenderungsart;
    private final String zeile;

    /**
     * @param titel der Titel ueber dem Diagramm; bei fehlenden Daten steht hier der Grund.
     * @param linien die Linien, schon auf den Zeitraum beschnitten; leer zeigt ein leeres Diagramm.
     * @param aenderungsart Wort hinter der Prozentzeile ("Kursaenderung", "Wertaenderung ..."); null, wenn keine Zeile stehen soll
     *          (zum Beispiel beim Vergleich mehrerer Papiere).
     */
    public Daten(String titel, List<Linie> linien, String aenderungsart)
    {
      this(titel, linien, aenderungsart, null);
    }

    /**
     * @param titel der Titel ueber dem Diagramm; bei fehlenden Daten steht hier der Grund.
     * @param linien die Linien, schon auf den Zeitraum beschnitten.
     * @param aenderungsart siehe oben; wird nicht beachtet, wenn eine eigene Zeile gegeben ist.
     * @param zeile die ganze Zeile unter dem Titel (statt der Prozentzeile aus der Linie) oder null.
     */
    public Daten(String titel, List<Linie> linien, String aenderungsart, String zeile)
    {
      this.titel = titel;
      this.linien = linien != null ? linien : new ArrayList<Linie>();
      this.aenderungsart = aenderungsart;
      this.zeile = zeile;
    }
  }

  /** Liefert die Daten fuer einen Zeitraum. */
  public interface Lieferant
  {
    /**
     * @param zeitraum der gewaehlte Zeitraum.
     * @return die Daten, nie null.
     */
    Daten liefere(Zeitraum zeitraum);
  }

  private final boolean mitLeiste;
  private Composite comp = null;
  private Composite innen = null;
  private Label zeile = null;
  private ZeitLeiste leiste = null;
  private final Diagramme.LinienDiagramm diagramm = new Diagramme.LinienDiagramm();
  private Lieferant lieferant = null;
  private Zeitraum zeitraum;
  private boolean gewaehlt = false;
  private int hoehe = 0;

  /**
   * @param mitLeiste true, wenn die Zeitraum-Leiste dazugehoert; false, wenn der Zeitraum mit {@link #setZeitraum(Zeitraum)}
   *          von aussen kommt.
   * @param start der Zeitraum, der zuerst gilt.
   */
  public VerlaufDiagramm(boolean mitLeiste, Zeitraum start)
  {
    this.mitLeiste = mitLeiste;
    this.zeitraum = start;
  }

  /**
   * @param hoehe feste Hoehe in Pixeln (dann waechst das Teil nicht mit); 0 fuellt den verfuegbaren Platz. Vor
   *          {@link #paint(Composite)} aufrufen.
   */
  public void setHoehe(int hoehe)
  {
    this.hoehe = hoehe;
  }

  /**
   * Der Ausschnitt einer Reihe fuer einen Zeitraum: ab dem Tag, den der Zeitraum vom letzten Punkt der Reihe aus zurueckreicht.
   * @param punkte die ganze Reihe, aufsteigend nach Tag.
   * @param zeitraum der Zeitraum.
   * @return die Punkte im Zeitraum (eine Kopie).
   */
  public static List<Punkt> ausschnitt(List<Punkt> punkte, Zeitraum zeitraum)
  {
    if (punkte.size() == 0 || zeitraum == null)
      return new ArrayList<Punkt>(punkte);
    Date ende = punkte.get(punkte.size() - 1).getTag();
    return Verlauf.ab(punkte, zeitraum.von(ende));
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    this.comp = new Composite(parent, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    gl.verticalSpacing = 0;
    this.comp.setLayout(gl);
    if (this.hoehe > 0)
    {
      GridData gd = new GridData(SWT.FILL, SWT.TOP, true, false);
      gd.heightHint = this.hoehe;
      this.comp.setLayoutData(gd);
    }
    else
      this.comp.setLayoutData(new GridData(GridData.FILL_BOTH));

    if (this.mitLeiste)
    {
      this.leiste = new ZeitLeiste(this.comp, this.zeitraum, new java.util.function.Consumer<Zeitraum>()
      {
        public void accept(Zeitraum z)
        {
          zeitraum = z;
          gewaehlt = true;
          aktualisiere();
        }
      });
    }
    this.zeile = new Label(this.comp, SWT.NONE);
    GridData gd = new GridData(GridData.FILL_HORIZONTAL);
    gd.exclude = true;
    this.zeile.setLayoutData(gd);
    this.zeile.setVisible(false);
    this.diagramm.paint(this.comp);
    if (this.lieferant != null)
      aktualisiere();
  }

  /** @return das Element dieses Teils (nach {@link #paint(Composite)}). */
  public Composite getComposite()
  {
    return this.comp;
  }

  /**
   * Setzt den Lieferanten und zeichnet neu. Muss im Oberflaechen-Thread laufen.
   * @param lieferant der Lieferant.
   */
  public void setLieferant(Lieferant lieferant)
  {
    this.lieferant = lieferant;
    aktualisiere();
  }

  /**
   * Setzt den Zeitraum (zum Beispiel von einer gemeinsamen Leiste) und zeichnet neu.
   * @param zeitraum der Zeitraum.
   */
  public void setZeitraum(Zeitraum zeitraum)
  {
    this.zeitraum = zeitraum;
    this.gewaehlt = true;
    if (this.leiste != null)
      this.leiste.setze(zeitraum);
    aktualisiere();
  }

  /** @return der Zeitraum, der gerade gilt. */
  public Zeitraum getZeitraum()
  {
    return this.zeitraum;
  }

  /**
   * Fragt den Lieferanten und zeichnet das Diagramm. Muss im Oberflaechen-Thread laufen.
   */
  public void aktualisiere()
  {
    if (this.lieferant == null || this.comp == null || this.comp.isDisposed())
      return;
    Daten d;
    try
    {
      d = this.lieferant.liefere(this.zeitraum);
      // Solange niemand einen Zeitraum gewaehlt hat und die Leiste dabei ist: gibt es im Zeitraum keine Linie, dann alles zeigen.
      if (this.mitLeiste && !this.gewaehlt && this.zeitraum != Zeitraum.ALLES && hauptpunkte(d) < 2)
      {
        Daten alles = this.lieferant.liefere(Zeitraum.ALLES);
        if (hauptpunkte(alles) >= 2)
        {
          d = alles;
          this.zeitraum = Zeitraum.ALLES;
          if (this.leiste != null)
            this.leiste.setze(Zeitraum.ALLES);
        }
      }
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build chart data", e);
      d = new Daten("Das Diagramm konnte nicht erstellt werden", null, null);
    }

    int haupt = 0;
    Linie hauptlinie = null;
    for (Linie l : d.linien)
    {
      if (!l.referenz)
      {
        ++haupt;
        hauptlinie = l;
      }
    }
    // Eine Linie mit nur einem Punkt wird als kurze Strecke gezeichnet (sonst bliebe das Diagramm leer); dann keine Flaeche.
    boolean einzel = hauptlinie != null && hauptlinie.punkte.size() == 1;
    boolean fuellen = haupt == 1 && !einzel;
    List<LineChartData> linien = new ArrayList<LineChartData>();
    for (Linie l : d.linien)
      linien.add(Diagramme.linie(l.name, l.referenz ? l.punkte : Verlauf.sichtbar(l.punkte), l.farbe, fuellen && !l.referenz));
    this.diagramm.setze(d.titel, linien);
    zeileSetzen(d.zeile != null ? d.zeile : (haupt == 1 ? aenderungszeile(hauptlinie, d.aenderungsart) : null));
  }

  private static int hauptpunkte(Daten d)
  {
    int max = 0;
    for (Linie l : d.linien)
    {
      if (!l.referenz && l.punkte.size() > max)
        max = l.punkte.size();
    }
    return max;
  }

  /**
   * @param tag ein Tag.
   * @return der Tag als TT.MM.JJ.
   */
  static String tag(Date tag)
  {
    synchronized (TAG)
    {
      return TAG.format(tag);
    }
  }

  /** @return die Zeile "TT.MM.JJ bis TT.MM.JJ: +x,xx % Art" oder null, wenn es keine gibt. */
  static String aenderungszeile(Linie l, String art)
  {
    if (l == null || art == null || l.punkte.size() < 2)
      return null;
    BigDecimal a = Verlauf.aenderung(l.punkte);
    if (a == null)
      return null;
    synchronized (TAG)
    {
      return TAG.format(l.punkte.get(0).getTag()) + " bis " + TAG.format(l.punkte.get(l.punkte.size() - 1).getTag()) + ": "
          + DepotView.vorzeichen(a) + " % " + art;
    }
  }

  private void zeileSetzen(String text)
  {
    if (this.zeile == null || this.zeile.isDisposed())
      return;
    boolean da = text != null;
    this.zeile.setText(da ? text : "");
    ((GridData) this.zeile.getLayoutData()).exclude = !da;
    this.zeile.setVisible(da);
    this.comp.layout(true, true);
  }
}

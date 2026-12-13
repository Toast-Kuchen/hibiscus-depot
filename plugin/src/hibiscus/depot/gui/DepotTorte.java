package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import de.willuhn.jameica.gui.Part;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Uebersicht;

/**
 * Die Torte der Depots auf der Einstiegsseite: ein Stueck je Depot nach seinem Wert. Es zaehlen nur Depots, die im Gesamtwert stehen
 * (also mit Stand und in Euro); ein Platzhalter-Depot erscheint erst, wenn es einen Stand hat. Ein Klick auf eine Scheibe oeffnet das
 * Depot, wie ein Doppelklick auf seine Zeile in der Tabelle.
 */
public class DepotTorte implements Part
{
  private final TortePart torte = new TortePart();
  private final Consumer<Depot> oeffne;
  private final Map<String, Depot> depots = new HashMap<String, Depot>();

  /**
   * @param oeffne wird mit dem Depot aufgerufen, dessen Scheibe angeklickt wurde.
   */
  public DepotTorte(Consumer<Depot> oeffne)
  {
    this.oeffne = oeffne;
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    Composite comp = new Composite(parent, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    comp.setLayout(gl);
    comp.setLayoutData(new GridData(GridData.FILL_BOTH));
    Label l = new Label(comp, SWT.NONE);
    l.setText("Verteilung auf die Depots (Klick \u00f6ffnet das Depot)");
    l.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    this.torte.setLegende(true);
    this.torte.setLegendeMitWert(false);
    this.torte.setMaxZeichen(22);
    this.torte.setMindesthoehe(130);
    this.torte.setAuswahlListener(new Consumer<String>()
    {
      public void accept(String schluessel)
      {
        Depot d = depots.get(schluessel);
        if (d != null && oeffne != null)
          oeffne.accept(d);
      }
    });
    this.torte.paint(comp);
  }

  /**
   * Setzt die Zeilen der Uebersicht und zeichnet neu. Muss im Oberflaechen-Thread laufen.
   * @param zeilen die Zeilen, eine je Depot.
   */
  public void setze(List<Uebersicht.Zeile> zeilen)
  {
    this.depots.clear();
    List<TortePart.Stueck> stuecke = new ArrayList<TortePart.Stueck>();
    String waehrung = "";
    for (Uebersicht.Zeile z : zeilen)
    {
      BigDecimal wert = z.getWert();
      if (!z.isInSumme() || wert == null || wert.signum() <= 0)
        continue;
      String schluessel = String.valueOf(z.getDepot().getId());
      this.depots.put(schluessel, z.getDepot());
      stuecke.add(new TortePart.Stueck(z.getName(), schluessel, wert));
      if (z.getWaehrung() != null)
        waehrung = z.getWaehrung();
    }
    this.torte.setzeStuecke(stuecke, waehrung);
  }
}

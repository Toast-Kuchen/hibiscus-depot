package hibiscus.depot.gui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.TabFolder;

import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.logging.Logger;

/**
 * Die Seite "Importe": ein Reiter je Quelle, aus der das Plugin Daten liest. Bisher gibt es hier den Reiter fuer die monatlichen
 * PDF-Kontoauszuege der easybank-Kreditkarte und den Reiter "Konten" (das Offline-Konto je Quelle, auf Knopfdruck angelegt); weitere Quellen (Trade Republic, Bitpanda, Interactive Brokers, spaeter Openbank
 * und ING) kommen als eigene Reiter dazu. Das Plugin liest nur Dateien, Zugangsdaten braucht es hier nie.
 */
public class ImportView extends AbstractView
{
  /**
   * @see de.willuhn.jameica.gui.AbstractView#bind()
   */
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Importe");

    Container c = new SimpleContainer(getParent());
    c.addText("Hier stehen die Importe, ein Reiter je Quelle. Trade Republic, Bitpanda und Interactive Brokers importierst du noch "
        + "im jeweiligen Depot (Reiter Import oder Zugang); sie ziehen sp\u00e4ter hierher.", true);

    TabFolder folder = new TabFolder(getParent(), SWT.NONE);
    folder.setLayoutData(new GridData(GridData.FILL_BOTH));

    TabGroup easybank = new TabGroup(folder, "easyBank (PDF)", true);
    easybank.addText("Hier liest das Plugin die monatlichen PDF-Kontoausz\u00fcge der easybank-Kreditkarte, rechnet die Summen nach und zeigt alle Buchungen. "
        + "Es liest nur die Dateien, braucht keine Zugangsdaten und schickt nichts ins Netz.", true);
    try
    {
      new EasybankPanel(easybank.getComposite());
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to show easybank import", e);
      easybank.addText("Der Reiter konnte nicht erstellt werden: " + e.getMessage(), true);
    }

    TabGroup konten = new TabGroup(folder, "Konten", true);
    try
    {
      new KontenPanel(konten.getComposite());
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to show accounts tab", e);
      konten.addText("Der Reiter konnte nicht erstellt werden: " + e.getMessage(), true);
    }
  }
}

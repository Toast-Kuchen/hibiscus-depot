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
 * PDF-Kontoauszuege der easybank-Kreditkarte, den Reiter "Konten" (das Konto je Quelle, ein leeres Offline-Konto auf Knopfdruck angelegt) und
 * zwei Platzhalter fuer Openbank und ING; weitere Quellen (Trade Republic, Bitpanda, Interactive Brokers) kommen als eigene Reiter dazu. Das Plugin liest nur Dateien, Zugangsdaten braucht es hier nie.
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

    TabGroup openbank = new TabGroup(folder, "Openbank", true);
    openbank.addText("Platzhalter: Der Import f\u00fcr Openbank ist noch nicht gebaut. Ob es in Hibiscus schon ein Konto daf\u00fcr gibt, zeigt der Reiter "
        + "\"Konten\"; dort l\u00e4sst sich bei Bedarf ein leeres Konto anlegen.", true);

    TabGroup ing = new TabGroup(folder, "ING", true);
    ing.addText("Platzhalter: Der Import f\u00fcr ING ist noch nicht gebaut. Ob es in Hibiscus schon ein Konto daf\u00fcr gibt, zeigt der Reiter "
        + "\"Konten\"; dort l\u00e4sst sich bei Bedarf ein leeres Konto anlegen.", true);
  }
}

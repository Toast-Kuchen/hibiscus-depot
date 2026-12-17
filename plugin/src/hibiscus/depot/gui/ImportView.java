package hibiscus.depot.gui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;

import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.konto.AusgeblendeteQuellen;
import hibiscus.depot.konto.Quelle;
import hibiscus.depot.model.Depot;
import hibiscus.depot.store.DepotSpeicher;
import hibiscus.depot.store.HibiscusSql;

/**
 * Die Seite "Importe": ein Reiter je Quelle, aus der das Plugin Daten liest. Es gibt Reiter fuer Interactive Brokers (Abruf per Flex Web
 * Service), Trade Republic (CSV-Datei), die monatlichen PDF-Kontoauszuege der easybank-Kreditkarte, zwei Platzhalter fuer Openbank und ING
 * und, ganz vorn, den Reiter "Konten" (das Konto je Quelle, ein leeres Offline-Konto auf Knopfdruck angelegt). Bitpanda importierst du noch
 * im Depot. Die Reiter von Interactive Brokers und Trade Republic sind dieselben Bausteine wie die Reiter Zugang und Import auf der
 * Depotseite (FlexPanel, CsvPanel); beide Seiten schreiben in dieselben Tabellen. Das Plugin liest nur Dateien, Zugangsdaten braucht es
 * hier nie (das IBKR-Token liegt verschluesselt im Jameica-Wallet).
 */
public class ImportView extends AbstractView
{
  private volatile boolean closed = false;
  private DepotSpeicher speicher = null;
  private String speicherFehler = null;

  /**
   * @see de.willuhn.jameica.gui.AbstractView#bind()
   */
  public void bind() throws Exception
  {
    this.closed = false;
    GUI.getView().setTitle("Importe");

    this.speicher = new DepotSpeicher(new HibiscusSql());
    this.speicherFehler = null;
    try
    {
      this.speicher.anlegen();
      // Wie auf der Depotseite: die Platzhalter-Depots (Interactive Brokers, Trade Republic, Bitpanda) einmalig anlegen, falls es sie noch nicht gibt.
      int bisher = Einstellungen.platzhalterVersion();
      if (bisher < DepotSpeicher.PLATZHALTER_VERSION)
      {
        this.speicher.platzhalterNachruesten(bisher);
        Einstellungen.setPlatzhalterVersion(DepotSpeicher.PLATZHALTER_VERSION);
      }
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to prepare tables", e);
      this.speicherFehler = e.getMessage();
    }

    // Ausgeblendete Quellen (Reiter "Konten": "Quelle ausblenden") erscheinen hier nirgends: weder ihr Reiter noch ihr Depot.
    final AusgeblendeteQuellen ausgeblendet = Einstellungen.ausgeblendeteQuellen();
    this.speicher.setAusgeblendet(ausgeblendet.depotNummern());

    Container c = new SimpleContainer(getParent());
    c.addText("Hier stehen die Importe, ein Reiter je Quelle. Interactive Brokers, Trade Republic und Bitpanda importierst du hier; "
        + "Positionen, Verteilung und Kurse siehst du danach auf der Depotseite (dort gibt es die Reiter Zugang und Import weiterhin, beide schreiben in dieselben Tabellen).", true);

    final TabFolder folder = new TabFolder(getParent(), SWT.NONE);
    folder.setLayoutData(new GridData(GridData.FILL_BOTH));
    // Die Tabellen von Jameica bestimmen die Spaltenbreiten nur bei noch leerer Tabelle: beim Wechsel des Reiters auf den Inhalt anpassen.
    folder.addListener(SWT.Selection, new Listener()
    {
      public void handleEvent(Event event)
      {
        TabItem[] sel = folder.getSelection();
        if (sel.length > 0)
          Tabellen.spaltenAnpassen(sel[0].getControl());
      }
    });

    // Der Reiter "Konten" steht ganz vorn (Martim, 16.12.2026); die Reihenfolge der Reiter ist die Reihenfolge ihrer Erzeugung.
    TabGroup konten = new TabGroup(folder, "Konten", true);
    try
    {
      new KontenPanel(konten.getComposite(), this.speicherFehler == null ? this.speicher : null, ausgeblendet, new Runnable()
      {
        public void run()
        {
          // Die Reiter ergeben sich beim Aufbau der Seite: neu aufbauen, damit ausgeblendete verschwinden und eingeblendete wiederkommen.
          GUI.startView(ImportView.class.getName(), null);
        }
      });
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to show accounts tab", e);
      konten.addText("Der Reiter konnte nicht erstellt werden: " + e.getMessage(), true);
    }

    if (!ausgeblendet.istAusgeblendet(Quelle.INTERACTIVE_BROKERS))
      depotReiter(folder, Depot.ID_IBKR, "Interactive Brokers", true);
    if (!ausgeblendet.istAusgeblendet(Quelle.TRADE_REPUBLIC))
      depotReiter(folder, Depot.ID_TRADE_REPUBLIC, "Trade Republic", false);
    if (!ausgeblendet.istAusgeblendet(Quelle.BITPANDA))
      depotReiter(folder, Depot.ID_BITPANDA, "Bitpanda", false);

    if (!ausgeblendet.istAusgeblendet(Quelle.EASYBANK))
      easybankReiter(folder);
    if (!ausgeblendet.istAusgeblendet(Quelle.OPENBANK))
      platzhalterReiter(folder, "Openbank");
    if (!ausgeblendet.istAusgeblendet(Quelle.ING))
      platzhalterReiter(folder, "ING");

    TabGroup salden = new TabGroup(folder, "Salden in Hibiscus", true);
    try
    {
      new SpiegelPanel(salden.getComposite(), this.speicher, this.speicherFehler);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to show balances tab", e);
      salden.addText("Der Reiter konnte nicht erstellt werden: " + e.getMessage(), true);
    }

    // Der erste Reiter ist schon sichtbar, ohne dass ein Wechsel stattfindet.
    Tabellen.spaltenAnpassen(folder);
  }

  /**
   * Baut den Reiter fuer die easybank-Kreditkarte (PDF-Kontoauszuege).
   * @param folder die Karteikarten.
   */
  private void easybankReiter(TabFolder folder)
  {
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
  }

  /**
   * Baut den Reiter einer Bank, deren Import noch nicht gebaut ist (Openbank, ING).
   * @param folder die Karteikarten.
   * @param name der Name der Bank, zugleich die Beschriftung des Reiters.
   */
  private void platzhalterReiter(TabFolder folder, String name)
  {
    TabGroup tab = new TabGroup(folder, name, true);
    tab.addText("Platzhalter: Der Import f\u00fcr " + name + " ist noch nicht gebaut. Ob es in Hibiscus schon ein Konto daf\u00fcr gibt, zeigt der Reiter "
        + "\"Konten\"; dort l\u00e4sst sich bei Bedarf ein leeres Konto anlegen.", true);
  }

  /**
   * @see de.willuhn.jameica.gui.AbstractView#unbind()
   */
  public void unbind() throws ApplicationException
  {
    this.closed = true;
  }

  /**
   * Baut den Reiter fuer ein Depot, das nicht ueber Hibiscus abgerufen wird: Interactive Brokers (Zugang und Abruf) oder Trade Republic
   * und Bitpanda (CSV-Datei). Der Inhalt ist der gleiche wie auf der Depotseite; ueber der Anleitung steht eine Statuszeile.
   * @param folder die Karteikarten.
   * @param depotId die Nummer des Depots.
   * @param titel die Beschriftung des Reiters.
   * @param flex true bei Interactive Brokers (Abruf), false bei der CSV-Datei.
   */
  private void depotReiter(TabFolder folder, int depotId, String titel, boolean flex)
  {
    TabGroup tab = new TabGroup(folder, titel, true);
    try
    {
      Depot depot = null;
      if (this.speicher != null && this.speicherFehler == null)
      {
        for (Depot d : this.speicher.depots())
        {
          if (d.getId() == depotId)
          {
            depot = d;
            break;
          }
        }
      }
      if (depot == null)
      {
        tab.addText(this.speicherFehler != null
            ? "Der Speicher ist nicht verf\u00fcgbar, ein Import w\u00fcrde nichts speichern: " + this.speicherFehler
            : "Das Depot \"" + titel + "\" steht nicht mehr in der Liste der Depots, deshalb gibt es hier keinen Import.", true);
        return;
      }

      final StatusInput status = new StatusInput("");
      tab.addLabelPair("Status", status);
      FlexPanel.Anzeige anzeige = new FlexPanel.Anzeige()
      {
        public void status(String text)
        {
          if (closed)
            return;
          try
          {
            status.setValue(text);
          }
          catch (Throwable ignore)
          {
            // Seite ist schon weg.
          }
        }

        public void laeuft(boolean an)
        {
          // Die Knoepfe des Reiters sperren sich selbst.
        }

        public void neuLaden()
        {
          // Hier steht nichts, was neu gelesen werden muesste; die Depotseite liest beim Oeffnen neu.
        }
      };

      if (flex)
      {
        FlexPanel panel = new FlexPanel(this.speicher, anzeige);
        tab.addPart(panel);
        panel.setze(depot);
        if (!panel.eingerichtet())
          anzeige.status("Zuerst Token und Query-ID eintragen (unten steht die Anleitung), dann \"Abrufen und speichern\".");
      }
      else
      {
        CsvPanel panel = new CsvPanel(this.speicher, anzeige);
        tab.addPart(panel);
        panel.setze(depot);
        anzeige.status("Mit \"CSV importieren ...\" liest du die Datei von " + titel + " ein. Positionen und Verteilung stehen danach auf der Depotseite.");
      }
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to show import tab " + titel, e);
      tab.addText("Der Reiter konnte nicht erstellt werden: " + e.getMessage(), true);
    }
  }
}

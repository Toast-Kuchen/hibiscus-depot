package hibiscus.depot.gui;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.util.Date;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.FileDialog;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.Part;
import de.willuhn.jameica.gui.parts.Button;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.io.CsvErgebnis;
import hibiscus.depot.io.CsvImport;
import hibiscus.depot.model.CsvQuelle;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Position;
import hibiscus.depot.store.DepotSpeicher;
import hibiscus.depot.store.StandInfo;

/**
 * Der Reiter "Import" des Depots, das aus einer CSV-Datei der Bank befuellt wird (Trade Republic, Bitpanda): Anleitung, Import der Datei
 * und "Neu bewerten". Positionen, Verteilung, Gespeicherte Staende und Kurse zeigen die gemeinsamen Reiter der Depotseite.
 * Die Datei wird nur auf diesem Rechner gelesen; ins Netz geht nichts. Mehrfach importieren ist unschaedlich: Zeilen, die schon
 * gespeichert sind, werden uebersprungen.
 */
public class CsvPanel implements Part
{
  /** Die Hilfezeile des Knopfes zum CSV-Import (auch auf der Depotseite benutzt). */
  static final String HILFE_IMPORT = "Liest die CSV-Datei, die du aus der App oder dem Online-Konto geholt hast, nur auf diesem Rechner. Schon gespeicherte Zeilen werden nicht doppelt angelegt, eine \u00fcberlappende Datei ist unsch\u00e4dlich.";

  private final static String HILFE_TRADE_REPUBLIC = "So kommen deine Daten hierher: Trade Republic bietet keinen Abruf f\u00fcr Programme an. Du exportierst deine Transaktionen als CSV-Datei "
      + "aus der App oder dem Web-Konto von Trade Republic (die Men\u00fcnamen k\u00f6nnen je nach Version abweichen) und w\u00e4hlst die Datei hier mit "
      + "\u201eCSV importieren ...\u201c. Beim ersten Mal am besten den ganzen Zeitraum seit Er\u00f6ffnung des Kontos exportieren; sp\u00e4ter gen\u00fcgt der Zeitraum seit dem letzten Import, "
      + "Zeilen, die schon da sind, werden \u00fcbersprungen.\n"
      + "\n"
      + "Was das Plugin daraus macht: Der Export ist eine Liste von Buchungen, keine Aufstellung des Bestands. Das Plugin rechnet den Bestand je Papier und das Bargeld "
      + "des Verrechnungskontos aus allen importierten Zeilen aus (Eins\u00e4tze, K\u00e4ufe, Dividenden, Zinsen, Steuern, Geb\u00fchren). "
      + "Fehlen Buchungen aus der Zeit vor der ersten Datei, stimmt der Bestand nicht; dann meldet das Plugin, wenn etwas negativ w\u00fcrde. "
      + "Die Kurse stammen aus den Kauf- und Einlieferungszeilen des Exports, solange nichts Neueres da ist; neuere Kurse holst du im Reiter Kurse "
      + "(Kryptow\u00e4hrungen als K\u00fcrzel-EUR, zum Beispiel AAA-EUR, bei Yahoo). Danach wertet \u201eNeu bewerten\u201c den Bestand mit den neuesten Kursen neu aus.\n"
      + "\n"
      + "Gespeichert wird nur, was f\u00fcr Bestand und Bargeld n\u00f6tig ist: Datum, Art, Papier, St\u00fcckzahl, Kurs, Betrag, Geb\u00fchr, Steuer und die Transaktionskennung. "
      + "Namen und IBAN von Gegenparteien (zum Beispiel bei Einzahlungen) werden nicht gespeichert. Das Plugin legt keine Ums\u00e4tze in Hibiscus an und verbindet sich nicht mit Trade Republic. "
      + "Einzelheiten und was nicht gepr\u00fcft ist: docs/TRADE-REPUBLIC.md im Projekt des Plugins.";

  private final static String HILFE_BITPANDA = "So kommen deine Daten hierher: Das Plugin ruft Bitpanda nicht ab, es liest nur eine Datei. Du l\u00e4dst den Bericht \u201eTrades\u201c als CSV-Datei "
      + "aus deinem Bitpanda-Konto herunter (die Men\u00fcnamen k\u00f6nnen je nach Version abweichen) und w\u00e4hlst die Datei hier mit "
      + "\u201eCSV importieren ...\u201c. Beim ersten Mal am besten den ganzen Zeitraum seit Er\u00f6ffnung des Kontos; sp\u00e4ter gen\u00fcgt der Zeitraum seit dem letzten Import, "
      + "Zeilen, die schon da sind, werden \u00fcbersprungen.\n"
      + "\n"
      + "Was das Plugin daraus macht: Der Bericht ist eine Liste von Buchungen, keine Aufstellung des Bestands. Das Plugin rechnet den Bestand je Krypto-Wert und das Guthaben "
      + "aus allen importierten Zeilen aus (Einzahlungen, K\u00e4ufe, Belohnungen). Der Betrag eines Kaufs enth\u00e4lt die Geb\u00fchr und ist der Einstand; bei Belohnungen "
      + "(zum Beispiel Staking) z\u00e4hlt ihr Euro-Wert beim Zufluss als Einstand. Umbuchungen zwischen Konto und Staking \u00e4ndern den Bestand nicht. "
      + "Fehlen Buchungen aus der Zeit vor der ersten Datei, stimmt der Bestand nicht; dann meldet das Plugin, wenn etwas negativ w\u00fcrde. "
      + "Die Kurse stammen aus den Kaufzeilen des Berichts, solange nichts Neueres da ist; neuere Kurse holst du im Reiter Kurse "
      + "(Krypto-Werte als K\u00dcRZEL-EUR, zum Beispiel AAA-EUR, bei Yahoo). Danach wertet \u201eNeu bewerten\u201c den Bestand mit den neuesten Kursen neu aus. "
      + "Dieselbe M\u00fcnze bei Bitpanda und bei Trade Republic l\u00e4uft in \u201eWertpapiere aller Depots\u201c als ein Papier zusammen.\n"
      + "\n"
      + "Gespeichert wird nur, was f\u00fcr Bestand und Guthaben n\u00f6tig ist: Datum, Art, Krypto-Wert, Menge, Kurs, Betrag und die Transaktionskennung. "
      + "Das Plugin legt keine Ums\u00e4tze in Hibiscus an und verbindet sich nicht mit Bitpanda. "
      + "Einzelheiten und was nicht gepr\u00fcft ist: docs/BITPANDA.md im Projekt des Plugins.";

  private Composite comp = null;
  private final DepotSpeicher speicher;
  private final FlexPanel.Anzeige anzeige;
  private Depot depot = null;
  private volatile boolean running = false;
  private Button importKnopf = null;
  private Button bewertenKnopf = null;

  /**
   * @param speicher der Speicher, oder null, wenn er nicht verfuegbar ist.
   * @param anzeige die Verbindung zur Depotseite (status, laeuft, neuLaden).
   */
  public CsvPanel(DepotSpeicher speicher, FlexPanel.Anzeige anzeige)
  {
    this.speicher = speicher;
    this.anzeige = anzeige;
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
    this.comp.setLayout(gl);
    this.comp.setLayoutData(new GridData(GridData.FILL_BOTH));
  }

  /** @return true, solange ein Import oder eine Neubewertung laeuft. */
  public boolean laeuft()
  {
    return this.running;
  }

  /**
   * Baut den Reiter fuer das Depot auf. Muss im Oberflaechen-Thread laufen.
   * @param d das Depot, das aus einer CSV-Datei befuellt wird.
   */
  public void setze(Depot d)
  {
    this.depot = d;
    if (this.comp == null || this.comp.isDisposed())
      return;
    for (Control c : this.comp.getChildren())
      c.dispose();

    Container c = new SimpleContainer(this.comp);
    CsvQuelle q = d != null ? CsvQuelle.fuer(d.getId()) : null;
    c.addText(q == CsvQuelle.BITPANDA ? HILFE_BITPANDA : HILFE_TRADE_REPUBLIC, true);

    ButtonArea buttons = new ButtonArea();
    this.importKnopf = new HilfeButton("CSV importieren ...", HILFE_IMPORT, new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        importieren();
      }
    }, null, true, "document-open.png");
    buttons.addButton(this.importKnopf);
    this.bewertenKnopf = new HilfeButton("Neu bewerten",
        "Rechnet das Depot aus den schon gespeicherten Zeilen neu, mit den neuesten gespeicherten Kursen. Liest keine Datei und holt keine Kurse.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        neuBewerten();
      }
    }, null, false, "view-refresh.png");
    buttons.addButton(this.bewertenKnopf);
    c.addButtonArea(buttons);

    if (this.speicher == null && this.anzeige != null)
      this.anzeige.status("Der Speicher ist nicht verf\u00fcgbar, ein Import w\u00fcrde nichts speichern.");
    this.comp.layout(true, true);
  }

  /**
   * Fragt nach der Datei und importiert sie. Muss im Oberflaechen-Thread laufen.
   * @throws ApplicationException wenn gerade etwas laeuft oder kein Speicher da ist.
   */
  public void importieren() throws ApplicationException
  {
    if (this.running)
      throw new ApplicationException("Es l\u00e4uft noch etwas.");
    if (this.speicher == null)
      throw new ApplicationException("Der Speicher ist nicht verf\u00fcgbar, ein Import w\u00fcrde nichts speichern.");
    final Depot ziel = this.depot;
    if (ziel == null)
      return;
    final CsvQuelle quelle = CsvQuelle.fuer(ziel.getId());
    if (quelle == null)
      throw new ApplicationException("Dieses Depot wird nicht aus einer CSV-Datei bef\u00fcllt.");

    FileDialog fd = new FileDialog(GUI.getShell(), SWT.OPEN);
    fd.setText((quelle == CsvQuelle.BITPANDA ? "Bericht Trades von " : "Transaktions-Export von ") + quelle.getName() + " w\u00e4hlen");
    fd.setFilterNames(new String[] {"Transaktionen (csv)", "Alle Dateien"});
    fd.setFilterExtensions(new String[] {"*.csv", "*.*"});
    String path = fd.open();
    if (path == null)
    {
      melde("Abgebrochen.");
      return;
    }
    final File datei = new File(path);
    starte("Import l\u00e4uft ...", new Arbeit()
    {
      public String tue(DepotSpeicher sp) throws Exception
      {
        CsvErgebnis erg = CsvImport.lies(quelle, datei);
        int neu = sp.csvBuchungenSpeichern(ziel.getId(), erg.buchungen);
        DepotSpeicher.CsvLauf lauf = sp.csvNeuBewerten(ziel.getId(), new Date());
        Logger.info("hibiscus.depot: imported " + erg.buchungen.size() + " bookings, " + neu + " new");
        StringBuilder sb = new StringBuilder();
        sb.append(erg.buchungen.size()).append(erg.buchungen.size() == 1 ? " Zeile" : " Zeilen").append(" gelesen, ").append(neu)
            .append(" neu gespeichert, ").append(erg.buchungen.size() - neu).append(" waren schon vorhanden. ");
        sb.append(ergebnis(lauf));
        for (String h : erg.hinweise)
          sb.append(' ').append(h);
        sb.append(SpiegelSchreiber.nachAbruf(sp));
        return sb.toString();
      }
    });
  }

  /**
   * Rechnet das Depot aus den gespeicherten Zeilen neu, mit den neuesten gespeicherten Kursen. Muss im Oberflaechen-Thread laufen.
   * Eine laufende Arbeit wird nicht unterbrochen; dann geschieht nichts.
   * @throws ApplicationException wenn nichts importiert ist oder kein Speicher da ist.
   */
  public void neuBewerten() throws ApplicationException
  {
    if (this.running)
      throw new ApplicationException("Es l\u00e4uft noch etwas.");
    if (this.speicher == null)
      throw new ApplicationException("Der Speicher ist nicht verf\u00fcgbar.");
    final Depot ziel = this.depot;
    if (ziel == null)
      return;
    starte("Bewertung l\u00e4uft ...", new Arbeit()
    {
      public String tue(DepotSpeicher sp) throws Exception
      {
        DepotSpeicher.CsvLauf lauf = sp.csvNeuBewerten(ziel.getId(), new Date());
        if (lauf.buchungen == 0)
          return "Es ist noch nichts importiert. Zuerst \u201eCSV importieren ...\u201c.";
        return "Neu bewertet. " + ergebnis(lauf) + SpiegelSchreiber.nachAbruf(sp);
      }
    });
  }

  /** Was in einem Lauf passiert; wird im Hintergrund-Thread ausgefuehrt. */
  private interface Arbeit
  {
    String tue(DepotSpeicher sp) throws Exception;
  }

  private void starte(String meldung, final Arbeit arbeit)
  {
    this.running = true;
    sperre(true);
    melde(meldung);
    final DepotSpeicher sp = this.speicher;
    Thread th = new Thread(new Runnable()
    {
      public void run()
      {
        String text;
        try
        {
          text = arbeit.tue(sp);
        }
        catch (IOException e)
        {
          Logger.warn("hibiscus.depot: CSV import failed: " + e.getMessage());
          text = "Fehler: " + e.getMessage();
        }
        catch (Exception e)
        {
          Logger.error("hibiscus.depot: CSV import failed", e);
          text = "Das ist fehlgeschlagen: " + e.getMessage();
        }
        fertig(text);
      }
    }, "hibiscus-depot-csv");
    th.setDaemon(true);
    th.start();
  }

  /** Beschreibt den neuesten gespeicherten Stand. */
  static String ergebnis(DepotSpeicher.CsvLauf lauf)
  {
    StringBuilder sb = new StringBuilder();
    List<StandInfo> st = lauf.staende;
    if (st.size() == 0)
    {
      sb.append("Es ist kein Stand entstanden.");
    }
    else
    {
      StandInfo neu = st.get(st.size() - 1);
      int papiere = 0;
      boolean bargeld = false;
      for (hibiscus.depot.model.FlexBericht.Tag t : lauf.bericht.getTage())
      {
        if (t.getPositionen().size() == 0)
          continue;
        papiere = 0;
        bargeld = false;
        for (Position p : t.getPositionen())
        {
          if (CsvQuelle.istBargeld(p.getName()))
            bargeld = true;
          else
            ++papiere;
        }
      }
      sb.append(st.size()).append(st.size() == 1 ? " Tag" : " Tage").append(" gespeichert, zuletzt ")
          .append(new DepotView.TagTextFormatter().format(neu.getTag())).append(" mit Gesamtwert ")
          .append(DepotView.ZahlFormatter.zahl(neu.getSumme() != null ? neu.getSumme() : BigDecimal.ZERO, 2)).append(' ').append(neu.getWaehrung())
          .append(" (").append(papiere).append(papiere == 1 ? " Position" : " Positionen").append(bargeld ? " plus Bargeld" : "").append(").");
    }
    for (String h : lauf.bericht.getHinweise())
      sb.append(' ').append(h);
    return sb.toString();
  }

  private void sperre(boolean an)
  {
    try
    {
      if (this.importKnopf != null)
        this.importKnopf.setEnabled(!an);
      if (this.bewertenKnopf != null)
        this.bewertenKnopf.setEnabled(!an);
    }
    catch (Throwable ignore)
    {
      // Reiter ist schon weg.
    }
    if (this.anzeige != null)
      this.anzeige.laeuft(an);
  }

  private void melde(String text)
  {
    if (this.anzeige != null)
      this.anzeige.status(text);
  }

  private void fertig(final String meldung)
  {
    try
    {
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          running = false;
          sperre(false);
          if (anzeige == null)
            return;
          anzeige.neuLaden();
          anzeige.status(meldung);
        }
      });
    }
    catch (Throwable ignore)
    {
      // Fenster schon weg.
      this.running = false;
    }
  }
}

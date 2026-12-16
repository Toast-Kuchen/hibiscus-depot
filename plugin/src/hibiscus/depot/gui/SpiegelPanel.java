package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.input.CheckboxInput;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.konto.KontoInhalt;
import hibiscus.depot.konto.Quelle;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.SpiegelWerte;
import hibiscus.depot.model.SpiegelZuordnung;
import hibiscus.depot.store.DepotSpeicher;
import hibiscus.depot.store.SpiegelEintrag;
import hibiscus.depot.store.StandInfo;

/**
 * Der Reiter "Salden in Hibiscus" der Seite "Importe": Je Depot (Interactive Brokers, Trade Republic, ...) ein Konto in Hibiscus fuer das Cash
 * und eines fuer den Depotwert waehlen. Das Plugin schreibt dann den Absolutwert als Saldo in diese Konten, nach jedem Abruf oder Import und auf
 * Knopfdruck. Es entstehen keine Buchungen; die Wahrheit mit Verlauf bleibt im Plugin, Hibiscus bekommt nur den Saldo.
 */
public class SpiegelPanel
{
  private static final String KEIN_KONTO = "(kein Konto)";

  private final Composite comp;
  private final DepotSpeicher speicher;
  private final String speicherFehler;
  private final Label meldungen;
  private final GridData meldungenDaten;
  private final TablePart tabelle;
  private final SelectInput cashWahl;
  private final SelectInput depotWahl;
  private final CheckboxInput autoBox;

  private List<KontoInhalt> konten = new ArrayList<KontoInhalt>();
  private List<Depot> depots = new ArrayList<Depot>();
  private List<SpiegelZuordnung> zuordnungen = new ArrayList<SpiegelZuordnung>();
  private Integer gewaehlt = null;
  private String meldung = null;
  private boolean neuAufbau = false;

  /**
   * @param parent das Element, in das der Reiter kommt (Gittermuster mit einer Spalte).
   * @param speicher der Speicher des Plugins, darf null sein.
   * @param speicherFehler warum der Speicher nicht da ist, sonst null.
   */
  public SpiegelPanel(Composite parent, DepotSpeicher speicher, String speicherFehler)
  {
    this.speicher = speicher;
    this.speicherFehler = speicherFehler;
    this.comp = new Composite(parent, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    this.comp.setLayout(gl);
    this.comp.setLayoutData(new GridData(GridData.FILL_BOTH));

    Container text = new SimpleContainer(this.comp);
    text.addText("Hier w\u00e4hlst du f\u00fcr ein Depot ein Konto in Hibiscus f\u00fcr das Cash und eines f\u00fcr den Depotwert. Das Plugin schreibt dann den Betrag "
        + "als Saldo in diese Konten (nur das Feld Saldo, keine Buchungen), damit er in der Kontenliste von Hibiscus steht. Geschrieben wird nur, was sicher ist: "
        + "Euro, Cash vom Rest trennbar, Kurse vollst\u00e4ndig. Die Werte kommen aus dem letzten Abruf oder Import. Cockpit und \"Banken und Depot-Cash\" "
        + "z\u00e4hlen diese Konten nicht noch einmal, die Zahlen dort kommen weiter aus dem Plugin. Depots mit eigenem Depotkonto (comdirect) stehen hier nicht: "
        + "bei ihnen setzt der Abruf den Saldo des Depotkontos selbst. Ein Konto, das schon in der Auswahl steht, aber noch nicht in der Tabelle, ist nur ein Vorschlag nach dem Namen: "
        + "erst \"Zuordnung speichern\" merkt es sich.", true);

    this.meldungen = new Label(this.comp, SWT.WRAP);
    this.meldungenDaten = new GridData(GridData.FILL_HORIZONTAL);
    this.meldungenDaten.widthHint = 400;
    this.meldungen.setLayoutData(this.meldungenDaten);

    this.tabelle = new TablePart(new ArrayList<Object>(), new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        // Nichts: die Zeilen sind nur zur Ansicht, gew\u00e4hlt wird darunter.
      }
    });
    this.tabelle.setSummary(false);
    this.tabelle.addColumn("Depot", "depot");
    this.tabelle.addColumn("Konto f\u00fcr das Cash", "cashKonto");
    this.tabelle.addColumn("Konto f\u00fcr den Depotwert", "depotKonto");
    this.tabelle.addColumn("Cash", "cash", new DepotView.ZahlFormatter(2));
    this.tabelle.addColumn("Depotwert", "depotwert", new DepotView.ZahlFormatter(2));
    this.tabelle.addColumn("Hinweis", "hinweis");
    this.tabelle.addSelectionListener(new Listener()
    {
      public void handleEvent(Event event)
      {
        if (neuAufbau)
          return;
        Object sel = tabelle.getSelection();
        gewaehlt = sel instanceof Zeile ? Integer.valueOf(((Zeile) sel).depot.getId()) : null;
        auswahlStellen();
      }
    });
    Container tab = new SimpleContainer(this.comp, true);
    tab.addPart(this.tabelle);

    Container wahl = new SimpleContainer(this.comp);
    this.cashWahl = new SelectInput(new ArrayList<Object>(), null);
    this.cashWahl.setPleaseChoose(KEIN_KONTO);
    wahl.addLabelPair("Konto f\u00fcr das Cash", this.cashWahl);
    this.depotWahl = new SelectInput(new ArrayList<Object>(), null);
    this.depotWahl.setPleaseChoose(KEIN_KONTO);
    wahl.addLabelPair("Konto f\u00fcr den Depotwert", this.depotWahl);
    this.autoBox = new CheckboxInput(Einstellungen.saldoSetzen());
    this.autoBox.addListener(new Listener()
    {
      public void handleEvent(Event event)
      {
        Einstellungen.setSaldoSetzen(Boolean.TRUE.equals(autoBox.getValue()));
      }
    });
    wahl.addLabelPair("Nach jedem Abruf und Import automatisch eintragen", this.autoBox);
    HilfeButton.setze((org.eclipse.swt.widgets.Control) this.autoBox.getControl(),
        "Ist das Kreuz gesetzt, schreibt das Plugin nach jedem Abruf und Import die Salden in die zugeordneten Konten. Es ist dieselbe Einstellung wie "
            + "auf der Depotseite im Reiter Import; \"Salden jetzt eintragen\" schreibt immer.");

    Container knoepfe = new SimpleContainer(this.comp);
    ButtonArea buttons = new ButtonArea();
    buttons.addButton(new HilfeButton("Zuordnung speichern",
        "Merkt sich f\u00fcr das gew\u00e4hlte Depot die beiden Konten oben. Ein Konto kann nur einen Wert bekommen. \"(kein Konto)\" nimmt die Zuordnung zur\u00fcck; "
            + "der Saldo des Kontos bleibt dann, wie er ist. Es wird noch nichts in die Konten geschrieben.",
        new Action()
        {
          public void handleAction(Object context) throws ApplicationException
          {
            speichern();
          }
        }));
    buttons.addButton(new HilfeButton("Salden jetzt eintragen",
        "Schreibt Cash und Depotwert aus dem letzten Abruf oder Import als Saldo in alle zugeordneten Konten von Hibiscus. Nur das Feld Saldo "
            + "wird gesetzt, es entstehen keine Buchungen. Was nicht sicher ist, wird nicht geschrieben; die Gr\u00fcnde stehen dar\u00fcber.",
        new Action()
        {
          public void handleAction(Object context) throws ApplicationException
          {
            eintragen();
          }
        }));
    buttons.addButton(new HilfeButton("Konten neu lesen",
        "Liest die Konten von Hibiscus und die Werte der Depots neu ein, zum Beispiel nachdem du ein Konto angelegt oder umbenannt hast.",
        new Action()
        {
          public void handleAction(Object context) throws ApplicationException
          {
            meldung = null;
            neuLesen();
          }
        }));
    knoepfe.addButtonArea(buttons);

    neuLesen();
  }

  /** Liest Konten, Depots und Zuordnungen neu und baut die Tabelle auf. */
  private void neuLesen()
  {
    List<String> fehler = new ArrayList<String>();
    if (this.speicher == null || this.speicherFehler != null)
    {
      fehler.add("Der Speicher ist nicht verf\u00fcgbar" + (this.speicherFehler != null ? ": " + this.speicherFehler : "."));
    }
    else
    {
      try
      {
        this.konten = OfflineKontenLeser.lesen();
      }
      catch (Exception e)
      {
        Logger.error("hibiscus.depot: unable to read accounts", e);
        this.konten = new ArrayList<KontoInhalt>();
        fehler.add("Die Konten konnten nicht gelesen werden: " + e.getMessage());
      }
      try
      {
        this.depots = new ArrayList<Depot>();
        for (Depot d : this.speicher.depots())
        {
          if (!d.isFinTS())
            this.depots.add(d);
        }
        this.zuordnungen = this.speicher.spiegel();
      }
      catch (Exception e)
      {
        Logger.error("hibiscus.depot: unable to read depots", e);
        this.depots = new ArrayList<Depot>();
        this.zuordnungen = new ArrayList<SpiegelZuordnung>();
        fehler.add("Die Depots konnten nicht gelesen werden: " + e.getMessage());
      }
    }
    aufbauen(fehler);
  }

  private static void zeile(TablePart t, Object zeile)
  {
    try
    {
      t.addItem(zeile);
    }
    catch (java.rmi.RemoteException e)
    {
      Logger.error("hibiscus.depot: unable to add table row", e);
    }
  }

  private void aufbauen(List<String> fehler)
  {
    this.neuAufbau = true;
    try
    {
      this.tabelle.removeAll();
      Zeile wiederGewaehlt = null;
      Zeile erste = null;
      for (Depot d : this.depots)
      {
        Zeile z = new Zeile(d);
        zeile(this.tabelle, z);
        if (erste == null)
          erste = z;
        if (this.gewaehlt != null && this.gewaehlt.intValue() == d.getId())
          wiederGewaehlt = z;
      }
      Zeile auswahl = wiederGewaehlt != null ? wiederGewaehlt : erste;
      this.gewaehlt = auswahl != null ? Integer.valueOf(auswahl.depot.getId()) : null;
      if (auswahl != null)
      {
        try
        {
          this.tabelle.select(new Object[] {auswahl});
        }
        catch (Exception e)
        {
          Logger.warn("hibiscus.depot: unable to restore selection: " + e);
        }
      }
      auswahlStellen();

      StringBuilder sb = new StringBuilder();
      for (String f : fehler)
      {
        if (sb.length() > 0)
          sb.append('\n');
        sb.append(f);
      }
      if (this.meldung != null && this.meldung.length() > 0)
      {
        if (sb.length() > 0)
          sb.append('\n');
        sb.append(this.meldung);
      }
      this.meldungen.setText(sb.toString());
      this.meldungenDaten.exclude = sb.length() == 0;
      this.meldungen.setVisible(sb.length() > 0);
      this.comp.layout(true, true);
      // Jameica bestimmt die Spaltenbreiten nur bei leerer Tabelle: nach dem Fuellen auf den Inhalt anpassen.
      Tabellen.spaltenAnpassen(this.comp);
    }
    finally
    {
      this.neuAufbau = false;
    }
  }

  /** Stellt die beiden Auswahlfelder nach dem gewaehlten Depot: die gespeicherte Zuordnung, sonst ein eindeutiger Vorschlag nach dem Namen. */
  private void auswahlStellen()
  {
    Depot d = depotMitNummer(this.gewaehlt);
    List<Object> cashListe = new ArrayList<Object>();
    List<Object> depotListe = new ArrayList<Object>();
    for (KontoInhalt k : this.konten)
    {
      if (!k.isOffline())
        continue;
      cashListe.add(new KontoWahl(k));
      depotListe.add(new KontoWahl(k));
    }
    this.cashWahl.setList(cashListe);
    this.depotWahl.setList(depotListe);
    if (d == null)
    {
      this.cashWahl.setPreselected(null);
      this.depotWahl.setPreselected(null);
      return;
    }
    this.cashWahl.setPreselected(vorbelegung(d, SpiegelZuordnung.CASH, cashListe));
    this.depotWahl.setPreselected(vorbelegung(d, SpiegelZuordnung.DEPOT, depotListe));
  }

  /** @return das Konto, das schon zugeordnet ist, sonst das einzige zum Namen passende (Vorschlag, noch nicht gespeichert), sonst null. */
  private Object vorbelegung(Depot d, String art, List<Object> liste)
  {
    for (SpiegelZuordnung z : this.zuordnungen)
    {
      if (z.getDepotId() == d.getId() && z.getArt().equals(art))
      {
        for (Object o : liste)
        {
          if (((KontoWahl) o).k.getId().equals(String.valueOf(z.getKontoId())))
            return o;
        }
        return null;
      }
    }
    Quelle q = Quelle.fuerDepot(d.getId());
    // Bitpanda ist zu den Akten gelegt: kein Vorschlag, damit nichts versehentlich gemerkt wird.
    if (q == null || q == Quelle.BITPANDA)
      return null;
    List<KontoInhalt> offline = new ArrayList<KontoInhalt>();
    for (KontoInhalt k : this.konten)
    {
      if (k.isOffline() && !vergeben(k.getId()))
        offline.add(k);
    }
    List<KontoInhalt> treffer = q.kandidaten(offline, SpiegelZuordnung.DEPOT.equals(art));
    if (treffer.size() != 1)
      return null;
    for (Object o : liste)
    {
      if (((KontoWahl) o).k.getId().equals(treffer.get(0).getId()))
        return o;
    }
    return null;
  }

  private boolean vergeben(String kontoId)
  {
    for (SpiegelZuordnung z : this.zuordnungen)
    {
      if (String.valueOf(z.getKontoId()).equals(kontoId))
        return true;
    }
    return false;
  }

  private Depot depotMitNummer(Integer nummer)
  {
    if (nummer == null)
      return null;
    for (Depot d : this.depots)
    {
      if (d.getId() == nummer.intValue())
        return d;
    }
    return null;
  }

  private void speichern() throws ApplicationException
  {
    Depot d = depotMitNummer(this.gewaehlt);
    if (d == null)
      throw new ApplicationException("W\u00e4hle zuerst in der Tabelle das Depot.");
    if (this.speicher == null)
      throw new ApplicationException("Der Speicher ist nicht verf\u00fcgbar.");
    KontoWahl cash = (KontoWahl) this.cashWahl.getValue();
    KontoWahl depot = (KontoWahl) this.depotWahl.getValue();
    if (cash != null && depot != null && cash.k.getId().equals(depot.k.getId()))
      throw new ApplicationException("Cash und Depotwert brauchen zwei verschiedene Konten.");
    try
    {
      zuordnen(d, SpiegelZuordnung.CASH, cash);
      zuordnen(d, SpiegelZuordnung.DEPOT, depot);
    }
    catch (ApplicationException e)
    {
      throw e;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to save account assignment", e);
      throw new ApplicationException("Die Zuordnung konnte nicht gespeichert werden: " + e.getMessage());
    }
    this.meldung = "Gespeichert f\u00fcr " + d.getName() + ". Mit \"Salden jetzt eintragen\" werden die Werte in die Konten geschrieben.";
    GUI.getStatusBar().setSuccessText(this.meldung);
    neuLesen();
  }

  private void zuordnen(Depot d, String art, KontoWahl wahl) throws Exception
  {
    if (wahl == null)
      this.speicher.spiegelEntfernen(d.getId(), art);
    else
      this.speicher.spiegelSetzen(d.getId(), art, Integer.parseInt(wahl.k.getId()));
  }

  private void eintragen() throws ApplicationException
  {
    if (this.speicher == null)
      throw new ApplicationException("Der Speicher ist nicht verf\u00fcgbar.");
    try
    {
      if (this.speicher.spiegel().isEmpty())
        throw new ApplicationException("Es ist noch kein Konto zugeordnet. W\u00e4hle ein Depot, die Konten und dr\u00fccke \"Zuordnung speichern\".");
      SpiegelEintrag.Ergebnis erg = SpiegelSchreiber.eintragen(this.speicher);
      this.meldung = erg.text();
      GUI.getStatusBar().setSuccessText(erg.kurz());
    }
    catch (ApplicationException e)
    {
      throw e;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to write account balances", e);
      throw new ApplicationException("Die Salden konnten nicht eingetragen werden: " + e.getMessage());
    }
    neuLesen();
  }

  /** Ein Konto in der Auswahl; angezeigt wird die Bezeichnung mit der Kontoart. */
  private static final class KontoWahl
  {
    final KontoInhalt k;

    KontoWahl(KontoInhalt k)
    {
      this.k = k;
    }

    @Override
    public String toString()
    {
      String art = this.k.getArt();
      return String.valueOf(this.k.getName()) + (art != null && art.length() > 0 ? " (" + art + ")" : "");
    }

    @Override
    public boolean equals(Object o)
    {
      return o instanceof KontoWahl && ((KontoWahl) o).k.getId().equals(this.k.getId());
    }

    @Override
    public int hashCode()
    {
      return this.k.getId().hashCode();
    }
  }

  /** Eine Zeile der Tabelle: ein Depot mit seinen zwei Konten und den Werten, die geschrieben w\u00fcrden. */
  public class Zeile
  {
    final Depot depot;
    private final SpiegelWerte werte;
    private final String cashKonto;
    private final String depotKonto;
    private final boolean cashZugeordnet;
    private final boolean depotZugeordnet;

    Zeile(Depot depot)
    {
      this.depot = depot;
      SpiegelWerte w = SpiegelWerte.berechne(false, null, null, null, 0);
      try
      {
        StandInfo st = SpiegelPanel.this.speicher.neuesterAbruf(depot.getId());
        if (st != null)
          w = SpiegelWerte.berechne(true, st.getWaehrung(), st.getSumme(), st.getBargeld(), st.getOhneKurs());
      }
      catch (Exception e)
      {
        Logger.error("hibiscus.depot: unable to read latest state", e);
      }
      this.werte = w;
      this.cashKonto = kontoName(depot.getId(), SpiegelZuordnung.CASH);
      this.depotKonto = kontoName(depot.getId(), SpiegelZuordnung.DEPOT);
      this.cashZugeordnet = this.cashKonto.length() > 0;
      this.depotZugeordnet = this.depotKonto.length() > 0;
    }

    public String getDepot()
    {
      return this.depot.getName();
    }

    public String getCashKonto()
    {
      return this.cashKonto;
    }

    public String getDepotKonto()
    {
      return this.depotKonto;
    }

    public BigDecimal getCash()
    {
      return this.werte.getCash();
    }

    public BigDecimal getDepotwert()
    {
      return this.werte.getDepot();
    }

    public String getHinweis()
    {
      if (!this.cashZugeordnet && !this.depotZugeordnet)
        return "Noch kein Konto zugeordnet.";
      StringBuilder sb = new StringBuilder();
      if (this.cashZugeordnet && this.werte.getCashHinweis() != null)
        sb.append("Cash: ").append(this.werte.getCashHinweis());
      if (this.depotZugeordnet && this.werte.getDepotHinweis() != null && !this.werte.getDepotHinweis().equals(this.werte.getCashHinweis()))
      {
        if (sb.length() > 0)
          sb.append(' ');
        sb.append("Depotwert: ").append(this.werte.getDepotHinweis());
      }
      return sb.toString();
    }
  }

  /** @return die Bezeichnung des zugeordneten Kontos, "(fehlt in Hibiscus)" wenn es das Konto nicht mehr gibt, sonst leer. */
  private String kontoName(int depotId, String art)
  {
    for (SpiegelZuordnung z : this.zuordnungen)
    {
      if (z.getDepotId() == depotId && z.getArt().equals(art))
      {
        for (KontoInhalt k : this.konten)
        {
          if (k.getId().equals(String.valueOf(z.getKontoId())))
            return String.valueOf(k.getName());
        }
        return "(fehlt in Hibiscus)";
      }
    }
    return "";
  }
}

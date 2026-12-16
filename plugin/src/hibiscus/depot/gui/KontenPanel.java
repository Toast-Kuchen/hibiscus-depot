package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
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
import de.willuhn.jameica.gui.dialogs.YesNoDialog;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.konto.KontoInhalt;
import hibiscus.depot.konto.Quelle;
import hibiscus.depot.konto.QuellenBefund;
import hibiscus.depot.model.SpiegelZuordnung;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Der Reiter "Konten" der Seite "Importe": je Quelle (easyBank, Trade Republic, Bitpanda, Interactive Brokers, Openbank, ING) das Konto in
 * Hibiscus, falls es eines gibt, mit Saldo und Zahl der Umsaetze. Fehlt das Konto eines Brokers, legt der Knopf "Konto anlegen" ein
 * leeres Konto an (nach Rueckfrage). Es werden keine Buchungen geschrieben und nichts aus Hibiscus veraendert ausser dem neuen Konto.
 */
public class KontenPanel
{
  private final Composite comp;
  private final Label meldungen;
  private final GridData meldungenDaten;
  private final TablePart tabelle;
  private final HilfeButton anlegenKnopf;

  private final DepotSpeicher speicher;
  private List<KontoInhalt> konten = new ArrayList<KontoInhalt>();
  private List<SpiegelZuordnung> zuordnungen = new ArrayList<SpiegelZuordnung>();
  private String kontenFehler = null;
  private String letzteMeldung = null;
  private Quelle gewaehlt = null;
  private boolean neuAufbau = false;

  /**
   * @param parent das Element, in das der Reiter kommt (Gittermuster mit einer Spalte).
   * @param speicher der Speicher des Plugins; daraus kommt die Zuordnung der Salden (darf null sein, dann gilt nur der Name).
   */
  public KontenPanel(Composite parent, DepotSpeicher speicher)
  {
    this.speicher = speicher;
    this.comp = new Composite(parent, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    this.comp.setLayout(gl);
    this.comp.setLayoutData(new GridData(GridData.FILL_BOTH));

    Container text = new SimpleContainer(this.comp);
    text.addText("Hier steht je Quelle das Konto in Hibiscus, falls es eines gibt (Offline- oder Online-Konto). Fehlt das Konto einer Quelle au\u00dfer easyBank, legt \"Konto anlegen\" "
        + "ein leeres Offline-Konto an (Girokonto ohne IBAN; Kontoinhaber, Bezeichnung und Nummern kannst du danach in Hibiscus \u00e4ndern). "
        + "Es werden keine Buchungen eingetragen.", true);

    this.meldungen = new Label(this.comp, SWT.WRAP);
    this.meldungenDaten = new GridData(GridData.FILL_HORIZONTAL);
    this.meldungenDaten.widthHint = 400;
    this.meldungen.setLayoutData(this.meldungenDaten);

    Container knoepfe = new SimpleContainer(this.comp);
    ButtonArea buttons = new ButtonArea();
    this.anlegenKnopf = new HilfeButton("Konto anlegen",
        "Legt f\u00fcr die gew\u00e4hlte Zeile in Hibiscus ein leeres Offline-Konto an (Girokonto ohne IBAN, mit Platzhalter-Bankleitzahl und freier Kontonummer). "
            + "Aktiv nur, wenn die Zeile ein Broker ist und kein passendes Konto gefunden wurde; vorher wird gefragt.",
        new Action()
        {
          public void handleAction(Object context) throws ApplicationException
          {
            anlegen();
          }
        });
    buttons.addButton(this.anlegenKnopf);
    buttons.addButton(new HilfeButton("Konten neu lesen",
        "Liest die Offline-Konten von Hibiscus und ihre Salden neu ein, zum Beispiel nachdem du ein Konto angelegt, umbenannt oder gel\u00f6scht hast.",
        new Action()
        {
          public void handleAction(Object context) throws ApplicationException
          {
            neuLesen();
          }
        }));
    knoepfe.addButtonArea(buttons);

    this.tabelle = new TablePart(new ArrayList<Object>(), new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        // Nichts: die Zeilen sind nur zur Ansicht.
      }
    });
    this.tabelle.setSummary(false);
    this.tabelle.addColumn("Quelle", "quelle");
    this.tabelle.addColumn("Konto in Hibiscus", "konto");
    this.tabelle.addColumn("Saldo", "saldo", new DepotView.ZahlFormatter(2));
    this.tabelle.addColumn("Ums\u00e4tze", "anzahl");
    this.tabelle.addColumn("Letzter Umsatz", "letzter", new DatumTagFormatter());
    this.tabelle.addColumn("Urteil", "urteil");
    this.tabelle.addSelectionListener(new Listener()
    {
      public void handleEvent(Event event)
      {
        if (neuAufbau)
          return;
        Object sel = tabelle.getSelection();
        gewaehlt = sel instanceof QuellenZeile ? ((QuellenZeile) sel).b.getQuelle() : null;
        knopfStellen();
      }
    });
    Container tab = new SimpleContainer(this.comp, true);
    tab.addPart(this.tabelle);

    kontenLesen();
    aufbauen();
  }

  private void kontenLesen()
  {
    this.kontenFehler = null;
    try
    {
      this.konten = OfflineKontenLeser.lesenAlle();
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read accounts", e);
      this.konten = new ArrayList<KontoInhalt>();
      this.kontenFehler = "Die Konten konnten nicht gelesen werden: " + e.getMessage();
    }
    zuordnungLesen();
  }

  /** Liest die Zuordnung der Salden neu; kann sie nicht gelesen werden, zaehlt nur der Name des Kontos. */
  private void zuordnungLesen()
  {
    this.zuordnungen = new ArrayList<SpiegelZuordnung>();
    if (this.speicher == null)
      return;
    try
    {
      this.zuordnungen = this.speicher.spiegel();
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to read balance mapping for accounts tab: " + e);
    }
  }

  private void neuLesen()
  {
    this.letzteMeldung = null;
    kontenLesen();
    aufbauen();
  }

  private QuellenBefund befund(Quelle q)
  {
    return new QuellenBefund(q, this.konten, this.zuordnungen);
  }

  private void anlegen() throws ApplicationException
  {
    if (this.gewaehlt == null)
      throw new ApplicationException("W\u00e4hle zuerst in der Tabelle die Quelle, f\u00fcr die ein Konto angelegt werden soll.");
    QuellenBefund b = befund(this.gewaehlt);
    if (!b.isAnlegenMoeglich())
      throw new ApplicationException("F\u00fcr diese Zeile wird hier kein Konto angelegt (es gibt schon eines oder die Quelle wird anderswo angelegt).");
    Quelle q = this.gewaehlt;
    try
    {
      YesNoDialog d = new YesNoDialog(YesNoDialog.POSITION_CENTER);
      d.setTitle("Konto anlegen");
      d.setText("In Hibiscus wird ein leeres Offline-Konto \"" + q.getBezeichnung() + "\" angelegt (Girokonto ohne IBAN, Platzhalter-Bankleitzahl, "
          + "freie Kontonummer). Es werden keine Buchungen eingetragen. Soll das Konto angelegt werden?");
      Boolean ja = (Boolean) d.open();
      if (ja == null || !ja.booleanValue())
        return;
      KontoAnleger.anlegen(q);
      this.letzteMeldung = "Das Konto \"" + q.getBezeichnung() + "\" wurde angelegt.";
      GUI.getStatusBar().setSuccessText(this.letzteMeldung);
    }
    catch (ApplicationException e)
    {
      throw e;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to create offline account", e);
      throw new ApplicationException("Das Konto konnte nicht angelegt werden: " + e.getMessage());
    }
    kontenLesen();
    aufbauen();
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

  /** Stellt den Knopf nach der gewaehlten Zeile. */
  private void knopfStellen()
  {
    this.anlegenKnopf.setEnabled(this.gewaehlt != null && befund(this.gewaehlt).isAnlegenMoeglich());
  }

  private void aufbauen()
  {
    this.neuAufbau = true;
    try
    {
      List<String> text = new ArrayList<String>();
      if (this.kontenFehler != null)
        text.add(this.kontenFehler);
      if (this.letzteMeldung != null)
        text.add(this.letzteMeldung);

      this.tabelle.removeAll();
      QuellenZeile erstesFehlendes = null;
      QuellenZeile wiederGewaehlt = null;
      for (QuellenBefund b : QuellenBefund.alle(this.konten, this.zuordnungen))
      {
        QuellenZeile z = new QuellenZeile(b);
        zeile(this.tabelle, z);
        if (erstesFehlendes == null && b.isAnlegenMoeglich())
          erstesFehlendes = z;
        if (b.getQuelle() == this.gewaehlt)
          wiederGewaehlt = z;
      }
      QuellenZeile auswahl = wiederGewaehlt != null ? wiederGewaehlt : erstesFehlendes;
      this.gewaehlt = auswahl != null ? auswahl.b.getQuelle() : null;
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
      knopfStellen();

      StringBuilder sb = new StringBuilder();
      for (String z : text)
      {
        if (sb.length() > 0)
          sb.append('\n');
        sb.append(z);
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

  private static Date datum(LocalDate d)
  {
    return d != null ? java.sql.Date.valueOf(d) : null;
  }

  /** Eine Zeile der Tabelle: eine Quelle mit ihrem Konto (oder ohne). */
  public static class QuellenZeile
  {
    final QuellenBefund b;

    QuellenZeile(QuellenBefund b)
    {
      this.b = b;
    }

    public String getQuelle()
    {
      return this.b.getQuelle().getAnzeige();
    }

    public String getKonto()
    {
      KontoInhalt k = this.b.getKonto();
      if (k != null)
        return k.getName();
      return this.b.getKandidaten().isEmpty() ? "" : "mehrere";
    }

    public BigDecimal getSaldo()
    {
      KontoInhalt k = this.b.getKonto();
      return k != null && k.getSaldoCent() != null ? BigDecimal.valueOf(k.getSaldoCent().longValue(), 2) : null;
    }

    public Long getAnzahl()
    {
      KontoInhalt k = this.b.getKonto();
      return k != null ? Long.valueOf(k.getAnzahl()) : null;
    }

    public Date getLetzter()
    {
      KontoInhalt k = this.b.getKonto();
      return k != null ? datum(k.getLetzter()) : null;
    }

    public String getUrteil()
    {
      return this.b.getUrteil();
    }
  }
}

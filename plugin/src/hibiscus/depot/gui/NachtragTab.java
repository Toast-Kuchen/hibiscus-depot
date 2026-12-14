package hibiscus.depot.gui;

import java.io.File;
import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.text.DateFormat;
import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.TabFolder;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.Formatter;
import de.willuhn.jameica.gui.input.DateInput;
import de.willuhn.jameica.gui.parts.Button;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.TableChangeListener;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.io.AbrechnungLeser;
import hibiscus.depot.model.Auswertung;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.Rueckrechnung;
import hibiscus.depot.model.Umsatz;
import hibiscus.depot.store.DepotSpeicher;
import hibiscus.depot.store.StandInfo;

/**
 * Karteikarte "Nachtrag": importiert die Abrechnungen der Bank, rechnet den Bestand ruckwaerts auf die
 * Monatsenden und speichert diese Staende als "Nachtrag". Kurse stammen aus der Abrechnung (als Naeherung
 * gekennzeichnet), aus gespeicherten Eingaben oder werden hier von Hand eingetragen.
 * Es entstehen keine Buchungen; die Abrechnungsdatei wird nur gelesen und nirgends hochgeladen.
 */
public class NachtragTab
{
  private final DepotSpeicher speicher;
  private final Supplier<Konto> kontoQuelle;
  private final Runnable nachSpeichern;
  private final TabFolder folder;

  private StatusInput umsatzInfo = null;
  private DateInput ab = null;
  private StatusInput status = null;
  private TablePart table = null;
  private final List<Position> vorschau = new ArrayList<Position>();

  /**
   * @param folder die Karteikarten, an die der Reiter gehaengt wird.
   * @param speicher der Speicher.
   * @param kontoQuelle liefert das gewaehlte Depotkonto.
   * @param nachSpeichern wird nach dem Speichern eines Nachtrags aufgerufen (Aktualisierung der anderen Reiter).
   */
  public NachtragTab(TabFolder folder, DepotSpeicher speicher, Supplier<Konto> kontoQuelle, Runnable nachSpeichern)
  {
    this.speicher = speicher;
    this.kontoQuelle = kontoQuelle;
    this.nachSpeichern = nachSpeichern;
    this.folder = folder;

    TabGroup tab = new TabGroup(folder, "Nachtrag", true);
    tab.addText("Rechnet den Bestand aus deinen Abrechnungen r\u00fcckw\u00e4rts auf die Monatsenden, einschlie\u00dflich der inzwischen verkauften Papiere. "
        + "Ablauf: 1. Abrechnungsdaten von comdirect (xlsx oder csv) importieren, 2. Vorschau berechnen, "
        + "3. Kurse pr\u00fcfen (Spalte Kurs l\u00e4sst sich \u00e4ndern) und speichern. Die Datei wird nur auf diesem Rechner gelesen. "
        + "Es entstehen keine Ums\u00e4tze. Voraussetzung ist ein gespeicherter Abruf (Karteikarte Positionen).", true);

    this.umsatzInfo = new StatusInput("");
    tab.addLabelPair("Importierte Ums\u00e4tze", this.umsatzInfo);

    this.ab = new DateInput();
    tab.addLabelPair("Nachtragen ab (leer: ab erstem Umsatz)", this.ab);

    this.status = new StatusInput("");
    tab.addLabelPair("Status", this.status);

    ButtonArea buttons = new ButtonArea();
    buttons.addButton(new HilfeButton("Ums\u00e4tze importieren ...",
        "Liest die Abrechnungsdaten von comdirect (xlsx oder csv) und speichert die neuen Ums\u00e4tze; schon bekannte werden nicht doppelt gespeichert. Die Datei wird nur gelesen.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        importieren();
      }
    }, null, false, "document-open.png"));
    buttons.addButton(new HilfeButton("Vorschau berechnen",
        "Rechnet vom letzten echten Abruf mit den importierten Ums\u00e4tzen den Bestand r\u00fcckw\u00e4rts auf die Monatsenden. Es wird noch nichts gespeichert.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        berechneVorschau();
      }
    }, null, false, "view-refresh.png"));
    buttons.addButton(new HilfeButton("Nachtrag speichern",
        "Speichert die berechnete Vorschau als St\u00e4nde mit der Quelle Nachtrag. Ein echter Abruf am selben Tag geht vor.", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        speichereNachtrag();
      }
    }, null, true, "document-save.png"));
    tab.addButtonArea(buttons);

    this.table = new TablePart(new ArrayList<Position>(), null);
    this.table.setSummary(false);
    this.table.addColumn("Stichtag", "stichtag", new TagFormatter());
    this.table.addColumn("Bezeichnung", "name");
    this.table.addColumn("Bestand", "stueck", new ZahlFormatter(4));
    this.table.addColumn("Kurs", "kurs", new ZahlFormatter(4), true);
    this.table.addColumn("Einheit", "kursEinheit");
    this.table.addColumn("Wert", "wert", new ZahlFormatter(2));
    this.table.addColumn("Kursart", "kursArt");
    this.table.addChangeListener(new TableChangeListener()
    {
      public void itemChanged(Object object, String attribute, String newValue) throws ApplicationException
      {
        if (object instanceof Position && "kurs".equals(attribute))
          kursGeaendert((Position) object, newValue);
      }
    });
    tab.addPart(this.table);

    zeigeUmsatzInfo();
  }

  /**
   * Liest die Anzeige der importierten Umsaetze neu, z.B. nach einem Wechsel des Kontos.
   */
  public void aktualisiere()
  {
    this.vorschau.clear();
    try
    {
      this.table.removeAll();
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to clear preview: " + e.getMessage());
    }
    zeigeUmsatzInfo();
  }

  private int kontoId() throws ApplicationException, RemoteException
  {
    Konto k = this.kontoQuelle.get();
    if (k == null)
      throw new ApplicationException("Bitte zuerst ein Depotkonto w\u00e4hlen.");
    return Integer.parseInt(k.getID());
  }

  private void zeigeUmsatzInfo()
  {
    try
    {
      Konto k = this.kontoQuelle.get();
      if (k == null)
      {
        this.umsatzInfo.setValue("");
        return;
      }
      List<Umsatz> ums = this.speicher.umsaetze(Integer.parseInt(k.getID()));
      if (ums.size() == 0)
      {
        this.umsatzInfo.setValue("noch keine");
        return;
      }
      DateFormat df = DateFormat.getDateInstance(DateFormat.MEDIUM, Application.getConfig().getLocale());
      this.umsatzInfo.setValue(ums.size() + " Ums\u00e4tze vom " + df.format(ums.get(0).getTag()) + " bis "
          + df.format(ums.get(ums.size() - 1).getTag()));
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read imported trades", e);
      this.umsatzInfo.setValue("nicht lesbar: " + e.getMessage());
    }
  }

  private void setStatus(String text)
  {
    this.status.setValue(text);
  }

  private void importieren() throws ApplicationException
  {
    try
    {
      int id = kontoId();
      FileDialog fd = new FileDialog(GUI.getShell(), SWT.OPEN);
      fd.setText("Abrechnungsdaten von comdirect w\u00e4hlen");
      fd.setFilterNames(new String[] {"Abrechnungsdaten (xlsx, csv)", "Alle Dateien"});
      fd.setFilterExtensions(new String[] {"*.xlsx;*.csv", "*.*"});
      String path = fd.open();
      if (path == null)
      {
        setStatus("Abgebrochen.");
        return;
      }
      AbrechnungLeser.Ergebnis erg = AbrechnungLeser.lies(new File(path));
      int neu = this.speicher.umsaetzeSpeichern(id, erg.umsaetze);
      zeigeUmsatzInfo();
      StringBuilder sb = new StringBuilder();
      sb.append(erg.umsaetze.size()).append(" Ums\u00e4tze gelesen, ").append(neu).append(" neu gespeichert, ")
          .append(erg.umsaetze.size() - neu).append(" waren schon vorhanden.");
      for (String h : erg.hinweise)
        sb.append(" ").append(h);
      setStatus(sb.toString());
      Logger.info("hibiscus.depot: imported " + erg.umsaetze.size() + " trades, " + neu + " new");
    }
    catch (ApplicationException ae)
    {
      throw ae;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: import failed", e);
      setStatus("Der Import ist fehlgeschlagen: " + e.getMessage());
    }
  }

  private void berechneVorschau() throws ApplicationException
  {
    try
    {
      int id = kontoId();
      StandInfo anker = this.speicher.neuesterAbruf(id);
      if (anker == null)
      {
        setStatus("Es gibt noch keinen gespeicherten Abruf. Bitte zuerst auf der Karteikarte Positionen \"Abrufen und speichern\" dr\u00fccken.");
        return;
      }
      List<Umsatz> ums = this.speicher.umsaetze(id);
      if (ums.size() == 0)
      {
        setStatus("Es sind noch keine Ums\u00e4tze importiert.");
        return;
      }
      Date ankerTag = new SimpleDateFormat("yyyy-MM-dd").parse(anker.getTag());
      Date erster = ums.get(0).getTag();
      Date von = (Date) this.ab.getValue();

      Set<String> echteTage = new HashSet<String>();
      for (StandInfo s : this.speicher.staende(id))
      {
        if (!DepotSpeicher.QUELLE_NACHTRAG.equals(s.getQuelle()))
          echteTage.add(s.getTag());
      }

      List<Position> ankerPos = this.speicher.positionen(anker);
      Map<String, Kurs> kurse = this.speicher.kurse();
      List<String> hinweise = new ArrayList<String>();
      List<Position> alle = new ArrayList<Position>();
      int stichtage = 0;
      SimpleDateFormat tagf = new SimpleDateFormat("yyyy-MM-dd");
      for (Date tag : Rueckrechnung.monatsenden(von, ankerTag, erster))
      {
        if (echteTage.contains(tagf.format(tag)))
          continue;
        ++stichtage;
        alle.addAll(Rueckrechnung.berechne(ankerPos, ankerTag, ums, tag, kurse, hinweise));
      }

      this.vorschau.clear();
      this.vorschau.addAll(alle);
      this.table.removeAll();
      for (Position p : alle)
        this.table.addItem(p);
      Tabellen.spaltenAnpassen(this.folder);

      if (stichtage == 0)
      {
        setStatus("Keine Monatsenden zum Nachtragen gefunden (zwischen dem ersten Umsatz und dem letzten Abruf, ohne Tage mit echtem Abruf).");
        return;
      }
      int naeherung = 0;
      int quelle = 0;
      for (Position p : alle)
      {
        if (p.getKursArt() != null && p.getKursArt().startsWith("N\u00e4herung"))
          ++naeherung;
        else if (p.getKurs() != null && p.getKursArt() != null && !p.getKursArt().startsWith("Manuell"))
          ++quelle;
      }
      StringBuilder sb = new StringBuilder();
      sb.append(stichtage).append(" Stichtage, ").append(alle.size()).append(" Positionen. ");
      sb.append(Auswertung.ohneKurs(alle)).append(" ohne Kurs, ").append(naeherung).append(" mit Kurs-N\u00e4herung aus der Abrechnung, ")
          .append(quelle).append(" mit gespeichertem Kurs aus einer Kursquelle. ");
      sb.append("Kurse in der Spalte Kurs bei Bedarf \u00e4ndern, dann speichern. ");
      for (int i = 0; i < hinweise.size() && i < 3; ++i)
        sb.append(hinweise.get(i)).append(" ");
      setStatus(sb.toString().trim());
    }
    catch (ApplicationException ae)
    {
      throw ae;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: preview failed", e);
      setStatus("Die Vorschau konnte nicht berechnet werden: " + e.getMessage());
    }
  }

  private void speichereNachtrag() throws ApplicationException
  {
    try
    {
      int id = kontoId();
      if (this.vorschau.size() == 0)
      {
        setStatus("Keine Vorschau vorhanden. Bitte zuerst \"Vorschau berechnen\".");
        return;
      }
      Map<Date, List<Position>> nachTag = new LinkedHashMap<Date, List<Position>>();
      for (Position p : this.vorschau)
      {
        List<Position> l = nachTag.get(p.getStichtag());
        if (l == null)
        {
          l = new ArrayList<Position>();
          nachTag.put(p.getStichtag(), l);
        }
        l.add(p);
      }

      int gespeichert = 0, uebersprungen = 0, ohneKurs = 0;
      for (Map.Entry<Date, List<Position>> e : nachTag.entrySet())
      {
        StandInfo s = this.speicher.speichernNachtrag(id, e.getKey(), e.getValue());
        if (s == null)
          ++uebersprungen;
        else
        {
          ++gespeichert;
          ohneKurs += s.getOhneKurs();
        }
      }
      StringBuilder sb = new StringBuilder();
      sb.append(gespeichert).append(" Nachtr\u00e4ge gespeichert");
      if (uebersprungen > 0)
        sb.append(", ").append(uebersprungen).append(" \u00fcbersprungen (dort gibt es einen echten Abruf)");
      if (ohneKurs > 0)
        sb.append(". ").append(ohneKurs).append(" Positionen ohne Kurs wurden ohne Wert gespeichert");
      sb.append(".");
      setStatus(sb.toString());
      if (this.nachSpeichern != null)
        this.nachSpeichern.run();
    }
    catch (ApplicationException ae)
    {
      throw ae;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to save back-filled states", e);
      setStatus("Der Nachtrag konnte nicht gespeichert werden: " + e.getMessage());
    }
  }

  /**
   * Der Nutzer hat in der Tabelle einen Kurs eingetragen: uebernehmen, Wert neu rechnen und merken.
   */
  private void kursGeaendert(Position p, String text) throws ApplicationException
  {
    try
    {
      String t = text == null ? "" : text.trim();
      if (t.length() == 0)
      {
        p.setKurs(null);
        p.setKursArt("kein Kurs");
        p.setKursZeit(null);
        if (p.getIsin() != null && p.getStichtag() != null)
          this.speicher.kursLoeschen(p.getIsin(), p.getStichtag());
      }
      else
      {
        BigDecimal k = leseZahl(t);
        if (k.signum() <= 0)
          throw new ApplicationException("Der Kurs muss gr\u00f6\u00dfer als null sein.");
        p.setKurs(k);
        if (p.getKursEinheit() == null)
          p.setKursEinheit("EUR");
        p.setKursZeit(p.getStichtag());
        p.setKursArt("Manuell");
        if (p.getIsin() != null && p.getStichtag() != null)
        {
          Kurs kurs = new Kurs();
          kurs.setIsin(p.getIsin());
          kurs.setTag(p.getStichtag());
          kurs.setKurs(k);
          kurs.setEinheit(p.getKursEinheit());
          kurs.setQuelle("Manuell");
          this.speicher.kursSpeichern(kurs);
        }
      }
      Rueckrechnung.berechneWert(p);
      this.table.updateItem(p, p);
    }
    catch (ApplicationException ae)
    {
      throw ae;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to save price", e);
      throw new ApplicationException("Der Kurs konnte nicht gespeichert werden: " + e.getMessage());
    }
  }

  private static BigDecimal leseZahl(String text) throws ApplicationException
  {
    DecimalFormat df = (DecimalFormat) NumberFormat.getNumberInstance(Application.getConfig().getLocale());
    df.setParseBigDecimal(true);
    ParsePosition pos = new ParsePosition(0);
    Number n = df.parse(text, pos);
    if (n == null || pos.getIndex() != text.length())
      throw new ApplicationException("\"" + text + "\" ist keine Zahl.");
    return (BigDecimal) n;
  }

  private static class TagFormatter implements Formatter
  {
    public String format(Object o)
    {
      if (!(o instanceof Date))
        return "";
      return DateFormat.getDateInstance(DateFormat.MEDIUM, Application.getConfig().getLocale()).format((Date) o);
    }
  }

  private static class ZahlFormatter implements Formatter
  {
    private final int digits;

    ZahlFormatter(int digits)
    {
      this.digits = digits;
    }

    public String format(Object o)
    {
      if (!(o instanceof BigDecimal))
        return "";
      NumberFormat nf = NumberFormat.getNumberInstance(Application.getConfig().getLocale());
      nf.setMinimumFractionDigits(Math.min(2, this.digits));
      nf.setMaximumFractionDigits(this.digits);
      return nf.format(o);
    }
  }
}

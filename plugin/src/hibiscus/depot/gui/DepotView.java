package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.Formatter;
import de.willuhn.jameica.gui.input.LabelInput;
import de.willuhn.jameica.gui.input.TextAreaInput;
import de.willuhn.jameica.gui.input.TextInput;
import de.willuhn.jameica.gui.parts.Button;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.Container;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.gui.input.KontoInput;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.KontoType;
import de.willuhn.jameica.hbci.synchronize.SynchronizeBackend;
import de.willuhn.jameica.hbci.synchronize.SynchronizeEngine;
import de.willuhn.jameica.hbci.synchronize.SynchronizeSession;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJob;
import de.willuhn.jameica.messaging.StatusBarMessage;
import de.willuhn.jameica.services.BeanService;
import de.willuhn.jameica.system.Application;
import de.willuhn.jameica.system.OperationCanceledException;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import de.willuhn.util.ProgressMonitor;
import hibiscus.depot.io.DepotAbrufListener;
import hibiscus.depot.io.DepotSyncJob;
import hibiscus.depot.io.ProbeErgebnis;
import hibiscus.depot.io.UpdDiagnose;
import hibiscus.depot.model.Position;

/**
 * Depot-Ansicht, vorerst mit dem Probeabruf: holt den Depotbestand per FinTS und zeigt ihn nur an.
 * Es wird nichts gespeichert und es entstehen keine Umsaetze.
 */
public class DepotView extends AbstractView
{
  private KontoInput konto = null;
  private TextInput depotnummer = null;
  private TextInput unterkonto = null;
  private LabelInput status = null;
  private TablePart table = null;
  private Button probe = null;
  private TextAreaInput diagnose = null;
  private volatile String abrufInfo = null;

  private volatile boolean closed = false;
  private volatile boolean running = false;
  private volatile boolean resultDelivered = false;

  /**
   * @see de.willuhn.jameica.gui.AbstractView#bind()
   */
  public void bind() throws Exception
  {
    this.closed = false;
    GUI.getView().setTitle("Depot: Probeabruf");

    Container c = new SimpleContainer(getParent());
    c.addHeadline("Probeabruf per FinTS");
    c.addText("Holt den Bestand des gew\u00e4hlten Depots \u00fcber den Bankzugang von Hibiscus (gleiche PIN- und TAN-Abfrage wie sonst) "
        + "und zeigt ihn unten an. Es wird nichts gespeichert und es entstehen keine Ums\u00e4tze. "
        + "So sehen wir, welche Angaben deine Bank wirklich liefert, vor allem, ob ein Kurs dabei ist.", true);

    boolean hatDepot = hatDepotkonto();
    this.konto = new KontoInput(preselect(), hatDepot ? DEPOT_ONLINE : KontoFilter.ONLINE);
    this.konto.setSupportGroups(false);
    this.konto.setRememberSelection("hibiscus.depot.probe");
    c.addLabelPair("Depotkonto", this.konto);

    this.depotnummer = new TextInput("");
    c.addLabelPair("Depotnummer (nur falls abweichend)", this.depotnummer);

    this.unterkonto = new TextInput("");
    c.addLabelPair("Unterkonto (nur mit Depotnummer)", this.unterkonto);

    this.status = new LabelInput("");
    c.addLabelPair("Status", this.status);

    this.diagnose = new TextAreaInput("");
    this.diagnose.setHeight(150);
    c.addLabelPair("Diagnose", this.diagnose);

    ButtonArea buttons = new ButtonArea();
    buttons.addButton(new Button("Diagnose", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        zeigeDiagnose();
      }
    }, null, false, "dialog-information.png"));
    this.probe = new Button("Probeabruf", new Action()
    {
      public void handleAction(Object context) throws ApplicationException
      {
        startProbe();
      }
    }, null, true, "view-refresh.png");
    buttons.addButton(this.probe);
    c.addButtonArea(buttons);

    Container r = new SimpleContainer(getParent(), true);
    r.addHeadline("Ergebnis");
    this.table = new TablePart(new ArrayList<Position>(), null);
    this.table.setSummary(false);
    this.table.addColumn("ISIN", "isin");
    this.table.addColumn("WKN", "wkn");
    this.table.addColumn("Bezeichnung", "name");
    this.table.addColumn("Bestand", "stueck", new ZahlFormatter(4));
    this.table.addColumn("Art", "bestandsart");
    this.table.addColumn("Kurs", "kurs", new ZahlFormatter(4));
    this.table.addColumn("Einheit", "kursEinheit");
    this.table.addColumn("Kurszeit", "kursZeit", new DatumFormatter());
    this.table.addColumn("Kursart", "kursArt");
    this.table.addColumn("Kurswert", "wert", new ZahlFormatter(2));
    this.table.addColumn("W\u00e4hrung", "wertWaehrung");
    this.table.addColumn("Stichtag", "stichtag", new DatumFormatter());
    r.addPart(this.table);

    if (hatDepot)
      setStatus("Noch kein Abruf.");
    else
      setStatus("Kein Konto mit Kontoart Wertpapierdepot gefunden. In Hibiscus unter Konto-Details die Kontoart des Depots setzen.");
  }

  /**
   * Filter: aktive Online-Konten, die als Depot eingetragen sind.
   */
  private final static KontoFilter DEPOT_ONLINE = new KontoFilter()
  {
    public boolean accept(Konto k) throws RemoteException
    {
      return KontoFilter.ONLINE.accept(k) && istDepot(k);
    }
  };

  private static boolean istDepot(Konto k) throws RemoteException
  {
    KontoType type = KontoType.find(k.getAccountType());
    return type == KontoType.WERTPAPIERDEPOT || type == KontoType.FONDSDEPOT;
  }

  private boolean hatDepotkonto()
  {
    try
    {
      DBIterator list = Settings.getDBService().createList(Konto.class);
      while (list.hasNext())
      {
        Konto k = (Konto) list.next();
        if (DEPOT_ONLINE.accept(k))
          return true;
      }
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to check depot accounts: " + e.getMessage());
    }
    return false;
  }

  /**
   * Beschreibt ein Konto fuer die Anzeige. Die Nummer wird bis auf die letzten drei Stellen verdeckt.
   */
  private static String beschreibe(Konto k, String depotnummer) throws RemoteException
  {
    return beschreibe(k, depotnummer, null);
  }

  private static String beschreibe(Konto k, String depotnummer, String unter) throws RemoteException
  {
    KontoType type = KontoType.find(k.getAccountType());
    String art = type != null ? type.getName() : "keine Angabe";
    String nr = (depotnummer != null && depotnummer.trim().length() > 0) ? depotnummer.trim() : k.getKontonummer();
    String uk = (depotnummer != null && depotnummer.trim().length() > 0) ? unter : k.getUnterkonto();
    StringBuilder sb = new StringBuilder();
    sb.append(k.getBezeichnung() != null ? k.getBezeichnung() : "Konto");
    sb.append(" (Art: ").append(art);
    sb.append(", Nummer ").append(verdecke(nr));
    sb.append(", Unterkonto ").append(uk != null && uk.length() > 0 ? "\"" + uk + "\"" : "leer");
    sb.append(")");
    return sb.toString();
  }

  /**
   * Haengt bei bekannten Bankmeldungen einen Hinweis an.
   */
  private static String erklaere(String fehler)
  {
    if (fehler == null)
      return "unbekannt";
    String low = fehler.toLowerCase();
    if (fehler.indexOf("9380") >= 0 || low.indexOf("nicht zul") >= 0 || low.indexOf("berechtigung") >= 0)
      return fehler + " (Die Bank lehnt dieses Konto f\u00fcr den Depotabruf ab. Pr\u00fcfe, ob das gew\u00e4hlte Konto wirklich das Depot ist, "
          + "und ob die Nummer samt Unterkonto zu dem passt, was die Bank f\u00fchrt.)";
    return fehler;
  }

  /** Vergleicht zwei Angaben; leer und null gelten als gleich, fuehrende Nullen zaehlen nicht. */
  private static boolean gleich(String a, String b)
  {
    String x = a == null ? "" : a.trim().replaceFirst("^0+", "");
    String y = b == null ? "" : b.trim().replaceFirst("^0+", "");
    return x.equals(y);
  }

  private static String verdecke(String s)
  {
    if (s == null || s.length() == 0)
      return "leer";
    if (s.length() <= 3)
      return "***";
    return "..." + s.substring(s.length() - 3) + " (" + s.length() + " Stellen)";
  }

  /**
   * @see de.willuhn.jameica.gui.AbstractView#unbind()
   */
  public void unbind() throws ApplicationException
  {
    this.closed = true;
  }

  /**
   * Waehlt ein Depotkonto vor, wenn es genau eins gibt.
   */
  private Konto preselect()
  {
    try
    {
      Konto found = null;
      int count = 0;
      DBIterator list = Settings.getDBService().createList(Konto.class);
      while (list.hasNext())
      {
        Konto k = (Konto) list.next();
        if (!KontoFilter.ONLINE.accept(k))
          continue;
        KontoType type = KontoType.find(k.getAccountType());
        if (type == KontoType.WERTPAPIERDEPOT || type == KontoType.FONDSDEPOT)
        {
          found = k;
          count++;
        }
      }
      return count == 1 ? found : null;
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to preselect depot account: " + e.getMessage());
      return null;
    }
  }

  /**
   * Zeigt die Kontenliste, die die Bank an Hibiscus gemeldet hat.
   */
  private void zeigeDiagnose() throws ApplicationException
  {
    Konto k = (Konto) this.konto.getValue();
    if (k == null)
      throw new ApplicationException("Bitte w\u00e4hle ein Depotkonto aus.");
    try
    {
      String nummer = (String) this.depotnummer.getValue();
      String text = "Gew\u00e4hlt: " + beschreibe(k, nummer) + "\n\n" + UpdDiagnose.lese(k);
      this.diagnose.setValue(text);
    }
    catch (RemoteException re)
    {
      Logger.error("hibiscus.depot: diagnose failed", re);
      throw new ApplicationException("Die Diagnose konnte nicht erstellt werden: " + re.getMessage());
    }
  }

  /**
   * Startet den Probeabruf ueber die Hibiscus-Synchronisierung.
   */
  private void startProbe() throws ApplicationException
  {
    if (this.running)
      throw new ApplicationException("Der Abruf l\u00e4uft noch.");

    Konto k = (Konto) this.konto.getValue();
    if (k == null)
      throw new ApplicationException("Bitte w\u00e4hle ein Depotkonto aus.");

    String nummer = (String) this.depotnummer.getValue();
    String unter = (String) this.unterkonto.getValue();
    String hinweis = null;

    // Ohne eigene Eingabe: Adresse des Depots aus der Kontenliste der Bank nehmen, wenn sie vom Hibiscus-Konto abweicht.
    if (nummer == null || nummer.trim().length() == 0)
    {
      try
      {
        List<String[]> eintraege = UpdDiagnose.depotEintraege(k);
        boolean passt = false;
        for (String[] e : eintraege)
        {
          if (gleich(e[0], k.getKontonummer()) && gleich(e[1], k.getUnterkonto()))
            passt = true;
        }
        if (!passt && eintraege.size() == 1)
        {
          nummer = eintraege.get(0)[0];
          unter = eintraege.get(0)[1];
          hinweis = "Die Bank f\u00fchrt das Depot unter Nummer " + UpdDiagnose.verdecke(nummer)
              + ", Unterkonto " + (unter != null ? "\"" + unter + "\"" : "leer")
              + ". Diese Angabe wird statt der Angabe des Hibiscus-Kontos verwendet.";
          Logger.info("hibiscus.depot: using depot address from bank account list");
        }
        else if (!passt && eintraege.size() > 1)
        {
          hinweis = "Die Bank meldet mehrere Depots. Trage Depotnummer und Unterkonto von Hand ein (Knopf Diagnose zeigt sie).";
        }
      }
      catch (Exception e)
      {
        Logger.warn("hibiscus.depot: unable to read account list: " + e.getMessage());
      }
    }

    try
    {
      KontoType type = KontoType.find(k.getAccountType());
      if (type != null && type != KontoType.WERTPAPIERDEPOT && type != KontoType.FONDSDEPOT
          && (nummer == null || nummer.trim().length() == 0))
      {
        throw new ApplicationException("Das gew\u00e4hlte Konto ist als \"" + type.getName() + "\" eingetragen, nicht als Depot. "
            + "W\u00e4hle das Depotkonto oder trage die Depotnummer ein.");
      }
      String info = beschreibe(k, nummer, unter) + (hinweis != null ? " " + hinweis : "");
      this.abrufInfo = info;
      Logger.info("hibiscus.depot: probe for " + info);
    }
    catch (RemoteException re)
    {
      throw new ApplicationException("Das Konto konnte nicht gelesen werden: " + re.getMessage());
    }

    try
    {
      BeanService bs = Application.getBootLoader().getBootable(BeanService.class);
      SynchronizeEngine engine = bs.get(SynchronizeEngine.class);
      final Class<DepotSyncJob> type = DepotSyncJob.class;
      SynchronizeBackend backend = engine.getBackend(type, k);
      SynchronizeJob job = backend.create(type, k);
      job.setContext(SynchronizeJob.CTX_ENTITY, k);
      job.setContext(DepotSyncJob.CTX_DEPOTNUMMER, nummer);
      job.setContext(DepotSyncJob.CTX_UNTERKONTO, unter);
      job.setContext(DepotSyncJob.CTX_LISTENER, new DepotAbrufListener()
      {
        public void abrufBeendet(ProbeErgebnis ergebnis)
        {
          resultDelivered = true;
          zeigeErgebnis(ergebnis);
        }
      });

      this.running = true;
      this.resultDelivered = false;
      this.probe.setEnabled(false);
      setStatus("Abruf l\u00e4uft f\u00fcr " + beschreibe(k, nummer, unter) + ". Meldungen der Bank siehe Statuszeile unten."
          + (hinweis != null ? " " + hinweis : ""));

      SynchronizeSession session = backend.execute(Arrays.asList(job));
      watch(session);
    }
    catch (ApplicationException ae)
    {
      abgeschlossen();
      throw ae;
    }
    catch (OperationCanceledException oce)
    {
      abgeschlossen();
      setStatus("Abgebrochen.");
    }
    catch (Exception e)
    {
      abgeschlossen();
      Logger.error("hibiscus.depot: unable to start depot probe", e);
      Application.getMessagingFactory().sendMessage(new StatusBarMessage("Der Probeabruf konnte nicht gestartet werden.", StatusBarMessage.TYPE_ERROR));
      setStatus("Der Probeabruf konnte nicht gestartet werden: " + e.getMessage());
    }
  }

  /**
   * Beobachtet die Sitzung. Endet sie ohne Ergebnis (Fehler, Abbruch vor dem Auftrag), geben wir den Knopf wieder frei.
   */
  private void watch(final SynchronizeSession session)
  {
    Thread t = new Thread(new Runnable()
    {
      public void run()
      {
        try
        {
          // Hoechstens 20 Minuten warten (TAN-Eingabe kann dauern).
          for (int i = 0; i < 1200 && !closed; ++i)
          {
            Thread.sleep(1000L);
            int s = session.getStatus();
            if (s == ProgressMonitor.STATUS_DONE || s == ProgressMonitor.STATUS_ERROR || s == ProgressMonitor.STATUS_CANCEL)
              break;
          }
          // Dem Listener kurz Zeit geben, falls er gerade noch laeuft.
          Thread.sleep(1500L);
          if (!resultDelivered && !closed)
          {
            List<String> errors = session.getErrors();
            String detail = (errors != null && errors.size() > 0) ? " " + errors.get(0) : "";
            zeigeText("Der Abruf wurde ohne Ergebnis beendet (Fehler oder Abbruch)." + detail
                + " Die Meldung steht in der Statuszeile unten und im Hibiscus-Protokoll.");
          }
        }
        catch (Throwable ignore)
        {
          // Beobachter ist nur eine Hilfe.
        }
        finally
        {
          abgeschlossen();
        }
      }
    }, "hibiscus.depot.watch");
    t.setDaemon(true);
    t.start();
  }

  private void abgeschlossen()
  {
    this.running = false;
    if (this.closed)
      return;
    try
    {
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          if (!closed && probe != null)
            probe.setEnabled(true);
        }
      });
    }
    catch (Throwable ignore)
    {
      // Fenster schon weg.
    }
  }

  private void setStatus(String text)
  {
    this.status.setValue(text);
  }

  private void zeigeText(final String text)
  {
    if (this.closed)
      return;
    try
    {
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          if (!closed)
            setStatus(text);
        }
      });
    }
    catch (Throwable ignore)
    {
      // Fenster schon weg.
    }
  }

  /**
   * Zeigt das Ergebnis an. Wird aus dem Hintergrund aufgerufen.
   */
  private void zeigeErgebnis(final ProbeErgebnis ergebnis)
  {
    if (this.closed)
      return;
    try
    {
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          if (closed)
            return;
          try
          {
            table.removeAll();
            if (ergebnis.isAbgebrochen())
            {
              setStatus("Abgebrochen.");
              return;
            }
            if (!ergebnis.isOk())
            {
              String fehler = erklaere(ergebnis.getFehler()).replace("\r", " ").replace("\n", " | ");
              setStatus("Fehler: " + fehler);
              diagnose.setValue("Abruf f\u00fcr: " + abrufInfo + "\n\nAntwort der Bank: " + fehler
                  + "\n\nMit dem Knopf Diagnose siehst du, welche Konten die Bank gemeldet hat.");
              return;
            }
            for (Position p : ergebnis.getPositionen())
              table.addItem(p);

            int n = ergebnis.getPositionen().size();
            int ohne = ergebnis.getAnzahlOhneKurs();
            String s = n + " Position(en) erhalten. Kurs vorhanden bei " + (n - ohne) + " von " + n + ".";
            if (n == 0)
              s = "Die Bank hat keine Positionen geliefert.";
            setStatus(s);
          }
          catch (RemoteException re)
          {
            Logger.error("hibiscus.depot: unable to show result", re);
            setStatus("Das Ergebnis konnte nicht angezeigt werden.");
          }
        }
      });
    }
    catch (Throwable ignore)
    {
      // Fenster schon weg.
    }
  }

  /**
   * Formatiert Zahlen mit festen Nachkommastellen im Landesformat. Leer bleibt leer.
   */
  private static class ZahlFormatter implements Formatter
  {
    private final int digits;

    private ZahlFormatter(int digits)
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

  /**
   * Formatiert Datum und Uhrzeit. Leer bleibt leer.
   */
  private static class DatumFormatter implements Formatter
  {
    public String format(Object o)
    {
      if (!(o instanceof Date))
        return "";
      return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Application.getConfig().getLocale()).format((Date) o);
    }
  }
}

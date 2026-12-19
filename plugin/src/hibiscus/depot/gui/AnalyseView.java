package hibiscus.depot.gui;

import java.util.Date;

import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.io.Json;
import hibiscus.depot.kurse.AnalyseDienst;
import hibiscus.depot.kurse.AnalyseSeite;
import hibiscus.depot.kurse.OpenFigi;
import hibiscus.depot.kurse.RssQuelle;
import hibiscus.depot.kurse.YahooQuelle;
import hibiscus.depot.store.DepotSpeicher;
import hibiscus.depot.store.HibiscusSql;

/**
 * Die Seite "Analyse": Kerzendiagramm mit technischen Indikatoren und einem Ueberblick in Worten zu einem Wertpapier. Die Seite selbst
 * ist HTML und laeuft im eingebetteten Browser; sie fragt ueber die Funktion "analyseAnfrage" nach Kerzen und Suchtreffern. Hier laeuft
 * die Arbeit im Hintergrund (Yahoo, Zwischenspeicher in der Hibiscus-Datenbank), die Antwort geht ueber "analyseAntwort" an die Seite.
 *
 * Es gibt keinen Standardbrowser als Ausweg: Ohne den eingebetteten Browser kann die Seite nicht mit Hibiscus sprechen und zeigt
 * deshalb nur einen Hinweis. Die Seite zeigt Kurse an und gibt keine Empfehlungen; sie schreibt nichts in Hibiscus ausser dem
 * Zwischenspeicher der Kerzen (Tabellen hibdepot_kerze und hibdepot_kerzeninfo, nur oeffentliche Marktdaten) und ihrem gemerkten Zustand.
 */
public class AnalyseView extends AbstractView
{
  private volatile boolean closed = false;
  private volatile Browser browser = null;
  private volatile AnalyseDienst dienst = null;

  /**
   * @see de.willuhn.jameica.gui.AbstractView#bind()
   */
  public void bind() throws Exception
  {
    this.closed = false;
    GUI.getView().setTitle("Analyse");

    final Composite parent = getParent();
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 0;
    gl.marginHeight = 0;
    parent.setLayout(gl);

    final Label status = new Label(parent, SWT.WRAP);
    status.setText("Die Analyse wird vorbereitet \u2026");
    status.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    Thread t = new Thread("depot-analyse-start")
    {
      public void run()
      {
        java.io.File datei = null;
        String fehler = null;
        try
        {
          DepotSpeicher speicher = new DepotSpeicher(new HibiscusSql());
          speicher.anlegen();
          dienst = new AnalyseDienst(speicher, new YahooQuelle(), new OpenFigi(), new RssQuelle());
          datei = AnalysePage.schreibe(dienst.startJson(Einstellungen.analyseZustand()));
        }
        catch (Throwable e)
        {
          Logger.error("hibiscus.depot: unable to prepare analysis page", e);
          fehler = e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "");
        }
        final java.io.File file = datei;
        final String err = fehler;
        GUI.getDisplay().asyncExec(new Runnable()
        {
          public void run()
          {
            if (closed || parent.isDisposed())
              return;
            zeige(parent, status, file, err);
          }
        });
      }
    };
    t.setDaemon(true);
    t.start();
  }

  private void zeige(Composite parent, Label status, java.io.File page, String fehler)
  {
    if (page == null)
    {
      status.setText("Die Analyse konnte nicht erstellt werden: " + fehler);
      parent.layout(true);
      return;
    }
    status.dispose();
    try
    {
      Browser b = new Browser(parent, SWT.NONE);
      b.setLayoutData(new GridData(GridData.FILL_BOTH));
      new BrowserFunction(b, "analyseAnfrage")
      {
        public Object function(Object[] args)
        {
          try
          {
            if (args != null && args.length > 0 && args[0] instanceof String)
              anfrage((String) args[0]);
          }
          catch (Throwable t)
          {
            Logger.warn("hibiscus.depot: analysis request failed: " + t.getMessage());
          }
          return null;
        }
      };
      this.browser = b;
      b.setUrl(page.toURI().toString());
      Logger.info("hibiscus.depot: analysis view ready (file: " + page + ")");
    }
    catch (Throwable t)
    {
      // Kein eingebetteter Browser verfuegbar (z.B. fehlende WebView2- oder WebKit-Komponente)
      Logger.warn("hibiscus.depot: embedded browser not available for analysis: " + t.getMessage());
      Label label = new Label(parent, SWT.WRAP);
      label.setText("Der eingebettete Browser ist auf diesem System nicht verf\u00fcgbar. Die Analyse braucht ihn, weil die Seite mit Hibiscus "
          + "sprechen muss; im Standardbrowser kann sie nicht arbeiten.");
      label.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    }
    parent.layout(true);
  }

  /** Nimmt eine Anfrage der Seite (JSON-Text) entgegen. Kommt im Oberflaechen-Thread an und kehrt sofort zurueck; die Arbeit macht ein Hintergrund-Thread. */
  private void anfrage(String text)
  {
    Object root;
    try
    {
      root = Json.parse(text);
    }
    catch (IllegalArgumentException e)
    {
      Logger.warn("hibiscus.depot: analysis request not readable: " + e.getMessage());
      return;
    }
    final String art = Json.text(Json.pfad(root, "art"));
    java.math.BigDecimal n = Json.zahl(Json.pfad(root, "id"));
    final int id = n != null ? n.intValue() : 0;
    final AnalyseDienst d = this.dienst;
    if ("merke".equals(art))
    {
      String z = Json.text(Json.pfad(root, "zustand"));
      if (z != null && z.length() < 200000 && z.trim().startsWith("{"))
      {
        try
        {
          if (Json.parse(z) instanceof java.util.Map)
            Einstellungen.setAnalyseZustand(z);
        }
        catch (RuntimeException e)
        {
          // kein gueltiges JSON: nicht merken
        }
      }
      return;
    }
    if (d == null)
    {
      senden("{\"id\":" + id + ",\"ok\":false,\"fehler\":\"Die Analyse ist noch nicht bereit.\"}");
      return;
    }
    if ("kerzen".equals(art))
    {
      final String symbol = Json.text(Json.pfad(root, "symbol"));
      final String name = Json.text(Json.pfad(root, "name"));
      final boolean neu = Boolean.TRUE.equals(Json.pfad(root, "neu"));
      arbeite("depot-analyse-kerzen", new Runnable()
      {
        public void run()
        {
          senden(d.kerzenAntwort(id, symbol, name, new Date(), neu));
        }
      });
    }
    else if ("suche".equals(art))
    {
      final String suche = Json.text(Json.pfad(root, "text"));
      arbeite("depot-analyse-suche", new Runnable()
      {
        public void run()
        {
          senden(d.sucheAntwort(id, suche));
        }
      });
    }
    else if ("news".equals(art))
    {
      final String symbol = Json.text(Json.pfad(root, "symbol"));
      arbeite("depot-analyse-news", new Runnable()
      {
        public void run()
        {
          senden(d.nachrichtenAntwort(id, symbol, new Date()));
        }
      });
    }
    else if ("allgemein".equals(art))
    {
      final String kennung = Json.text(Json.pfad(root, "kennung"));
      final String filter = Json.text(Json.pfad(root, "filter"));
      arbeite("depot-analyse-allgemein", new Runnable()
      {
        public void run()
        {
          senden(d.allgemeineAntwort(id, kennung, filter, new Date()));
        }
      });
    }
    else if ("oeffne".equals(art))
    {
      // Nur Links, die der Dienst selbst als Schlagzeile geliefert hat; jede andere Adresse wird abgelehnt.
      final String url = Json.text(Json.pfad(root, "url"));
      if (!d.linkErlaubt(url))
      {
        senden("{\"id\":" + id + ",\"ok\":false,\"fehler\":\"Dieser Link geh\\u00f6rt zu keiner geladenen Nachricht und wird nicht ge\\u00f6ffnet.\"}");
        return;
      }
      GUI.getDisplay().asyncExec(new Runnable()
      {
        public void run()
        {
          boolean ok = false;
          try
          {
            ok = org.eclipse.swt.program.Program.launch(url);
          }
          catch (Throwable t)
          {
            Logger.warn("hibiscus.depot: unable to open link: " + t.getMessage());
          }
          senden(ok ? "{\"id\":" + id + ",\"ok\":true}" : "{\"id\":" + id + ",\"ok\":false,\"fehler\":\"Der Browser konnte nicht gestartet werden.\"}");
        }
      });
    }
    else
      senden("{\"id\":" + id + ",\"ok\":false,\"fehler\":\"Diese Anfrage wird nicht verstanden.\"}");
  }

  private void arbeite(String name, final Runnable r)
  {
    Thread t = new Thread(name)
    {
      public void run()
      {
        try
        {
          r.run();
        }
        catch (Throwable e)
        {
          Logger.error("hibiscus.depot: analysis worker failed", e);
        }
      }
    };
    t.setDaemon(true);
    t.start();
  }

  /** Schickt die Antwort an die Seite (im Oberflaechen-Thread). Ist die Ansicht inzwischen geschlossen, geht sie verloren. */
  private void senden(final String antwortJson)
  {
    GUI.getDisplay().asyncExec(new Runnable()
    {
      public void run()
      {
        Browser b = browser;
        if (closed || b == null || b.isDisposed())
          return;
        try
        {
          b.evaluate("window.analyseAntwort(" + AnalyseSeite.sicher(antwortJson) + ");");
        }
        catch (Throwable t)
        {
          Logger.warn("hibiscus.depot: unable to answer analysis page: " + t.getMessage());
        }
      }
    });
  }

  /**
   * @see de.willuhn.jameica.gui.AbstractView#unbind()
   */
  public void unbind() throws ApplicationException
  {
    this.closed = true;
    this.browser = null;
  }
}

package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;

import de.willuhn.jameica.gui.Part;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Depot;
import hibiscus.depot.model.Entwicklung;
import hibiscus.depot.model.Performance;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.model.Zeitraum;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Die Entwicklung der Depots: oben eine gemeinsame Zeitraum-Leiste, darunter ein Liniendiagramm je Depot untereinander, bei
 * mehreren Depots ganz oben "Gesamt". Gezeigt werden die gespeicherten Staende (Abrufe, Nachtraege, Staende von Hand) in Euro und
 * dazwischen die Tageswerte, die aus Bestand mal gespeichertem Kurs gerechnet sind; zwischen zwei Punkten ist die Linie gerade.
 * Tage, fuer die nicht jedes Papier einen gespeicherten Kurs hat, fehlen (es wird nichts geschaetzt); der Titel nennt, wie viele es
 * sind. Bei "Gesamt" gilt an jedem Tag der letzte bekannte Wert jedes Depots. Jedes Diagramm hat nur eine Linie und ist deshalb
 * gefuellt; unter jedem Depot-Diagramm steht die Aenderung im Zeitraum (einschliesslich Kaeufe und Verkaeufe, also kein reiner
 * Kursgewinn).
 * <p>
 * Bei mehreren Depots steht ganz oben ein Performance-Diagramm in Prozent: eine Linie je Depot und eine fuer alle zusammen, jede
 * beginnt am Anfang des Zeitraums bei 0 Prozent. Gezaehlt wird nur die Kursveraenderung der gehaltenen Papiere (siehe
 * {@link Performance}); Kaeufe und Verkaeufe zaehlen nicht. Je Linie gibt es ein Haekchen; kleine Depots (unter einem Prozent des
 * Gesamtwerts) sind zunaechst abgewaehlt. Unter dem Gesamt-Diagramm in Euro steht die Performance aller Depots statt der
 * Wertaenderung einschliesslich Kaeufe und Verkaeufe.
 */
public class EntwicklungListe implements Part
{
  private final static String ART = "Wert\u00e4nderung einschlie\u00dflich K\u00e4ufe und Verk\u00e4ufe";
  private final static Integer GESAMT = Integer.valueOf(Integer.MIN_VALUE);
  /** Depots unter diesem Anteil am Gesamtwert sind im Performance-Diagramm zunaechst abgewaehlt. */
  private final static BigDecimal KLEIN = new BigDecimal("0.01");

  private final DepotSpeicher speicher;
  private ZeitLeiste leiste = null;
  private Zeitraum zeitraum = Zeitraum.JAHRESBEGINN;
  private boolean gewaehlt = false;
  private final List<VerlaufDiagramm> diagramme = new ArrayList<VerlaufDiagramm>();
  private ScrolledComposite sc = null;
  private Composite inner = null;
  private List<Depot> depots = new ArrayList<Depot>();
  private boolean mitGesamt = false;
  /** Die Haekchen im Performance-Diagramm (Depot-ID oder GESAMT), bleiben beim Neuzeichnen erhalten. */
  private final Map<Integer, Boolean> haken = new HashMap<Integer, Boolean>();

  /**
   * @param speicher der Speicher.
   */
  public EntwicklungListe(DepotSpeicher speicher)
  {
    this.speicher = speicher;
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    Composite huelle = Diagramme.huelle(parent);
    this.leiste = new ZeitLeiste(huelle, this.zeitraum, new java.util.function.Consumer<Zeitraum>()
    {
      public void accept(Zeitraum z)
      {
        zeitraum = z;
        gewaehlt = true;
        for (VerlaufDiagramm d : diagramme)
          d.setZeitraum(z);
        anpassen();
      }
    });
    this.sc = new ScrolledComposite(huelle, SWT.V_SCROLL);
    this.sc.setLayoutData(new GridData(GridData.FILL_BOTH));
    this.sc.setExpandHorizontal(true);
    this.sc.setExpandVertical(true);
    this.inner = new Composite(this.sc, SWT.NONE);
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 4;
    gl.marginHeight = 4;
    gl.verticalSpacing = 8;
    this.inner.setLayout(gl);
    this.sc.setContent(this.inner);
    this.sc.addListener(SWT.Resize, new Listener()
    {
      public void handleEvent(Event event)
      {
        anpassen();
      }
    });
  }

  /**
   * Setzt die Depots und zeichnet neu. Muss im Oberflaechen-Thread laufen.
   * @param liste die Depots.
   * @param gesamt true, wenn bei mehreren Depots eine Summenlinie oben stehen soll.
   */
  public void setze(List<Depot> liste, boolean gesamt)
  {
    this.depots = liste != null ? liste : new ArrayList<Depot>();
    this.mitGesamt = gesamt;
    aktualisiere();
  }

  /**
   * Liest die Staende neu und zeichnet alle Diagramme. Muss im Oberflaechen-Thread laufen.
   */
  public void aktualisiere()
  {
    if (this.inner == null || this.inner.isDisposed())
      return;
    for (Control c : this.inner.getChildren())
      c.dispose();
    this.diagramme.clear();

    List<String> namen = new ArrayList<String>();
    List<Integer> ids = new ArrayList<Integer>();
    List<Entwicklung> entw = new ArrayList<Entwicklung>();
    try
    {
      for (Depot d : this.depots)
      {
        Entwicklung e = this.speicher.entwicklung(d.getId());
        if (e.getPunkte().size() == 0)
          continue;
        namen.add(d.getName());
        ids.add(Integer.valueOf(d.getId()));
        entw.add(e);
      }
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read states for chart", e);
      hinweis("Die gespeicherten St\u00e4nde konnten nicht gelesen werden.");
      fertig();
      return;
    }

    if (entw.size() == 0)
    {
      hinweis(this.depots.size() > 1 ? "Noch kein Depot hat gespeicherte St\u00e4nde. Mit \"Abrufen und speichern\" entsteht der erste."
          : "Noch kein gespeicherter Stand. Mit \"Abrufen und speichern\" entsteht der erste.");
      fertig();
      return;
    }

    // Solange niemand einen Zeitraum gewaehlt hat: gibt es im Zeitraum nirgends zwei Punkte, dann alles zeigen.
    if (!this.gewaehlt && this.zeitraum != Zeitraum.ALLES)
    {
      boolean genug = false;
      for (Entwicklung e : entw)
      {
        if (VerlaufDiagramm.ausschnitt(e.getPunkte(), this.zeitraum).size() >= 2)
          genug = true;
      }
      if (!genug)
      {
        this.zeitraum = Zeitraum.ALLES;
        this.leiste.setze(Zeitraum.ALLES);
      }
    }

    int hoehe = (entw.size() == 1 && !this.mitGesamt) ? Math.max(260, this.sc.getClientArea().height - 16) : 250;
    if (this.mitGesamt && entw.size() > 1)
    {
      Leistung leistung = new Leistung(ids, namen, entw);
      leistungsDiagramm(leistung, hoehe);
      List<List<Punkt>> alle = new ArrayList<List<Punkt>>();
      int ohne = 0;
      for (Entwicklung e : entw)
      {
        alle.add(e.getPunkte());
        ohne += e.getTageOhneKurs();
      }
      diagramm("Gesamt \u2013 Summe aller Depots (Euro, jeweils letzter bekannter Wert)",
          ohne, "Gesamt", Verlauf.gesamt(alle), 0, hoehe, leistung);
    }
    for (int i = 0; i < entw.size(); ++i)
    {
      Entwicklung e = entw.get(i);
      diagramm(namen.get(i) + " (Euro)", e.getTageOhneKurs(), namen.get(i), e.getPunkte(), i + 1, hoehe, null);
    }
    fertig();
  }

  /**
   * Die Performance der Depots: je Depot der Index (nur Kursveraenderung der gehaltenen Papiere) und der Index aller Depots
   * zusammen, beides ueber die ganze Zeit; aus dem Index entsteht je Zeitraum die Prozentreihe.
   */
  private static final class Leistung
  {
    private final List<Integer> ids = new ArrayList<Integer>();
    private final List<String> namen = new ArrayList<String>();
    private final List<Integer> farben = new ArrayList<Integer>();
    private final List<List<Punkt>> indizes = new ArrayList<List<Punkt>>();
    private final List<List<Punkt>> werte = new ArrayList<List<Punkt>>();
    private final List<String> ohne = new ArrayList<String>();
    private final List<Punkt> gesamt;
    private final Date ende;

    Leistung(List<Integer> alleIds, List<String> alleNamen, List<Entwicklung> entw)
    {
      Date letzter = null;
      for (int i = 0; i < entw.size(); ++i)
      {
        Entwicklung e = entw.get(i);
        List<Punkt> index = Performance.index(e.getPunkte(), e.getAufteilung());
        if (index.size() == 0)
        {
          this.ohne.add(alleNamen.get(i));
          continue;
        }
        List<Punkt> w = new ArrayList<Punkt>();
        for (Punkt p : index)
          w.add(new Punkt(p.getTag(), e.getAufteilung().summe(p.getTag(), null)));
        this.ids.add(alleIds.get(i));
        this.namen.add(alleNamen.get(i));
        this.farben.add(Integer.valueOf(i + 1));
        this.indizes.add(index);
        this.werte.add(w);
        Date t = index.get(index.size() - 1).getTag();
        if (letzter == null || t.after(letzter))
          letzter = t;
      }
      this.ende = letzter;
      this.gesamt = Performance.gesamt(this.indizes, this.werte);
    }

    /** @return true, wenn es wenigstens ein Depot mit Performance gibt. */
    boolean gibt()
    {
      return this.indizes.size() > 0;
    }

    /** @return der Anfang des Zeitraums, gerechnet vom letzten Tag aller Reihen; null fuer alles. */
    Date von(Zeitraum z)
    {
      return z != null ? z.von(this.ende) : null;
    }

    /** @return true, wenn das Depot im Gesamtwert unter einem Prozent liegt. */
    boolean klein(int i)
    {
      BigDecimal summe = BigDecimal.ZERO;
      for (List<Punkt> w : this.werte)
        summe = summe.add(w.get(w.size() - 1).getWert());
      if (summe.signum() <= 0)
        return false;
      BigDecimal mein = this.werte.get(i).get(this.werte.get(i).size() - 1).getWert();
      return mein.divide(summe, 6, java.math.RoundingMode.HALF_UP).compareTo(KLEIN) < 0;
    }

    /** @return die Zeile unter dem Gesamt-Diagramm in Euro fuer den Zeitraum. */
    String zeile(Zeitraum z)
    {
      List<Punkt> p = Performance.prozent(this.gesamt, von(z));
      BigDecimal v = Performance.veraenderung(p);
      if (v == null)
        return "Performance aller Depots in diesem Zeitraum nicht berechenbar: weniger als zwei Tage mit Bestand und Kurs. "
            + "Einen l\u00e4ngeren Zeitraum w\u00e4hlen.";
      return VerlaufDiagramm.tag(p.get(0).getTag()) + " bis " + VerlaufDiagramm.tag(p.get(p.size() - 1).getTag())
          + ": Performance " + DepotView.vorzeichen(v) + " % (nur Kursver\u00e4nderung der gehaltenen Papiere, "
          + "K\u00e4ufe und Verk\u00e4ufe z\u00e4hlen nicht)";
    }
  }

  private boolean an(Integer schluessel, boolean standard)
  {
    Boolean b = this.haken.get(schluessel);
    return b != null ? b.booleanValue() : standard;
  }

  /** Das Performance-Diagramm in Prozent mit einem Haekchen je Linie. */
  private void leistungsDiagramm(final Leistung l, int hoehe)
  {
    if (!l.gibt())
    {
      hinweis("Performance: kein Depot hat Positionen mit bekanntem Bestand und Kurs. Dann gibt es keine Prozent-Linie.");
      return;
    }
    try
    {
      Composite huelle = new Composite(this.inner, SWT.NONE);
      GridLayout hl = new GridLayout(1, false);
      hl.marginWidth = 0;
      hl.marginHeight = 0;
      hl.verticalSpacing = 2;
      huelle.setLayout(hl);
      huelle.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

      Label erklaerung = new Label(huelle, SWT.WRAP);
      GridData eg = new GridData(GridData.FILL_HORIZONTAL);
      eg.widthHint = 300;
      erklaerung.setLayoutData(eg);
      String text = "Jede Linie beginnt am Anfang des gew\u00e4hlten Zeitraums bei 0 %. Gez\u00e4hlt wird nur die Kursver\u00e4nderung der "
          + "gehaltenen Papiere: K\u00e4ufe, Verk\u00e4ufe und neu hinzugekommene Depots z\u00e4hlen nicht als Gewinn. Dividenden, Zinsen, "
          + "Bargeld, Aktiensplits und Papiere ohne bekannten Bestand sind nicht ber\u00fccksichtigt.";
      if (l.ohne.size() > 0)
      {
        StringBuilder sb = new StringBuilder(text);
        sb.append(" Ohne Linie (keine Position mit bekanntem Bestand und Kurs): ");
        for (int i = 0; i < l.ohne.size(); ++i)
          sb.append(i > 0 ? ", " : "").append(l.ohne.get(i));
        sb.append('.');
        text = sb.toString();
      }
      erklaerung.setText(text);

      final Composite reihe = new Composite(huelle, SWT.NONE);
      GridLayout rl = new GridLayout(l.ids.size() + 1, false);
      rl.marginWidth = 4;
      rl.marginHeight = 0;
      reihe.setLayout(rl);
      reihe.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

      final VerlaufDiagramm d = new VerlaufDiagramm(false, this.zeitraum);
      boolean abgewaehlt = false;
      kaestchen(reihe, "Gesamt", an(GESAMT, true), GESAMT, d,
          "Zeigt oder verbirgt die Linie f\u00fcr alle Depots zusammen.");
      for (int i = 0; i < l.ids.size(); ++i)
      {
        boolean klein = l.klein(i);
        abgewaehlt |= klein && this.haken.get(l.ids.get(i)) == null;
        kaestchen(reihe, l.namen.get(i), an(l.ids.get(i), !klein), l.ids.get(i), d,
            "Zeigt oder verbirgt die Linie dieses Depots. Depots mit weniger als 1 % vom Gesamtwert sind zun\u00e4chst abgew\u00e4hlt.");
      }
      if (abgewaehlt)
      {
        Label k = new Label(huelle, SWT.WRAP);
        GridData kg = new GridData(GridData.FILL_HORIZONTAL);
        kg.widthHint = 300;
        k.setLayoutData(kg);
        k.setText("Depots mit weniger als 1 % vom Gesamtwert sind zun\u00e4chst abgew\u00e4hlt; mit dem H\u00e4kchen zuschalten.");
      }

      d.setHoehe(hoehe);
      d.paint(huelle);
      final int[] schwarz = new int[] {0x20, 0x20, 0x20};
      d.setLieferant(new VerlaufDiagramm.Lieferant()
      {
        public VerlaufDiagramm.Daten liefere(Zeitraum z)
        {
          Date von = l.von(z);
          List<VerlaufDiagramm.Linie> linien = new ArrayList<VerlaufDiagramm.Linie>();
          if (an(GESAMT, true))
          {
            List<Punkt> p = Performance.prozent(l.gesamt, von);
            if (p.size() > 0)
              linien.add(new VerlaufDiagramm.Linie("Gesamt", p, schwarz, false));
          }
          for (int i = 0; i < l.ids.size(); ++i)
          {
            if (!an(l.ids.get(i), !l.klein(i)))
              continue;
            List<Punkt> p = Performance.prozent(l.indizes.get(i), von);
            if (p.size() > 0)
              linien.add(new VerlaufDiagramm.Linie(l.namen.get(i), p, Diagramme.farbe(l.farben.get(i).intValue()), false));
          }
          String t = "Performance in Prozent seit Beginn des Zeitraums (nur Kursver\u00e4nderung, ohne K\u00e4ufe und Verk\u00e4ufe)";
          if (linien.size() == 0)
            t += " \u2013 keine Linie gew\u00e4hlt oder im Zeitraum keine Punkte";
          return new VerlaufDiagramm.Daten(t, linien, null);
        }
      });
      this.diagramme.add(d);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build performance chart", e);
    }
  }

  private Button kaestchen(Composite reihe, String text, boolean an, final Integer schluessel, final VerlaufDiagramm d, String hilfe)
  {
    final Button b = new Button(reihe, SWT.CHECK);
    b.setText(text);
    b.setSelection(an);
    HilfeButton.setze(b, hilfe);
    b.addSelectionListener(new SelectionAdapter()
    {
      public void widgetSelected(SelectionEvent e)
      {
        haken.put(schluessel, Boolean.valueOf(b.getSelection()));
        d.aktualisiere();
      }
    });
    return b;
  }

  private void diagramm(final String titel, final int ohneKurs, final String name, final List<Punkt> punkte, int farbe, int hoehe,
      final Leistung leistung)
  {
    try
    {
      final int[] f = farbe == 0 ? new int[] {0x20, 0x20, 0x20} : Diagramme.farbe(farbe);
      final String art = leistung == null ? ART : null;
      VerlaufDiagramm d = new VerlaufDiagramm(false, this.zeitraum);
      d.setHoehe(hoehe);
      d.paint(this.inner);
      d.setLieferant(new VerlaufDiagramm.Lieferant()
      {
        public VerlaufDiagramm.Daten liefere(Zeitraum z)
        {
          List<Punkt> p = VerlaufDiagramm.ausschnitt(punkte, z);
          String t = titel;
          if (ohneKurs > 0)
            t += " \u2013 " + ohneKurs + (ohneKurs == 1 ? " Tag" : " Tage") + " ohne vollst\u00e4ndige Kurse nicht dargestellt";
          if (p.size() < 2)
            t += punkte.size() < 2 ? " \u2013 erst ein Stand gespeichert, die kurze Strecke zeigt nur seine Lage; eine Linie gibt es ab dem zweiten Stand"
                : " \u2013 im Zeitraum weniger als zwei Punkte, einen l\u00e4ngeren Zeitraum w\u00e4hlen";
          List<VerlaufDiagramm.Linie> l = new ArrayList<VerlaufDiagramm.Linie>();
          l.add(new VerlaufDiagramm.Linie(name, p, f, false));
          return new VerlaufDiagramm.Daten(t, l, art, leistung != null ? leistung.zeile(z) : null);
        }
      });
      this.diagramme.add(d);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build development chart", e);
    }
  }

  private void hinweis(String text)
  {
    Label l = new Label(this.inner, SWT.WRAP);
    GridData gd = new GridData(GridData.FILL_HORIZONTAL);
    gd.widthHint = 300;
    l.setLayoutData(gd);
    l.setText(text);
  }

  private void fertig()
  {
    this.inner.layout(true, true);
    anpassen();
  }

  private void anpassen()
  {
    if (this.sc == null || this.sc.isDisposed() || this.inner == null || this.inner.isDisposed())
      return;
    Rectangle r = this.sc.getClientArea();
    this.sc.setMinHeight(this.inner.computeSize(Math.max(100, r.width), SWT.DEFAULT).y);
  }
}

package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import de.willuhn.jameica.gui.Part;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Anlageklasse;
import hibiscus.depot.model.Aufteilung;
import hibiscus.depot.model.Entwicklung;
import hibiscus.depot.model.Klassen;
import hibiscus.depot.model.Kurs;
import hibiscus.depot.model.Auswertung;
import hibiscus.depot.model.Position;
import hibiscus.depot.model.Punkt;
import hibiscus.depot.model.Stillhalter;
import hibiscus.depot.model.Verlauf;
import hibiscus.depot.model.WaehrungsBetrag;
import hibiscus.depot.model.Zeitraum;
import hibiscus.depot.store.DepotSpeicher;

/**
 * Der Reiter "Verteilung", von oben nach unten: der Verlauf des Gesamtdepots (gefuellt, mit Zeitraum-Leiste), in der Mitte links die
 * Torte und rechts die Liste, unten der Kursverlauf.
 * <p>
 * Die Liste hat zwei Ebenen. Zuerst zeigt sie die Anlageklassen (Bargeld, ETFs/Fonds, Aktien, Anleihen, Krypto, Optionsscheine, Optionen,
 * Sonstiges, Nicht zugeordnet) mit ihren Summen; ein Doppelklick auf eine Klasse oeffnet ihre Papiere, "Zurueck" geht wieder hinaus,
 * "Alle Papiere" zeigt alle Papiere nach Klassen sortiert. Die Torte zeigt jeweils die Zeilen der Liste, aber nur mit den angekreuzten
 * Papieren: Wer ein Papier oder eine Klasse abhakt, nimmt es aus der Torte (die Prozente beziehen sich dann auf die Rest-Torte, die
 * Farben der Zeilen bleiben). Gibt es nur eine Klasse, steht gleich die Liste der Papiere da.
 * <p>
 * Ein Klick auf eine Zeile oder auf eine Scheibe waehlt sie: Die Zeile ist markiert, die Scheibe herausgerueckt, und unten steht der Kurs
 * des Papiers in seiner eigenen Einheit, mit dem Einstandskurs als waagerechter Linie, wenn er in derselben Einheit vorliegt. Bei einer
 * Klasse steht unten der Vergleich ihrer Papiere. Mit den Haekchen waehlt man, was zaehlt; zuerst ist alles angekreuzt. Die Haekchen
 * steuern die Torte und beide Kurven: Unten stehen die angekreuzten Papiere im Vergleich (jede Linie am Anfang des Zeitraums auf 100), oben der Gesamtwert
 * nur aus den angekreuzten Papieren, an den Tagen, an denen die Positionen bekannt sind. Das sind reine Verlaeufe, keine Renditen: Kaeufe und
 * Verkaeufe sind oben eingerechnet, unten nicht. Fehlende Kurse werden nicht ergaenzt.
 * <p>
 * Die Klasse eines Papiers kommt aus den Quellen (Export der Bank, Bericht von Interactive Brokers, Yahoo); wo keine sie nennt, steht das
 * Papier unter "Nicht zugeordnet", und der Benutzer kann es unten selbst zuordnen.
 */
public class VerteilungTab implements Part
{
  /** Beginn der Kennung einer Klassenzeile (keine ISIN kann so beginnen). */
  private final static String KLASSE_KENNUNG = "Klasse ";

  /** Eine Zeile der Liste: ein Papier oder eine Anlageklasse. */
  static class Eintrag
  {
    /** Kennung der Zeile: ISIN (sonst Name) eines Papiers, bei einer Klasse "Klasse " und der Name. */
    private final String isin;
    /** Schluessel des Papiers ueber alle Depots (siehe {@link Klassen#schluessel(Position)}); bei einer Klasse null. */
    private final String schluessel;
    /** Schluessel, unter dem die Kurse des Papiers gespeichert sind (bei Papieren ohne ISIN aus dem Namen). */
    private final String kursSchluessel;
    private final String name;
    private final boolean anleihe;
    private final BigDecimal anteil;
    private final BigDecimal gewinnProzent;
    private final BigDecimal einstandskurs;
    private final String einstandEinheit;
    private final Anlageklasse klasse;
    /** Die Position (bei einer Klasse die Summenzeile), aus der die Torte gezeichnet wird. */
    private final Position pos;
    private final Klassen.Gruppe gruppe;
    /** Farbe in Liste und Torte (Rang nach Wert unter den gezeigten Zeilen); -1, wenn die Zeile nicht gezeigt wird. */
    private int farbe = -1;
    /** Farbe, wenn die Zeile nicht gezeigt wird: Rang nach Wert unter allen Papieren. */
    private int farbeAlle = 0;

    private Eintrag(Position p)
    {
      this.isin = p.getIsin() != null && p.getIsin().length() > 0 ? p.getIsin() : p.getName();
      this.schluessel = Klassen.schluessel(p);
      this.kursSchluessel = Kurs.schluessel(p.getIsin(), p.getName());
      this.name = p.getName() != null && p.getName().length() > 0 ? p.getName() : p.getIsin();
      this.anleihe = "Nennwert".equals(p.getBestandsart()) || "%".equals(p.getKursEinheit());
      this.anteil = p.getAnteil();
      this.gewinnProzent = p.getGewinnProzent();
      this.einstandskurs = p.getEinstandskurs();
      this.einstandEinheit = p.getEinstandEinheit();
      this.klasse = Klassen.klasseVon(p);
      this.pos = p;
      this.gruppe = null;
    }

    private Eintrag(Klassen.Gruppe g)
    {
      Position s = g.getSumme();
      this.isin = KLASSE_KENNUNG + g.getKlasse().getName();
      this.schluessel = null;
      this.kursSchluessel = null;
      this.name = g.getKlasse().getName() + " (" + g.getPapiere().size() + ")";
      this.anleihe = false;
      this.anteil = s.getAnteil();
      this.gewinnProzent = s.getGewinnProzent();
      this.einstandskurs = null;
      this.einstandEinheit = null;
      this.klasse = g.getKlasse();
      // Fuer die Torte: Kennung "Klasse ..." und der Name der Klasse
      Position tp = new Position();
      tp.setIsin(this.isin);
      tp.setName(g.getKlasse().getName());
      tp.setWert(s.getWert());
      tp.setWertWaehrung(s.getWertWaehrung());
      this.pos = tp;
      this.gruppe = g;
    }

    private boolean istKlasse()
    {
      return this.gruppe != null;
    }

    /** @return der Bestand als Text (bei Anleihen mit dem Zusatz Nom. fuer den Nennwert); leer bei einer Klasse oder ohne Bestand. */
    private String bestandText()
    {
      if (istKlasse() || this.pos.getStueck() == null)
        return "";
      return DepotView.ZahlFormatter.zahl(this.pos.getStueck(), 4) + ("Nennwert".equals(this.pos.getBestandsart()) ? " Nom." : "");
    }

    /** @return der Kurs in Euro als Text; leer bei Anleihen (Prozent) und wenn er nicht bekannt ist (kein Wechselkurs: nichts geschaetzt). */
    private String kursText()
    {
      BigDecimal k = istKlasse() ? null : this.pos.getKursInEuro();
      return k != null ? DepotView.ZahlFormatter.zahl(k, 4) : "";
    }

    /** @return der Kurs, wie er notiert ist, zum Beispiel "104,50 USD" oder "98,50 %" bei Anleihen; leer bei Euro-Papieren. */
    private String kursOriginalText()
    {
      WaehrungsBetrag k = istKlasse() ? null : this.pos.getKursOriginal();
      return k != null ? DepotView.ZahlFormatter.zahl(k.getZahl(), 4) + " " + k.getWaehrung() : "";
    }

    /** @return der Wert in Euro als Text (bei einer Klasse die Summe); leer, wenn er nicht bekannt ist. */
    private String wertText()
    {
      return this.pos.getWert() != null ? DepotView.ZahlFormatter.zahl(this.pos.getWert(), 2) : "";
    }

    /** @return der Wert in der Handelswaehrung, zum Beispiel "5.225,00 USD"; leer bei Euro-Papieren und wenn er nicht bekannt ist. */
    private String wertOriginalText()
    {
      WaehrungsBetrag w = istKlasse() ? null : this.pos.getWertOriginal();
      return w != null ? DepotView.ZahlFormatter.zahl(w.getZahl(), 2) + " " + w.getWaehrung() : "";
    }
  }

  /** Liefert die Entwicklung der Depots, aus denen der Gesamtverlauf oben entsteht. */
  public interface Gesamtverlauf
  {
    /**
     * @return die Entwicklung je Depot; bei mehreren Depots ist der Gesamtverlauf die Summe.
     * @throws Exception
     */
    List<Entwicklung> liefere() throws Exception;
  }

  /** Die Spalten der Liste; Kurs und Wert gibt es in Euro und in der Handelswaehrung des Papiers (Original), die leeren blendet die Liste aus. */
  private final static String[] SPALTEN = {"Papier", "Bestand", "Kurs (\u20ac)", "Kurs (Orig.)", "Wert (\u20ac)", "Wert (Orig.)", "Anteil", "G/V", "Klasse"};
  private final static int[] BREITEN = {200, 85, 90, 100, 100, 110, 140, 75, 100};
  private final static int SP_BESTAND = 1;
  private final static int SP_KURS = 2;
  private final static int SP_KURS_ORIG = 3;
  private final static int SP_WERT = 4;
  private final static int SP_WERT_ORIG = 5;
  private final static int SP_ANTEIL = 6;
  private final static int SP_GV = 7;
  private final static int SP_KLASSE = 8;
  private final static int[] GRAU = {0x60, 0x60, 0x60};
  private final static String ART_GESAMT = "Wert\u00e4nderung einschlie\u00dflich K\u00e4ufe und Verk\u00e4ufe";

  private final DepotSpeicher speicher;
  /** false: kein Kursverlauf einzelner Papiere (zum Beispiel bei Interactive Brokers, dort sind die Kurse in Dollar). */
  private final boolean mitKursverlauf;
  private final TortePart torte = new TortePart();
  /** Die verkauften Optionen der zuletzt gesetzten Positionen (Stillhalter-Information). */
  private List<Stillhalter.Eintrag> stillhalter = new ArrayList<Stillhalter.Eintrag>();
  private Button stillKnopf;
  private final VerlaufDiagramm gesamtDiagramm = new VerlaufDiagramm(true, Zeitraum.JAHRESBEGINN);
  private final VerlaufDiagramm kursDiagramm = new VerlaufDiagramm(true, Zeitraum.JAHR);
  /** Alle Papiere, nach Klasse und Wert sortiert. */
  private final List<Eintrag> papiere = new ArrayList<Eintrag>();
  /** Eine Zeile je Klasse, in der Reihenfolge der Klassen. */
  private final List<Eintrag> klassen = new ArrayList<Eintrag>();
  /** Was die Liste gerade zeigt: die Klassen oder Papiere. */
  private final List<Eintrag> zeilen = new ArrayList<Eintrag>();
  /** Die Papiere ohne Haekchen (Schluessel); zuerst ist alles angekreuzt. */
  private final Set<String> abgewaehlt = new HashSet<String>();
  private final List<Image> bilder = new ArrayList<Image>();
  private Collection<Kurs> kurse = new ArrayList<Kurs>();
  /** true: die Liste zeigt die Klassen (wenn es mehrere gibt), false: die Papiere. */
  private boolean klassenEbene = true;
  /** Die geoeffnete Klasse, wenn die Liste ihre Papiere zeigt; null: alle Papiere. */
  private Anlageklasse offeneKlasse = null;
  /** Die Zeile, die zuletzt angeklickt wurde (Kennung); null, solange keine gewaehlt ist. */
  private String fokus = null;
  /** true, wenn unten die angekreuzten Papiere stehen, false, wenn die angeklickte Zeile. */
  private boolean vergleich = false;
  private double maxAnteil = 0d;
  private Table tabelle = null;
  private boolean umschalten = false;
  private Button zurueckKnopf = null;
  private Button allePapiereKnopf = null;
  private Label pfadText = null;
  private Combo klassenWahl = null;
  private Button zuordnenKnopf = null;
  private Label zuordnenMeldung = null;
  private final List<Anlageklasse> wahlKlassen = new ArrayList<Anlageklasse>();
  private Runnable klassenListener = null;
  private Gesamtverlauf gesamtQuelle = null;
  private String gesamtTitel = "Gesamtdepot (Euro)";
  private List<Entwicklung> entwicklungen = new ArrayList<Entwicklung>();
  private List<Punkt> gesamtPunkte = new ArrayList<Punkt>();
  private int gesamtOhneKurs = 0;
  private int gesamtOhneAufteilung = 0;
  private String gesamtFehler = null;

  /**
   * @param speicher der Speicher, aus dem die gespeicherten Kurse kommen.
   */
  public VerteilungTab(DepotSpeicher speicher)
  {
    this(speicher, true);
  }

  /**
   * @param speicher der Speicher, aus dem die gespeicherten Kurse kommen.
   * @param mitKursverlauf true, wenn unten der Kursverlauf der Papiere stehen soll; false zeigt nur den Gesamtverlauf, die Torte und die Liste.
   */
  public VerteilungTab(DepotSpeicher speicher, boolean mitKursverlauf)
  {
    this.speicher = speicher;
    this.mitKursverlauf = mitKursverlauf;
    for (Anlageklasse k : Anlageklasse.values())
    {
      // Bargeld ist keine Klasse fuer ein Papier: Es steht in keinem Diagramm, ein Papier mit dieser Klasse verschwaende daraus.
      if (!k.istUnbekannt() && k != Anlageklasse.BARGELD)
        this.wahlKlassen.add(k);
    }
  }

  /**
   * Legt fest, was nach einer Zuordnung von Hand geschieht: Die Klasse eines Papiers steckt in den geladenen Positionen, deshalb
   * muss der Besitzer des Reiters sie neu laden und mit {@link #setze(List)} wieder hereingeben.
   * @param listener wird nach dem Speichern der Zuordnung aufgerufen; darf null sein.
   */
  public void setKlassenListener(Runnable listener)
  {
    this.klassenListener = listener;
  }

  /**
   * @see de.willuhn.jameica.gui.Part#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    // Drei Teile untereinander: Gesamtverlauf, Torte mit Liste, Kursverlauf.
    SashForm sash = new SashForm(parent, SWT.VERTICAL);
    sash.setLayoutData(new GridData(GridData.FILL_BOTH));

    // ---- oben: Gesamtverlauf
    this.gesamtDiagramm.paint(Diagramme.huelle(sash));
    this.gesamtDiagramm.setLieferant(new VerlaufDiagramm.Lieferant()
    {
      public VerlaufDiagramm.Daten liefere(Zeitraum z)
      {
        return gesamtDaten(z);
      }
    });

    // ---- Mitte: Torte links, Liste rechts
    SashForm mitte = new SashForm(Diagramme.huelle(sash), SWT.HORIZONTAL);
    mitte.setLayoutData(new GridData(GridData.FILL_BOTH));
    Composite tortenFeld = Diagramme.huelle(mitte);
    this.torte.setLegende(false);
    this.torte.setMindesthoehe(150);
    this.torte.setAuswahlListener(new java.util.function.Consumer<String>()
    {
      public void accept(String isin)
      {
        zeigeNur(isin);
      }
    });
    this.torte.paint(tortenFeld);

    Composite liste = Diagramme.huelle(mitte);
    this.pfadText = new Label(liste, SWT.NONE);
    this.pfadText.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    this.tabelle = new Table(liste, (this.mitKursverlauf ? SWT.CHECK : SWT.NONE) | SWT.FULL_SELECTION | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL | SWT.SINGLE);
    this.tabelle.setLayoutData(new GridData(GridData.FILL_BOTH));
    this.tabelle.setHeaderVisible(true);
    this.tabelle.setData(Tabellen.FEST, Boolean.TRUE);
    for (int i = 0; i < SPALTEN.length; ++i)
      spalte(SPALTEN[i], i == 0 ? 200 : BREITEN[i], i >= 1 && i <= SP_WERT_ORIG ? SWT.RIGHT : SWT.NONE);
    this.tabelle.addListener(SWT.Resize, new Listener()
    {
      public void handleEvent(Event event)
      {
        spaltenbreite();
      }
    });
    this.tabelle.addListener(SWT.PaintItem, new Listener()
    {
      public void handleEvent(Event event)
      {
        zeichneAnteil(event);
      }
    });
    this.tabelle.addListener(SWT.Selection, new Listener()
    {
      public void handleEvent(Event event)
      {
        if (umschalten || !(event.item instanceof TableItem) || !(event.item.getData() instanceof Eintrag))
          return;
        TableItem it = (TableItem) event.item;
        Eintrag e = (Eintrag) it.getData();
        if (event.detail == SWT.CHECK)
        {
          // Haekchen: das Papier (bei einer Klasse alle ihre Papiere) zaehlt oder nicht.
          haekchenGeaendert(e, it.getChecked());
        }
        else
        {
          // Klick auf die Zeile: diese Zeile unten zeigen.
          fokus = e.isin;
          vergleich = false;
          auswahlGeaendert();
        }
      }
    });
    Listener oeffnen = new Listener()
    {
      public void handleEvent(Event event)
      {
        TableItem it = null;
        if (event.type == SWT.MouseDoubleClick)
          it = tabelle.getItem(new Point(event.x, event.y));
        else if (tabelle.getSelectionCount() > 0)
          it = tabelle.getSelection()[0];
        if (it != null && it.getData() instanceof Eintrag && ((Eintrag) it.getData()).istKlasse())
          oeffneKlasse(((Eintrag) it.getData()).klasse);
      }
    };
    this.tabelle.addListener(SWT.MouseDoubleClick, oeffnen);
    this.tabelle.addListener(SWT.DefaultSelection, oeffnen);
    this.tabelle.addDisposeListener(new DisposeListener()
    {
      public void widgetDisposed(DisposeEvent e)
      {
        bilderFreigeben();
      }
    });

    Composite knoepfe = new Composite(liste, SWT.NONE);
    GridLayout kl = new GridLayout(this.mitKursverlauf ? 6 : 4, false);
    kl.marginWidth = 0;
    kl.marginHeight = 2;
    knoepfe.setLayout(kl);
    knoepfe.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    this.zurueckKnopf = new Button(knoepfe, SWT.PUSH);
    this.zurueckKnopf.setText("Zur\u00fcck");
    HilfeButton.setze(this.zurueckKnopf, "Zur\u00fcck zur Liste der Anlageklassen.");
    this.zurueckKnopf.addSelectionListener(new SelectionAdapter()
    {
      public void widgetSelected(SelectionEvent e)
      {
        zurueck();
      }
    });
    this.allePapiereKnopf = new Button(knoepfe, SWT.PUSH);
    this.allePapiereKnopf.setText("Alle Papiere");
    HilfeButton.setze(this.allePapiereKnopf, "Zeigt alle Papiere des Depots in einer Liste, ohne Anlageklassen.");
    this.allePapiereKnopf.addSelectionListener(new SelectionAdapter()
    {
      public void widgetSelected(SelectionEvent e)
      {
        alleAnzeigen();
      }
    });
    if (this.mitKursverlauf)
    {
      Button alle = new Button(knoepfe, SWT.PUSH);
      alle.setText("Alle ankreuzen");
      HilfeButton.setze(alle, "Hakt alle Zeilen an: Torte und beide Kurven zeigen dann alles.");
      alle.addSelectionListener(new SelectionAdapter()
      {
        public void widgetSelected(SelectionEvent e)
        {
          alleWaehlen(true);
        }
      });
      Button keine = new Button(knoepfe, SWT.PUSH);
      keine.setText("Keine");
      HilfeButton.setze(keine, "Nimmt alle Haken weg: Torte und Kurven bleiben leer, bis du wieder etwas ankreuzt.");
      keine.addSelectionListener(new SelectionAdapter()
      {
        public void widgetSelected(SelectionEvent e)
        {
          alleWaehlen(false);
        }
      });
    }
    this.stillKnopf = new Button(knoepfe, SWT.PUSH);
    HilfeButton.setze(this.stillKnopf, "Zeigt die verkauften Optionen mit Strike und das Geld, das bei Aus\u00fcbung der Puts gebunden w\u00e4re. Nur zur Information; die Torte hier bleibt, wie sie ist.");
    this.stillKnopf.setText("Stillhalter\u2026");
    this.stillKnopf.setLayoutData(new GridData());
    this.stillKnopf.addSelectionListener(new SelectionAdapter()
    {
      public void widgetSelected(SelectionEvent e)
      {
        StillhalterFenster.zeige(stillhalter);
      }
    });
    stillhalterKnopfStatus();
    Label tipp = new Label(knoepfe, SWT.WRAP);
    tipp.setText(this.mitKursverlauf ? "Doppelklick \u00f6ffnet eine Klasse; H\u00e4kchen bestimmen Torte und beide Kurven." : "Doppelklick \u00f6ffnet eine Klasse.");
    tipp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    // Klasse eines Papiers von Hand zuordnen
    Composite zuordnen = new Composite(liste, SWT.NONE);
    GridLayout zl = new GridLayout(4, false);
    zl.marginWidth = 0;
    zl.marginHeight = 2;
    zuordnen.setLayout(zl);
    zuordnen.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    Label zl1 = new Label(zuordnen, SWT.NONE);
    zl1.setText("Klasse des gew\u00e4hlten Papiers:");
    this.klassenWahl = new Combo(zuordnen, SWT.READ_ONLY | SWT.DROP_DOWN);
    this.klassenWahl.add("automatisch");
    for (Anlageklasse k : this.wahlKlassen)
      this.klassenWahl.add(k.getName());
    this.klassenWahl.select(0);
    this.zuordnenKnopf = new Button(zuordnen, SWT.PUSH);
    this.zuordnenKnopf.setText("Zuordnen");
    HilfeButton.setze(this.zuordnenKnopf, "Legt die Klasse des markierten Papiers fest; sie gilt f\u00fcr das Papier in allen Depots. Mit \"automatisch\" gilt wieder die erkannte Klasse.");
    this.zuordnenKnopf.addSelectionListener(new SelectionAdapter()
    {
      public void widgetSelected(SelectionEvent e)
      {
        klasseZuordnen();
      }
    });
    this.zuordnenMeldung = new Label(zuordnen, SWT.NONE);
    this.zuordnenMeldung.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    mitte.setWeights(new int[] {26, 74});
    knopfStatus();

    // ---- unten: Kursverlauf
    if (!this.mitKursverlauf)
    {
      sash.setWeights(new int[] {45, 55});
      return;
    }
    this.kursDiagramm.paint(Diagramme.huelle(sash));
    this.kursDiagramm.setLieferant(new VerlaufDiagramm.Lieferant()
    {
      public VerlaufDiagramm.Daten liefere(Zeitraum z)
      {
        return kursDaten(z);
      }
    });

    sash.setWeights(new int[] {30, 34, 36});
  }

  private void spalte(String text, int breite, int ausrichtung)
  {
    TableColumn c = new TableColumn(this.tabelle, ausrichtung);
    c.setText(text);
    c.setWidth(breite);
  }

  /**
   * Blendet Spalten aus, in denen in keiner Zeile etwas steht (zum Beispiel Bestand und Kurs bei den Klassen, die Spalten in Original
   * ohne Papiere in Fremdwaehrung). Die Breite aendert sich nur, wenn eine Spalte neu erscheint oder verschwindet, damit
   * eine vom Benutzer verstellte Breite bleibt.
   * @param belegt je Spalte, ob in einer Zeile etwas steht.
   */
  private void spaltenAusblenden(boolean[] belegt)
  {
    for (int i = 1; i < this.tabelle.getColumnCount() && i < belegt.length; ++i)
    {
      TableColumn c = this.tabelle.getColumn(i);
      boolean zeigen = belegt[i] || i == SP_WERT || i == SP_ANTEIL || i == SP_GV || i == SP_KLASSE;
      if (zeigen && c.getWidth() == 0)
      {
        c.setWidth(BREITEN[i]);
        c.setResizable(true);
      }
      else if (!zeigen && c.getWidth() != 0)
      {
        c.setWidth(0);
        c.setResizable(false);
      }
    }
  }

  /** Die erste Spalte nimmt den Platz, den die anderen uebrig lassen. */
  private void spaltenbreite()
  {
    if (this.tabelle == null || this.tabelle.isDisposed() || this.tabelle.getColumnCount() < 2)
      return;
    int frei = this.tabelle.getClientArea().width;
    for (int i = 1; i < this.tabelle.getColumnCount(); ++i)
      frei -= this.tabelle.getColumn(i).getWidth();
    this.tabelle.getColumn(0).setWidth(Math.max(150, frei));
  }

  // ---------------------------------------------------------------- Daten

  /**
   * Setzt die Papiere, zeichnet Torte und Liste und liest die Kurse neu. Muss im Oberflaechen-Thread laufen. Was der Benutzer angekreuzt,
   * angeklickt oder geoeffnet hat, bleibt, solange das Papier oder die Klasse noch da ist.
   * @param positionen die Positionen, deren Verteilung gezeigt wird; ihre Klasse steht in {@link Position#getKlasse()}. Das Bargeld
   *        gehoert nicht dazu und wird, falls doch dabei, ausgelassen: Es steht in keinem Diagramm.
   */
  public void setze(List<Position> positionen)
  {
    this.stillhalter = Stillhalter.sammeln(positionen);
    stillhalterKnopfStatus();
    List<Position> sortiert = Klassen.ohneBargeld(positionen);
    // Nach Klasse, darin nach Kurswert absteigend, Positionen ohne Kurswert hinten.
    Klassen.sortiere(sortiert);
    this.papiere.clear();
    this.klassen.clear();
    for (Position p : sortiert)
      this.papiere.add(new Eintrag(p));
    for (Klassen.Gruppe g : Klassen.gruppiere(sortiert))
      this.klassen.add(new Eintrag(g));
    // Rang nach Wert unter allen Papieren: die Farbe, wenn eine Zeile nicht in der Liste steht
    List<Eintrag> nachWert = nachWert(this.papiere);
    for (int i = 0; i < nachWert.size(); ++i)
      nachWert.get(i).farbeAlle = i;
    // Was nicht mehr da ist, faellt aus der Auswahl.
    Set<String> da = new HashSet<String>();
    for (Eintrag e : this.papiere)
      da.add(e.schluessel);
    this.abgewaehlt.retainAll(da);
    if (this.offeneKlasse != null && !gibtKlasse(this.offeneKlasse))
    {
      this.offeneKlasse = null;
      this.klassenEbene = true;
    }
    aufbauen();
    neuZeichnen();
  }

  /**
   * Nimmt jede Auswahl zurueck (zum Beispiel nach einem Wechsel des Depots): alles angekreuzt, die Klassen oben, die erste Zeile gewaehlt.
   */
  public void zuruecksetzen()
  {
    this.abgewaehlt.clear();
    this.vergleich = false;
    this.fokus = null;
    this.klassenEbene = true;
    this.offeneKlasse = null;
  }

  private boolean gibtKlasse(Anlageklasse k)
  {
    for (Eintrag e : this.klassen)
    {
      if (e.klasse == k)
        return true;
    }
    return false;
  }

  /** Sortiert nach Wert absteigend, wie die Torte es tut; wer keinen Wert groesser 0 hat, kommt hinten. */
  private static List<Eintrag> nachWert(List<Eintrag> liste)
  {
    List<Eintrag> l = new ArrayList<Eintrag>(liste);
    Collections.sort(l, new Comparator<Eintrag>()
    {
      public int compare(Eintrag a, Eintrag b)
      {
        boolean aw = a.pos.getWert() != null && a.pos.getWert().signum() > 0;
        boolean bw = b.pos.getWert() != null && b.pos.getWert().signum() > 0;
        if (aw && bw)
          return b.pos.getWert().compareTo(a.pos.getWert());
        if (aw)
          return -1;
        if (bw)
          return 1;
        return 0;
      }
    });
    return l;
  }

  /** @return true, wenn die Liste gerade die Klassen zeigt. */
  private boolean zeigtKlassen()
  {
    return this.klassenEbene && this.klassen.size() > 1;
  }

  /** Legt fest, was die Liste zeigt, vergibt die Farben, zeichnet Torte und Liste neu. */
  private void aufbauen()
  {
    this.zeilen.clear();
    if (zeigtKlassen())
      this.zeilen.addAll(this.klassen);
    else
    {
      for (Eintrag e : this.papiere)
      {
        if (this.offeneKlasse == null || e.klasse == this.offeneKlasse)
          this.zeilen.add(e);
      }
    }
    for (Eintrag e : this.papiere)
      e.farbe = -1;
    for (Eintrag e : this.klassen)
      e.farbe = -1;
    List<Eintrag> nachWert = nachWert(this.zeilen);
    for (int i = 0; i < nachWert.size(); ++i)
      nachWert.get(i).farbe = i;
    this.maxAnteil = 0d;
    for (Eintrag e : this.zeilen)
    {
      if (e.anteil != null && e.anteil.doubleValue() > this.maxAnteil)
        this.maxAnteil = e.anteil.doubleValue();
    }
    // Ohne gueltige Zeile gilt die mit dem groessten Wert.
    boolean gueltig = false;
    for (Eintrag e : this.zeilen)
    {
      if (e.isin.equals(this.fokus))
        gueltig = true;
    }
    if (!gueltig)
      this.fokus = nachWert.size() > 0 ? nachWert.get(0).isin : null;
    torteAktualisieren();
    fuelleTabelle();
    knopfStatus();
  }

  /**
   * Zeichnet die Torte aus den angekreuzten Papieren: Ein Papier ohne Haekchen hat keine Scheibe, eine Klasse zaehlt nur mit ihren
   * angekreuzten Papieren (ohne Haekchen bei allen verschwindet sie). Die Farben bleiben die der Liste, auch wenn Scheiben wegfallen.
   * Die Prozente im Tooltip beziehen sich auf das, was die Torte zeigt.
   */
  private void torteAktualisieren()
  {
    List<TortePart.Stueck> stuecke = new ArrayList<TortePart.Stueck>();
    String waehrung = "";
    for (Eintrag e : this.zeilen)
    {
      BigDecimal wert;
      String w = e.pos.getWertWaehrung();
      if (e.istKlasse())
      {
        List<Position> angekreuzt = new ArrayList<Position>();
        for (Eintrag p : papiereDerKlasse(e.klasse))
        {
          if (!this.abgewaehlt.contains(p.schluessel))
            angekreuzt.add(p.pos);
        }
        wert = angekreuzt.size() > 0 ? Auswertung.summe(angekreuzt) : null;
        w = angekreuzt.size() > 0 ? Auswertung.waehrung(angekreuzt) : null;
      }
      else
        wert = this.abgewaehlt.contains(e.schluessel) ? null : e.pos.getWert();
      if (wert == null || wert.signum() <= 0)
        continue;
      if (w != null)
        waehrung = w;
      String name = e.pos.getName() != null && e.pos.getName().length() > 0 ? e.pos.getName() : e.pos.getIsin();
      String schluessel = e.pos.getIsin() != null && e.pos.getIsin().length() > 0 ? e.pos.getIsin() : e.pos.getName();
      stuecke.add(new TortePart.Stueck(name, schluessel, wert).setFarbe(e.farbe));
    }
    this.torte.setzeStuecke(stuecke, waehrung);
  }

  private Eintrag eintrag(String isin)
  {
    if (isin == null)
      return null;
    for (Eintrag e : this.zeilen)
    {
      if (e.isin.equals(isin))
        return e;
    }
    for (Eintrag e : this.papiere)
    {
      if (e.isin.equals(isin))
        return e;
    }
    return null;
  }

  // ---------------------------------------------------------------- Ebenen

  /** Oeffnet eine Klasse: Die Liste zeigt ihre Papiere. */
  private void oeffneKlasse(Anlageklasse k)
  {
    this.klassenEbene = false;
    this.offeneKlasse = k;
    this.vergleich = false;
    this.fokus = null;
    aufbauen();
    neuZeichnenKurs();
  }

  /** Geht aus einer Klasse hinaus: Die Liste zeigt wieder die Klassen. */
  private void zurueck()
  {
    Anlageklasse war = this.offeneKlasse;
    this.klassenEbene = true;
    this.offeneKlasse = null;
    this.vergleich = false;
    this.fokus = war != null ? KLASSE_KENNUNG + war.getName() : null;
    aufbauen();
    neuZeichnenKurs();
  }

  /** Zeigt alle Papiere, nach Klassen sortiert. */
  private void alleAnzeigen()
  {
    this.klassenEbene = false;
    this.offeneKlasse = null;
    this.vergleich = false;
    this.fokus = null;
    aufbauen();
    neuZeichnenKurs();
  }

  /** Der Knopf der Stillhalter-Information erscheint nur, wenn es verkaufte Optionen gibt. */
  private void stillhalterKnopfStatus()
  {
    if (this.stillKnopf == null || this.stillKnopf.isDisposed())
      return;
    boolean da = !this.stillhalter.isEmpty();
    GridData gd = (GridData) this.stillKnopf.getLayoutData();
    gd.exclude = !da;
    this.stillKnopf.setVisible(da);
    this.stillKnopf.getParent().layout(true);
  }

  private void knopfStatus()
  {
    boolean mehrere = this.klassen.size() > 1;
    if (this.zurueckKnopf != null && !this.zurueckKnopf.isDisposed())
      this.zurueckKnopf.setEnabled(mehrere && !zeigtKlassen());
    if (this.allePapiereKnopf != null && !this.allePapiereKnopf.isDisposed())
      this.allePapiereKnopf.setEnabled(mehrere && (zeigtKlassen() || this.offeneKlasse != null));
    if (this.pfadText != null && !this.pfadText.isDisposed())
    {
      String t;
      if (zeigtKlassen())
        t = "Anlageklassen";
      else if (this.offeneKlasse != null)
        t = "Anlageklassen \u203a " + this.offeneKlasse.getName();
      else
        t = mehrere ? "Alle Papiere, nach Klassen sortiert" : "Papiere";
      this.pfadText.setText(t);
    }
    klassenWahlAktualisieren();
  }

  // ---------------------------------------------------------------- Klasse von Hand

  /** Das Papier, das gerade gewaehlt ist, oder null (nichts gewaehlt oder eine Klasse). */
  private Eintrag gewaehltesPapier()
  {
    Eintrag e = eintrag(this.fokus);
    return e != null && !e.istKlasse() ? e : null;
  }

  private void klassenWahlAktualisieren()
  {
    if (this.klassenWahl == null || this.klassenWahl.isDisposed())
      return;
    Eintrag e = gewaehltesPapier();
    this.klassenWahl.setEnabled(e != null);
    this.zuordnenKnopf.setEnabled(e != null);
    if (this.zuordnenMeldung != null && !this.zuordnenMeldung.isDisposed())
      this.zuordnenMeldung.setText("");
    int index = 0;
    if (e != null && this.speicher != null)
    {
      try
      {
        Klassen.Zuordnung z = this.speicher.klassen().get(e.schluessel);
        if (z != null && z.istManuell())
          index = this.wahlKlassen.indexOf(z.getKlasse()) + 1;
        else
          index = 0;
      }
      catch (Exception ex)
      {
        Logger.error("hibiscus.depot: unable to read classes", ex);
      }
    }
    this.klassenWahl.select(Math.max(0, index));
  }

  private void klasseZuordnen()
  {
    Eintrag e = gewaehltesPapier();
    if (e == null)
      return;
    int i = this.klassenWahl.getSelectionIndex();
    Anlageklasse k = i <= 0 ? null : this.wahlKlassen.get(i - 1);
    try
    {
      this.speicher.klasseManuellSpeichern(e.schluessel, k);
    }
    catch (Exception ex)
    {
      Logger.error("hibiscus.depot: unable to save class", ex);
      this.zuordnenMeldung.setText("Nicht gespeichert: " + ex.getMessage());
      return;
    }
    if (this.klassenListener != null)
      this.klassenListener.run();
    else
      this.zuordnenMeldung.setText("Gespeichert, wirkt nach dem n\u00e4chsten Laden.");
  }

  // ---------------------------------------------------------------- Haekchen

  /** Ein Haekchen wurde gesetzt oder entfernt: bei einem Papier gilt es fuer das Papier, bei einer Klasse fuer alle ihre Papiere. */
  private void haekchenGeaendert(Eintrag e, boolean an)
  {
    List<Eintrag> betroffen = new ArrayList<Eintrag>();
    if (e.istKlasse())
      betroffen.addAll(papiereDerKlasse(e.klasse));
    else
      betroffen.add(e);
    for (Eintrag p : betroffen)
    {
      if (an)
        this.abgewaehlt.remove(p.schluessel);
      else
        this.abgewaehlt.add(p.schluessel);
    }
    this.vergleich = true;
    haekchenSetzen();
    torteAktualisieren();
    gesamtNeu();
    auswahlGeaendert();
  }

  private List<Eintrag> papiereDerKlasse(Anlageklasse k)
  {
    List<Eintrag> l = new ArrayList<Eintrag>();
    for (Eintrag p : this.papiere)
    {
      if (p.klasse == k)
        l.add(p);
    }
    return l;
  }

  private void alleWaehlen(boolean an)
  {
    this.abgewaehlt.clear();
    if (!an)
    {
      for (Eintrag e : this.papiere)
        this.abgewaehlt.add(e.schluessel);
    }
    this.vergleich = true;
    haekchenSetzen();
    torteAktualisieren();
    gesamtNeu();
    auswahlGeaendert();
  }

  /** @return 0: kein Papier der Klasse angekreuzt, 1: alle, 2: einige. */
  private int haekchenZustand(Eintrag e)
  {
    if (!e.istKlasse())
      return this.abgewaehlt.contains(e.schluessel) ? 0 : 1;
    int an = 0;
    int alle = 0;
    for (Eintrag p : papiereDerKlasse(e.klasse))
    {
      ++alle;
      if (!this.abgewaehlt.contains(p.schluessel))
        ++an;
    }
    return an == 0 ? 0 : (an == alle ? 1 : 2);
  }

  // ---------------------------------------------------------------- Auswahl

  /**
   * Zeigt diese Zeile unten (wie ein Klick auf sie). Bei einem Papier wird, wenn die Liste es nicht zeigt, seine Klasse geoeffnet.
   * @param isin die ISIN (oder der Name) des Papiers, oder die Kennung einer Klasse.
   * @return true, wenn das Papier oder die Klasse da ist.
   */
  public boolean zeigeNur(String isin)
  {
    Eintrag e = null;
    for (Eintrag x : this.klassen)
    {
      if (x.isin.equals(isin))
        e = x;
    }
    for (Eintrag x : this.papiere)
    {
      if (x.isin.equals(isin))
        e = x;
    }
    if (e == null)
      return false;
    boolean sichtbar = false;
    for (Eintrag x : this.zeilen)
    {
      if (x == e)
        sichtbar = true;
    }
    if (!sichtbar)
    {
      // Das Papier steht nicht in der Liste: seine Klasse oeffnen.
      this.klassenEbene = false;
      this.offeneKlasse = e.klasse;
      aufbauen();
    }
    this.fokus = isin;
    this.vergleich = false;
    auswahlGeaendert();
    return true;
  }

  /** Nach jeder Aenderung der Auswahl: Markierung in Liste und Torte nachziehen und den Kursverlauf neu zeichnen. */
  private void auswahlGeaendert()
  {
    markierungSetzen();
    klassenWahlAktualisieren();
    if (this.mitKursverlauf)
      this.kursDiagramm.aktualisiere();
  }

  /** Markiert die Zeile des angeklickten Papiers und rueckt seine Scheibe heraus. */
  private void markierungSetzen()
  {
    this.torte.setMarkiert(this.vergleich ? null : this.fokus);
    if (this.tabelle == null || this.tabelle.isDisposed())
      return;
    this.umschalten = true;
    try
    {
      this.tabelle.deselectAll();
      if (!this.vergleich && this.fokus != null)
      {
        TableItem[] items = this.tabelle.getItems();
        for (int i = 0; i < items.length; ++i)
        {
          if (items[i].getData() instanceof Eintrag && ((Eintrag) items[i].getData()).isin.equals(this.fokus))
          {
            this.tabelle.setSelection(i);
            this.tabelle.showItem(items[i]);
            break;
          }
        }
      }
    }
    finally
    {
      this.umschalten = false;
    }
  }

  private void haekchenSetzen()
  {
    if (this.tabelle == null || this.tabelle.isDisposed())
      return;
    this.umschalten = true;
    try
    {
      for (TableItem it : this.tabelle.getItems())
      {
        if (it.getData() instanceof Eintrag)
          haekchen(it, (Eintrag) it.getData());
      }
    }
    finally
    {
      this.umschalten = false;
    }
  }

  private void haekchen(TableItem it, Eintrag e)
  {
    int z = haekchenZustand(e);
    it.setChecked(z != 0);
    it.setGrayed(z == 2);
  }

  private void fuelleTabelle()
  {
    if (this.tabelle == null || this.tabelle.isDisposed())
      return;
    this.umschalten = true;
    this.tabelle.setRedraw(false);
    try
    {
      this.tabelle.removeAll();
      bilderFreigeben();
      Display d = this.tabelle.getDisplay();
      boolean[] belegt = new boolean[SPALTEN.length];
      for (Eintrag e : this.zeilen)
      {
        TableItem it = new TableItem(this.tabelle, SWT.NONE);
        it.setData(e);
        Image bild = farbfeld(d, Diagramme.farbe(Math.max(0, e.farbe)));
        this.bilder.add(bild);
        it.setImage(0, bild);
        it.setText(0, e.name != null ? e.name : "");
        String[] texte = new String[SPALTEN.length];
        texte[SP_BESTAND] = e.bestandText();
        texte[SP_KURS] = e.kursText();
        texte[SP_KURS_ORIG] = e.kursOriginalText();
        texte[SP_WERT] = e.wertText();
        texte[SP_WERT_ORIG] = e.wertOriginalText();
        texte[SP_KLASSE] = e.istKlasse() ? "" : e.klasse.getName();
        for (int i = 1; i < SPALTEN.length; ++i)
        {
          if (texte[i] != null)
          {
            it.setText(i, texte[i]);
            if (texte[i].length() > 0)
              belegt[i] = true;
          }
        }
        haekchen(it, e);
      }
      spaltenAusblenden(belegt);
      spaltenbreite();
    }
    finally
    {
      this.tabelle.setRedraw(true);
      this.umschalten = false;
    }
  }

  private Image farbfeld(Display d, int[] rgb)
  {
    Image img = new Image(d, 12, 12);
    GC gc = new GC(img);
    Color c = new Color(d, rgb[0], rgb[1], rgb[2]);
    try
    {
      gc.setBackground(c);
      gc.fillRectangle(0, 0, 12, 12);
      gc.setForeground(d.getSystemColor(SWT.COLOR_WIDGET_NORMAL_SHADOW));
      gc.drawRectangle(0, 0, 11, 11);
    }
    finally
    {
      c.dispose();
      gc.dispose();
    }
    return img;
  }

  private void bilderFreigeben()
  {
    for (Image b : this.bilder)
    {
      if (!b.isDisposed())
        b.dispose();
    }
    this.bilder.clear();
  }

  /**
   * Legt fest, woher der Verlauf des Gesamtdepots oben kommt.
   * @param titel der Titel des Diagramms (zum Beispiel "Gesamtdepot (Euro)"); null laesst den bisherigen stehen.
   * @param quelle die Quelle oder null, wenn es keinen Gesamtverlauf gibt.
   */
  public void setzeGesamtverlauf(String titel, Gesamtverlauf quelle)
  {
    if (titel != null)
      this.gesamtTitel = titel;
    this.gesamtQuelle = quelle;
  }

  /**
   * Liest die gespeicherten Kurse und den Gesamtverlauf neu (sie koennen sich in anderen Reitern geaendert haben) und zeichnet die
   * Diagramme. Muss im Oberflaechen-Thread laufen.
   */
  public void neuZeichnen()
  {
    if (this.mitKursverlauf)
    {
      try
      {
        this.kurse = this.speicher.kurse().values();
      }
      catch (Exception e)
      {
        Logger.error("hibiscus.depot: unable to read prices for chart", e);
        this.kurse = new ArrayList<Kurs>();
      }
    }
    ladeGesamt();
    this.gesamtDiagramm.aktualisiere();
    if (this.mitKursverlauf)
      this.kursDiagramm.aktualisiere();
    markierungSetzen();
  }

  /** Zeichnet nur den Kursverlauf unten und die Markierung neu (die Daten sind schon geladen). */
  private void neuZeichnenKurs()
  {
    if (this.mitKursverlauf)
      this.kursDiagramm.aktualisiere();
    markierungSetzen();
    klassenWahlAktualisieren();
  }

  // ---------------------------------------------------------------- Liste zeichnen

  /**
   * Zeichnet die Spalten Anteil (Wert und ein Balken in der Farbe des Papiers) und G/V (gruen bei Gewinn, rot bei Verlust)
   * selbst; die Zellen haben deshalb keinen eigenen Text.
   */
  private void zeichneAnteil(Event event)
  {
    if ((event.index != SP_ANTEIL && event.index != SP_GV) || !(event.item instanceof TableItem) || !(event.item.getData() instanceof Eintrag))
      return;
    TableItem it = (TableItem) event.item;
    Eintrag e = (Eintrag) it.getData();
    if (event.index == SP_GV)
    {
      if (e.gewinnProzent == null)
        return;
      Rectangle r = it.getBounds(SP_GV);
      GC g = event.gc;
      String t = DepotView.vorzeichen(e.gewinnProzent) + " %";
      Point x = g.textExtent(t);
      int farbe = e.gewinnProzent.signum() > 0 ? SWT.COLOR_DARK_GREEN : (e.gewinnProzent.signum() < 0 ? SWT.COLOR_DARK_RED : -1);
      g.setForeground(farbe >= 0 ? this.tabelle.getDisplay().getSystemColor(farbe) : this.tabelle.getForeground());
      g.drawString(t, r.x + 4, r.y + (r.height - x.y) / 2, true);
      return;
    }
    if (e.anteil == null)
      return;
    Rectangle b = it.getBounds(SP_ANTEIL);
    GC gc = event.gc;
    String text = DepotView.ZahlFormatter.zahl(e.anteil, 2) + " %";
    Point ext = gc.textExtent(text);
    int textBreite = gc.textExtent("100,00 %").x + 8;
    int platz = b.width - textBreite - 12;
    if (this.maxAnteil > 0 && platz > 4)
    {
      int laenge = (int) Math.round(platz * Math.min(1d, e.anteil.doubleValue() / this.maxAnteil));
      int[] f = Diagramme.farbe(Math.max(0, e.farbe));
      Color c = new Color(gc.getDevice(), f[0], f[1], f[2]);
      try
      {
        gc.setBackground(c);
        gc.fillRectangle(b.x + textBreite + 4, b.y + (b.height - 8) / 2, Math.max(1, laenge), 8);
      }
      finally
      {
        c.dispose();
      }
    }
    gc.setForeground(this.tabelle.getForeground());
    gc.drawString(text, b.x + 4, b.y + (b.height - ext.y) / 2, true);
  }

  // ---------------------------------------------------------------- Gesamtverlauf oben

  /** Liest die Entwicklung der Depots aus der Quelle und rechnet den Gesamtverlauf (siehe {@link #gesamtFiltern()}). */
  private void ladeGesamt()
  {
    this.entwicklungen = new ArrayList<Entwicklung>();
    this.gesamtFehler = null;
    if (this.gesamtQuelle != null)
    {
      try
      {
        this.entwicklungen = this.gesamtQuelle.liefere();
      }
      catch (Exception e)
      {
        Logger.error("hibiscus.depot: unable to build total development", e);
        this.gesamtFehler = "Der Verlauf konnte nicht erstellt werden";
      }
    }
    gesamtFiltern();
  }

  /** Zeichnet den Gesamtverlauf neu, nachdem sich die Haekchen geaendert haben (die Daten sind schon geladen). */
  private void gesamtNeu()
  {
    gesamtFiltern();
    this.gesamtDiagramm.aktualisiere();
  }

  /** @return true, wenn mindestens ein Papier kein Haekchen hat, die Kurve also nur ein Teil des Depots zeigt. */
  private boolean gesamtGefiltert()
  {
    return this.abgewaehlt.size() > 0;
  }

  /**
   * Rechnet den Gesamtverlauf: ein Depot unveraendert, mehrere als Summe (jeweils letzter bekannter Wert). Fehlt bei einem Papier das
   * Haekchen, zaehlen nur die angekreuzten Papiere, und nur an Tagen, an denen die Positionen bekannt sind. Papiere, die nicht (mehr) in
   * der Liste stehen, zaehlen mit, es sei denn, alle Papiere ihrer Klasse sind abgewaehlt.
   */
  private void gesamtFiltern()
  {
    this.gesamtPunkte = new ArrayList<Punkt>();
    this.gesamtOhneKurs = 0;
    this.gesamtOhneAufteilung = 0;
    List<List<Punkt>> reihen = new ArrayList<List<Punkt>>();
    Predicate<Aufteilung.Teil> sichtbar = null;
    if (gesamtGefiltert())
    {
      final Set<String> inListe = new HashSet<String>();
      Map<Anlageklasse, int[]> zaehler = new LinkedHashMap<Anlageklasse, int[]>();
      for (Eintrag e : this.papiere)
      {
        inListe.add(e.schluessel);
        int[] z = zaehler.get(e.klasse);
        if (z == null)
        {
          z = new int[2];
          zaehler.put(e.klasse, z);
        }
        z[0]++;
        if (this.abgewaehlt.contains(e.schluessel))
          z[1]++;
      }
      final Set<Anlageklasse> ganzAb = new HashSet<Anlageklasse>();
      for (Map.Entry<Anlageklasse, int[]> en : zaehler.entrySet())
      {
        if (en.getValue()[0] == en.getValue()[1])
          ganzAb.add(en.getKey());
      }
      final Set<String> ab = this.abgewaehlt;
      sichtbar = new Predicate<Aufteilung.Teil>()
      {
        public boolean test(Aufteilung.Teil t)
        {
          if (inListe.contains(t.getSchluessel()))
            return !ab.contains(t.getSchluessel());
          return !ganzAb.contains(t.getKlasse());
        }
      };
    }
    for (Entwicklung e : this.entwicklungen)
    {
      this.gesamtOhneKurs += e.getTageOhneKurs();
      List<Punkt> pts = e.getPunkte();
      if (sichtbar != null)
      {
        Entwicklung.Gefiltert g = e.gefiltert(sichtbar);
        pts = g.getPunkte();
        this.gesamtOhneAufteilung += g.getOhneAufteilung();
      }
      if (pts.size() > 0)
        reihen.add(pts);
    }
    if (reihen.size() == 1)
      this.gesamtPunkte = reihen.get(0);
    else if (reihen.size() > 1)
      this.gesamtPunkte = Verlauf.gesamt(reihen);
  }

  private VerlaufDiagramm.Daten gesamtDaten(Zeitraum z)
  {
    if (this.gesamtQuelle == null)
      return new VerlaufDiagramm.Daten(this.gesamtTitel + ": kein Verlauf verf\u00fcgbar", null, null);
    if (this.gesamtFehler != null)
      return new VerlaufDiagramm.Daten(this.gesamtTitel + ": " + this.gesamtFehler, null, null);
    boolean gefiltert = gesamtGefiltert();
    int angekreuzt = this.papiere.size() - this.abgewaehlt.size();
    if (gefiltert && angekreuzt <= 0)
      return new VerlaufDiagramm.Daten(this.gesamtTitel + ": kein Papier angekreuzt", null, null);
    if (this.gesamtPunkte.size() == 0)
      return new VerlaufDiagramm.Daten(this.gesamtTitel + (gefiltert ? ": f\u00fcr die angekreuzten Papiere sind keine Tage mit bekannten Positionen gespeichert"
          : ": noch kein gespeicherter Stand"), null, null);
    List<Punkt> p = VerlaufDiagramm.ausschnitt(this.gesamtPunkte, z);
    String titel = this.gesamtTitel;
    if (gefiltert)
      titel += " \u2013 nur die angekreuzten Papiere (" + angekreuzt + " von " + this.papiere.size() + ")";
    if (this.gesamtOhneKurs > 0)
      titel += " \u2013 " + this.gesamtOhneKurs + (this.gesamtOhneKurs == 1 ? " Tag" : " Tage") + " ohne vollst\u00e4ndige Kurse nicht dargestellt";
    if (this.gesamtOhneAufteilung > 0)
      titel += " \u2013 " + this.gesamtOhneAufteilung + (this.gesamtOhneAufteilung == 1 ? " Tag" : " Tage") + " ohne bekannte Positionen nicht dargestellt";
    if (p.size() < 2)
      titel += this.gesamtPunkte.size() < 2 ? " \u2013 erst ein Stand gespeichert, die kurze Strecke zeigt nur seine Lage; eine Linie gibt es ab dem zweiten Stand"
          : " \u2013 im Zeitraum weniger als zwei Punkte, einen l\u00e4ngeren Zeitraum w\u00e4hlen";
    List<VerlaufDiagramm.Linie> l = new ArrayList<VerlaufDiagramm.Linie>();
    l.add(new VerlaufDiagramm.Linie(gefiltert ? "Auswahl" : "Gesamtdepot", p, new int[] {0x20, 0x20, 0x20}, false));
    return new VerlaufDiagramm.Daten(titel, l, ART_GESAMT);
  }

  // ---------------------------------------------------------------- Kursverlauf unten

  /** Die Daten fuer den Kursverlauf unten: die angeklickte Zeile oder, bei Haekchen, der Vergleich der angekreuzten Papiere. */
  private VerlaufDiagramm.Daten kursDaten(Zeitraum z)
  {
    try
    {
      return baue(z);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to build price chart", e);
      return new VerlaufDiagramm.Daten("Der Kursverlauf konnte nicht erstellt werden", null, null);
    }
  }

  /** @return die Farbe der Linie eines Papiers: die in der Liste, sonst der Rang unter allen Papieren. */
  private static int linienFarbe(Eintrag a)
  {
    return a.farbe >= 0 ? a.farbe : a.farbeAlle;
  }

  private VerlaufDiagramm.Daten baue(Zeitraum z)
  {
    if (this.papiere.size() == 0)
      return new VerlaufDiagramm.Daten("Keine Papiere in diesem Depot", null, null);
    List<Eintrag> gewaehlt = new ArrayList<Eintrag>();
    Eintrag f = eintrag(this.fokus);
    if (this.vergleich)
    {
      // Die angekreuzten Papiere; ist eine Klasse geoeffnet, nur die ihrer Klasse.
      for (Eintrag p : this.papiere)
      {
        if (!this.abgewaehlt.contains(p.schluessel) && (this.offeneKlasse == null || p.klasse == this.offeneKlasse))
          gewaehlt.add(p);
      }
    }
    else if (f != null && f.istKlasse())
    {
      for (Eintrag p : papiereDerKlasse(f.klasse))
      {
        if (!this.abgewaehlt.contains(p.schluessel))
          gewaehlt.add(p);
      }
    }
    else if (f != null)
      gewaehlt.add(f);
    if (gewaehlt.size() == 0)
      return new VerlaufDiagramm.Daten("Kein Papier gew\u00e4hlt \u2013 ein Papier anklicken oder mehrere ankreuzen", null, null);
    if (gewaehlt.size() == 1)
      return eines(gewaehlt.get(0), z);
    return mehrere(gewaehlt, z);
  }

  private VerlaufDiagramm.Daten eines(Eintrag a, Zeitraum z)
  {
    Verlauf.Kursreihe r = Verlauf.kurse(this.kurse, a.kursSchluessel, z);
    if (a.anleihe && !"%".equals(r.getEinheit()))
      return new VerlaufDiagramm.Daten(a.name + ": f\u00fcr Anleihen sind keine Kurse in Prozent gespeichert", null, null);
    if (r.getPunkte().size() == 0)
      return new VerlaufDiagramm.Daten(a.name + ": keine gespeicherten Kurse im Zeitraum", null, null);
    List<VerlaufDiagramm.Linie> linien = new ArrayList<VerlaufDiagramm.Linie>();
    linien.add(new VerlaufDiagramm.Linie(a.name, r.getPunkte(), Diagramme.farbe(linienFarbe(a)), false));
    // Einstandskurs als waagerechte Hilfslinie, wenn er in derselben Einheit vorliegt (Euro je Stueck)
    if (a.einstandskurs != null && a.einstandskurs.signum() > 0 && r.getEinheit() != null && r.getEinheit().equalsIgnoreCase(a.einstandEinheit)
        && r.getPunkte().size() > 1)
    {
      List<Punkt> ek = new ArrayList<Punkt>();
      ek.add(new Punkt(r.getPunkte().get(0).getTag(), a.einstandskurs));
      ek.add(new Punkt(r.getPunkte().get(r.getPunkte().size() - 1).getTag(), a.einstandskurs));
      linien.add(new VerlaufDiagramm.Linie("Einstandskurs", ek, GRAU, true));
    }
    String titel = a.name + ": Kurs in " + r.getEinheit();
    if (r.getPunkte().size() < 2)
      titel += " \u2013 nur ein Kurs im Zeitraum, die kurze Strecke zeigt nur seine Lage; eine Linie gibt es ab dem zweiten Kurs";
    return new VerlaufDiagramm.Daten(titel, linien, "Kurs\u00e4nderung");
  }

  private VerlaufDiagramm.Daten mehrere(List<Eintrag> gewaehlt, Zeitraum z)
  {
    // Gemeinsames Zeitfenster: Es endet am letzten Kurs der gewaehlten Papiere.
    Date ende = null;
    for (Eintrag a : gewaehlt)
    {
      Date t = Verlauf.letzterTag(this.kurse, a.kursSchluessel);
      if (t != null && (ende == null || t.after(ende)))
        ende = t;
    }
    Date von = z != null ? z.von(ende) : null;
    int ohne = 0;
    List<VerlaufDiagramm.Linie> linien = new ArrayList<VerlaufDiagramm.Linie>();
    for (Eintrag a : gewaehlt)
    {
      Verlauf.Kursreihe r = Verlauf.kurseAb(this.kurse, a.kursSchluessel, von);
      if (a.anleihe && !"%".equals(r.getEinheit()))
      {
        ++ohne;
        continue;
      }
      List<Punkt> idx = Verlauf.indexiert(r.getPunkte());
      if (idx.size() < 2)
      {
        ++ohne;
        continue;
      }
      linien.add(new VerlaufDiagramm.Linie(a.name, idx, Diagramme.farbe(linienFarbe(a)), false));
    }
    if (linien.size() == 0)
      return new VerlaufDiagramm.Daten("Keine gespeicherten Kurse im Zeitraum f\u00fcr die gew\u00e4hlten Papiere", null, null);
    String titel = "Kursverlauf im Vergleich, Index 100 = erster Kurs im Zeitraum (" + linien.size() + (linien.size() == 1 ? " Papier" : " Papiere") + ")";
    if (ohne > 0)
      titel += " \u2013 " + ohne + " ohne ausreichend Kurse im Zeitraum";
    return new VerlaufDiagramm.Daten(titel, linien, "Kurs\u00e4nderung");
  }
}

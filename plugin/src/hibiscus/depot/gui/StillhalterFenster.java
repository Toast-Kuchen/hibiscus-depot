package hibiscus.depot.gui;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import de.willuhn.jameica.gui.GUI;
import de.willuhn.logging.Logger;
import hibiscus.depot.model.Stillhalter;

/**
 * Das Fenster der Stillhalter-Information: die verkauften Optionen mit Strike, Verfall und Kontrakten und dem Geld, das bei Ausuebung der
 * Puts gebunden waere (Torte und Liste). Es ist eine Information neben dem Vermoegen; die Torte der Verteilung bleibt, wie sie ist.
 * Calls stehen nur in der Liste, grau, und zaehlen nicht in die Torte und die Summe.
 */
public class StillhalterFenster
{
  private final static DateTimeFormatter TAG = DateTimeFormatter.ofPattern("dd.MM.yyyy");
  private final static DateTimeFormatter TAG_KURZ = DateTimeFormatter.ofPattern("dd.MM.yy");
  private final static String[] SPALTEN = {"Basiswert", "Art", "Strike", "Verfall", "Kontrakte", "Strike-Volumen", "in Euro"};
  private final static int[] BREITEN = {100, 100, 80, 90, 75, 140, 110};

  private StillhalterFenster()
  {
  }

  /**
   * Oeffnet das Fenster. Muss im Oberflaechen-Thread laufen.
   * @param liste die verkauften Optionen (siehe {@link Stillhalter#sammeln}); bei leerer Liste geschieht nichts.
   */
  public static void zeige(List<Stillhalter.Eintrag> liste)
  {
    if (liste == null || liste.isEmpty())
      return;
    try
    {
      oeffne(liste);
    }
    catch (Exception e)
    {
      Logger.error("Das Fenster der Stillhalter-Information kann nicht gezeigt werden", e);
      GUI.getStatusBar().setErrorText("Das Fenster der Stillhalter-Information kann nicht gezeigt werden: " + e.getClass().getSimpleName());
    }
  }

  private static String strike(BigDecimal s)
  {
    return s.stripTrailingZeros().toPlainString();
  }

  private static void oeffne(List<Stillhalter.Eintrag> liste) throws RemoteException
  {
    final Shell eltern = GUI.getShell();
    final Shell shell = new Shell(eltern, SWT.DIALOG_TRIM | SWT.RESIZE);
    shell.setText("Stillhalter \u2013 Strike-Information");
    GridLayout gl = new GridLayout(1, false);
    gl.marginWidth = 10;
    gl.marginHeight = 10;
    shell.setLayout(gl);

    Label intro = new Label(shell, SWT.WRAP);
    GridData gi = new GridData(SWT.FILL, SWT.TOP, true, false);
    gi.widthHint = 1120;
    intro.setLayoutData(gi);
    intro.setText("Die verkauften Optionen aus dem Depot. Die Torte zeigt je verkauftem Put das Geld, das bei Aus\u00fcbung gebunden w\u00e4re "
        + "(Strike mal Kontraktfaktor mal Kontrakte), in Euro zum Wechselkurs des Berichts. Das ist eine Information neben dem Verm\u00f6gen: "
        + "Der Wert der Optionen steht schon im Depotwert. Calls stehen nur in der Liste (grau) und z\u00e4hlen nicht mit.");

    Composite mitte = new Composite(shell, SWT.NONE);
    GridLayout ml = new GridLayout(2, false);
    ml.marginWidth = 0;
    ml.marginHeight = 0;
    mitte.setLayout(ml);
    mitte.setLayoutData(new GridData(GridData.FILL_BOTH));

    // Torte der verkauften Puts
    List<TortePart.Stueck> stuecke = new ArrayList<TortePart.Stueck>();
    for (int i = 0; i < liste.size(); ++i)
    {
      Stillhalter.Eintrag e = liste.get(i);
      BigDecimal eur = e.getVolumenEuro();
      if (!e.isPut() || eur == null || eur.signum() <= 0)
        continue;
      stuecke.add(new TortePart.Stueck(e.getBasiswert() + " " + strike(e.getStrike()) + " P " + e.getVerfall().format(TAG_KURZ), "p" + i, eur));
    }
    Composite tortenFeld = new Composite(mitte, SWT.NONE);
    GridLayout tl = new GridLayout(1, false);
    tl.marginWidth = 0;
    tl.marginHeight = 0;
    tortenFeld.setLayout(tl);
    GridData tg = new GridData(SWT.FILL, SWT.TOP, false, false);
    tg.widthHint = 430;
    tortenFeld.setLayoutData(tg);
    TortePart torte = new TortePart();
    torte.setLegende(true);
    torte.setLegendeMitWert(false);
    torte.setMaxZeichen(24);
    torte.setFesteHoehe(170);
    torte.paint(tortenFeld);
    torte.setzeStuecke(stuecke, "EUR");

    // Liste
    Table tabelle = new Table(mitte, SWT.FULL_SELECTION | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL | SWT.SINGLE);
    GridData tabg = new GridData(GridData.FILL_BOTH);
    tabg.heightHint = 220;
    tabelle.setLayoutData(tabg);
    tabelle.setHeaderVisible(true);
    for (int i = 0; i < SPALTEN.length; ++i)
    {
      TableColumn c = new TableColumn(tabelle, i >= 2 && i != 3 ? SWT.RIGHT : SWT.NONE);
      c.setText(SPALTEN[i]);
      c.setWidth(BREITEN[i]);
    }
    for (Stillhalter.Eintrag e : liste)
    {
      TableItem it = new TableItem(tabelle, SWT.NONE);
      BigDecimal v = e.getVolumen();
      String volumen = v == null ? "Faktor fehlt" : DepotView.ZahlFormatter.zahl(v, 2) + (e.getWaehrung() != null ? " " + e.getWaehrung() : "");
      BigDecimal eur = e.getVolumenEuro();
      it.setText(new String[] {e.getBasiswert(), e.isPut() ? "Put" : "Call (nur Info)", DepotView.ZahlFormatter.zahl(e.getStrike(), 3), e.getVerfall().format(TAG),
          DepotView.ZahlFormatter.zahl(e.getKontrakte(), 0), volumen, e.isPut() && eur != null ? DepotView.ZahlFormatter.zahl(eur, 2) : ""});
      if (!e.isPut())
        it.setForeground(shellFarbe(shell));
    }

    // Summe
    BigDecimal summe = Stillhalter.summePutsEuro(liste);
    int ohne = Stillhalter.ohneEuro(liste);
    int puts = 0;
    for (Stillhalter.Eintrag e : liste)
    {
      if (e.isPut())
        ++puts;
    }
    Label summeText = new Label(shell, SWT.WRAP);
    summeText.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
    if (puts == 0)
      summeText.setText("Keine verkauften Puts: Es ist kein Kapital f\u00fcr eine Aus\u00fcbung gebunden.");
    else
      summeText.setText("Kapital, das bei Aus\u00fcbung aller verkauften Puts gebunden w\u00e4re: " + DepotView.ZahlFormatter.zahl(summe, 2) + " EUR"
          + (ohne > 0 ? " (" + ohne + (ohne == 1 ? " Put" : " Puts") + " ohne bekannten Faktor oder Wechselkurs, nicht mitgez\u00e4hlt)" : "") + ".");

    Button zu = new Button(shell, SWT.PUSH);
    HilfeButton.setze(zu, "Schlie\u00dft dieses Fenster.");
    zu.setText("Schlie\u00dfen");
    zu.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
    zu.addSelectionListener(new SelectionAdapter()
    {
      public void widgetSelected(SelectionEvent e)
      {
        shell.close();
      }
    });
    shell.setDefaultButton(zu);

    shell.setMinimumSize(640, 380);
    shell.pack();
    // Nicht groesser als der Bildschirm
    Rectangle schirm = shell.getDisplay().getClientArea();
    Point groesse = shell.getSize();
    shell.setSize(Math.min(groesse.x, Math.max(640, schirm.width - 40)), Math.min(groesse.y, Math.max(380, schirm.height - 80)));
    Rectangle gr = shell.getBounds();
    if (eltern != null && !eltern.isDisposed())
    {
      Rectangle b = eltern.getBounds();
      shell.setLocation(Math.max(0, b.x + (b.width - gr.width) / 2), Math.max(0, b.y + (b.height - gr.height) / 3));
    }
    shell.open();
  }

  private static org.eclipse.swt.graphics.Color shellFarbe(Shell shell)
  {
    return shell.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY);
  }
}

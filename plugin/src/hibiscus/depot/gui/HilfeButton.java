package hibiscus.depot.gui;

import java.rmi.RemoteException;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.parts.Button;

/**
 * Ein Button von Jameica mit einer Hilfezeile: Haelt man die Maus kurz darueber, steht dort in einem Satz, was er tut.
 * Jeder Button des Plugins entsteht so, damit keiner ohne Erklaerung bleibt (die Pruefung in den Tests achtet darauf).
 */
public class HilfeButton extends Button
{
  private final String hilfe;

  /**
   * @param title die Beschriftung.
   * @param hilfe die Hilfezeile (ein bis zwei Saetze).
   * @param action was beim Klick geschieht.
   */
  public HilfeButton(String title, String hilfe, Action action)
  {
    super(title, action);
    this.hilfe = hilfe;
  }

  /**
   * @param title die Beschriftung.
   * @param hilfe die Hilfezeile (ein bis zwei Saetze).
   * @param action was beim Klick geschieht.
   * @param context wird der Action uebergeben.
   * @param defaultButton ob der Button mit der Eingabetaste ausgeloest wird.
   * @param icon der Name des Symbols.
   */
  public HilfeButton(String title, String hilfe, Action action, Object context, boolean defaultButton, String icon)
  {
    super(title, action, context, defaultButton, icon);
    this.hilfe = hilfe;
  }

  /**
   * @see de.willuhn.jameica.gui.parts.Button#paint(org.eclipse.swt.widgets.Composite)
   */
  public void paint(Composite parent) throws RemoteException
  {
    super.paint(parent);
    setze(this.button, this.hilfe);
  }

  private final static String DATEN_TEXT = "hibiscus.hilfe.text";
  private final static String DATEN_LISTENER = "hibiscus.hilfe.listener";

  /**
   * Haengt eine Hilfezeile an ein Bedienelement. Ohne Text oder Element geschieht nichts. Lange Texte werden in Zeilen
   * umgebrochen, deren Laenge sich nach dem Bildschirm richtet, auf dem das Element steht (siehe {@link HilfeText}); beim
   * Ueberfahren mit der Maus wird der Umbruch noch einmal angepasst, falls das Fenster auf einen anderen Bildschirm
   * gezogen wurde.
   * @param c das Element (Knopf, Kontrollkaestchen, Eingabefeld).
   * @param hilfe die Hilfezeile.
   */
  public static void setze(Control c, String hilfe)
  {
    if (c == null || c.isDisposed() || hilfe == null || hilfe.length() == 0)
      return;
    c.setData(DATEN_TEXT, hilfe);
    c.setToolTipText(umbrechen(c, hilfe));
    if (c.getData(DATEN_LISTENER) != null)
      return;
    Listener l = new Listener()
    {
      public void handleEvent(Event e)
      {
        if (!(e.widget instanceof Control))
          return;
        Control x = (Control) e.widget;
        Object t = x.isDisposed() ? null : x.getData(DATEN_TEXT);
        if (!(t instanceof String))
          return;
        String neu = umbrechen(x, (String) t);
        if (!neu.equals(x.getToolTipText()))
          x.setToolTipText(neu);
      }
    };
    c.setData(DATEN_LISTENER, l);
    c.addListener(SWT.MouseEnter, l);
  }

  /**
   * Bricht einen Text fuer einen Tooltip des Elements um: Zeichen je Zeile nach der Breite des Bildschirms, auf dem das
   * Element steht, und der mittleren Zeichenbreite seiner Schrift. Ist beides nicht zu ermitteln, gilt die
   * Standardbreite von {@link HilfeText}.
   * @param c das Element.
   * @param text der Text.
   * @return der umgebrochene Text.
   */
  public static String umbrechen(Control c, String text)
  {
    int breite = HilfeText.UNBEKANNT_ZEICHEN;
    try
    {
      if (c != null && !c.isDisposed())
      {
        GC gc = new GC(c);
        try
        {
          gc.setFont(c.getFont());
          breite = HilfeText.zeichenProZeile(c.getMonitor().getClientArea().width, gc.getFontMetrics().getAverageCharacterWidth());
        }
        finally
        {
          gc.dispose();
        }
      }
    }
    catch (RuntimeException e)
    {
      breite = HilfeText.UNBEKANNT_ZEICHEN;
    }
    return HilfeText.umbrechen(text, breite);
  }
}

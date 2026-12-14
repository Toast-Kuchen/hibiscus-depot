package hibiscus.depot.gui;

import java.rmi.RemoteException;

import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;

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

  /**
   * Haengt eine Hilfezeile an ein Bedienelement. Ohne Text oder Element geschieht nichts.
   * @param c das Element (Knopf, Kontrollkaestchen, Eingabefeld).
   * @param hilfe die Hilfezeile.
   */
  public static void setze(Control c, String hilfe)
  {
    if (c != null && !c.isDisposed() && hilfe != null && hilfe.length() > 0)
      c.setToolTipText(hilfe);
  }
}

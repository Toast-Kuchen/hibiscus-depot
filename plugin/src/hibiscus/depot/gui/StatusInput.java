package hibiscus.depot.gui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;

import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.input.AbstractInput;
import de.willuhn.jameica.gui.util.SWTUtil;
import de.willuhn.jameica.system.OperationCanceledException;

/**
 * Eine Statuszeile, die lange Texte umbricht, statt rechts aus dem Fenster zu laufen. Wie
 * {@link de.willuhn.jameica.gui.input.LabelInput}, nur mit Zeilenumbruch; das Umbrechen macht {@link UmbruchLabel}.
 */
public class StatusInput extends AbstractInput
{
  private Label label = null;
  private UmbruchLabel umbruch = null;
  private String value;

  /**
   * @param value der Text am Anfang.
   */
  public StatusInput(String value)
  {
    this.value = value;
  }

  @Override
  public Control getControl()
  {
    this.label = GUI.getStyleFactory().createLabel(getParent(), SWT.WRAP);
    this.umbruch = new UmbruchLabel(this.label, 2);
    setzeText();
    return this.label;
  }

  private void setzeText()
  {
    String s = this.value == null ? "" : this.value;
    this.umbruch.setText(SWTUtil.escapeLabel(s), s);
  }

  @Override
  public Object getValue()
  {
    return this.value;
  }

  /**
   * Erwartet einen Text.
   */
  @Override
  public void setValue(Object value)
  {
    if (value == null)
      return;
    this.value = value.toString();
    if (this.label != null && !this.label.isDisposed())
      setzeText();
  }

  @Override
  public void focus()
  {
  }

  @Override
  public void disable()
  {
  }

  @Override
  public void enable()
  {
  }

  @Override
  public boolean isEnabled()
  {
    return false;
  }

  @Override
  public void setEnabled(boolean enabled)
  {
  }

  @Override
  protected void update() throws OperationCanceledException
  {
    // Nichts zu tun
  }
}

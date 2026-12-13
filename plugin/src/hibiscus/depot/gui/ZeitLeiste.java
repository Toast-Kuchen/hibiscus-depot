package hibiscus.depot.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;

import hibiscus.depot.model.Zeitraum;

/**
 * Die Leiste mit den Zeitraum-Knoepfen (1M, 3M, 6M, YTD, 1J, 5J, Max) ueber einem Diagramm. Genau ein Knopf ist gedrueckt.
 */
public class ZeitLeiste
{
  private final Composite comp;
  private final List<Button> knoepfe = new ArrayList<Button>();
  private Zeitraum aktuell;

  /**
   * @param parent das Element, in das die Leiste kommt (Gittermuster).
   * @param start der zuerst gewaehlte Zeitraum.
   * @param auswahl wird aufgerufen, wenn der Benutzer einen Knopf drueckt.
   */
  public ZeitLeiste(Composite parent, Zeitraum start, final Consumer<Zeitraum> auswahl)
  {
    this.aktuell = start;
    this.comp = new Composite(parent, SWT.NONE);
    Zeitraum[] zr = Zeitraum.values();
    GridLayout gl = new GridLayout(zr.length, false);
    gl.marginWidth = 0;
    gl.marginHeight = 2;
    gl.horizontalSpacing = 2;
    this.comp.setLayout(gl);
    this.comp.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    for (final Zeitraum z : zr)
    {
      Button b = new Button(this.comp, SWT.TOGGLE);
      b.setText(z.getKurz());
      b.setToolTipText(z.getText());
      b.setData(z);
      b.setSelection(z == this.aktuell);
      b.addSelectionListener(new SelectionAdapter()
      {
        public void widgetSelected(SelectionEvent e)
        {
          setze(z);
          if (auswahl != null)
            auswahl.accept(z);
        }
      });
      this.knoepfe.add(b);
    }
  }

  /** @return das Element der Leiste. */
  public Composite getComposite()
  {
    return this.comp;
  }

  /** @return der gewaehlte Zeitraum. */
  public Zeitraum getZeitraum()
  {
    return this.aktuell;
  }

  /**
   * Drueckt den Knopf des Zeitraums (ohne den Listener aufzurufen).
   * @param zeitraum der Zeitraum.
   */
  public void setze(Zeitraum zeitraum)
  {
    this.aktuell = zeitraum;
    for (Button b : this.knoepfe)
    {
      if (!b.isDisposed())
        b.setSelection(b.getData() == zeitraum);
    }
  }
}

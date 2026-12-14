package hibiscus.depot.gui;

import java.text.DateFormat;
import java.util.Date;

import de.willuhn.jameica.gui.formatter.Formatter;
import de.willuhn.jameica.system.Application;

/**
 * Zeigt ein Datum ohne Uhrzeit im Landesformat. Leer bleibt leer.
 */
public class DatumTagFormatter implements Formatter
{
  public String format(Object o)
  {
    if (!(o instanceof Date))
      return "";
    return DateFormat.getDateInstance(DateFormat.MEDIUM, Application.getConfig().getLocale()).format((Date) o);
  }
}

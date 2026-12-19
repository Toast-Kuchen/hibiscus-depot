package hibiscus.depot.gui;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import de.willuhn.jameica.system.Application;
import hibiscus.depot.DepotPlugin;
import hibiscus.depot.kurse.AnalyseSeite;

/**
 * Schreibt die HTML-Seite der Analyse in den Arbeitsordner des Plugins. Die Seite und der Code der Indikatoren liegen als Ressourcen im
 * Plugin (analyse/index.html, analyse/indikatoren.js); der Startwert (Schnellwahl, gemerkter Zustand) wird eingebettet.
 */
public class AnalysePage
{
  /**
   * @param startJson der Startwert als JSON (siehe AnalyseDienst#startJson).
   * @return die HTML-Datei.
   * @throws IOException
   */
  public static File schreibe(String startJson) throws IOException
  {
    String seite = AnalyseSeite.bauen(lies("/analyse/index.html"), lies("/analyse/indikatoren.js"), startJson);
    File dir = new File(Application.getPluginLoader().getPlugin(DepotPlugin.class).getResources().getWorkPath(), "analyse");
    if (!dir.exists() && !dir.mkdirs())
      throw new IOException("Ordner kann nicht angelegt werden: " + dir);
    File file = new File(dir, "analyse.html");
    try (OutputStream os = new FileOutputStream(file))
    {
      os.write(seite.getBytes(StandardCharsets.UTF_8));
    }
    return file;
  }

  private static String lies(String resource) throws IOException
  {
    try (InputStream is = AnalysePage.class.getResourceAsStream(resource))
    {
      if (is == null)
        throw new IOException("Ressource nicht gefunden: " + resource);
      ByteArrayOutputStream bos = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int n;
      while ((n = is.read(buf)) != -1)
        bos.write(buf, 0, n);
      return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }
  }
}

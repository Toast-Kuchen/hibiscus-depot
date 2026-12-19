package hibiscus.depot;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Prueft den Vertrag mit dem Menue "myFinance" im Cockpit: Das Depot-Plugin hat seit 0.40 keinen eigenen Menueeintrag mehr;
 * das Cockpit (plugin.xml von hibiscus-auswertung, ab 0.11) oeffnet seine Seiten ueber die Klassennamen DepotOpen,
 * ImportOpen und AnalyseOpen und zeigt das Symbol hibiscus-depot.png. Fehlt eines davon, bleibt der Menuepunkt stumm.
 * Aufruf: MenueVertragTest [Wurzelordner des Repositories]
 */
public class MenueVertragTest
{
  private static int fehler = 0;

  private static void pruefe(boolean ok, String text)
  {
    if (ok)
      System.out.println("ok   " + text);
    else
    {
      System.out.println("FEHL " + text);
      fehler++;
    }
  }

  public static void main(String[] args) throws Exception
  {
    File root = new File(args.length > 0 ? args[0] : ".").getCanonicalFile();

    String xml = new String(Files.readAllBytes(new File(root, "plugin/plugin.xml").toPath()), StandardCharsets.ISO_8859_1);
    pruefe(!xml.contains("<item "), "plugin.xml hat keinen eigenen Menueeintrag (der Zweig myFinance liegt im Cockpit)");

    for (String aktion : new String[] { "hibiscus.depot.gui.DepotOpen", "hibiscus.depot.gui.ImportOpen", "hibiscus.depot.gui.AnalyseOpen" })
    {
      File f = new File(root, "plugin/src/" + aktion.replace('.', '/') + ".java");
      pruefe(f.isFile(), "Aktion fuer das Cockpit-Menue vorhanden: " + aktion);
      String text = f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.US_ASCII) : "";
      pruefe(text.contains("public class " + aktion.substring(aktion.lastIndexOf('.') + 1) + " "),
          "Klasse heisst wie die Datei: " + aktion);
      pruefe(text.contains("implements Action"), "Aktion ist eine Action: " + aktion);
    }

    for (String sub : new String[] { "", "150/", "200/", "300/" })
      pruefe(new File(root, "plugin/resources/img/" + sub + "hibiscus-depot.png").isFile(), "Symbol fuer das Cockpit-Menue vorhanden: img/" + sub + "hibiscus-depot.png");

    if (fehler > 0)
    {
      System.out.println(fehler + " Pruefung(en) fehlgeschlagen");
      System.exit(1);
    }
    System.out.println("MenueVertragTest: alle Pruefungen bestanden.");
  }
}

package hibiscus.depot.gui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prueft am Quelltext der Oberflaeche, dass kein Knopf ohne Hilfezeile bleibt: Jeder Knopf von Jameica entsteht als
 * HilfeButton mit einem Hilfetext, und jeder Knopf aus SWT bekommt direkt danach eine Hilfezeile. Wer einen neuen Knopf
 * mit "new Button(" oder "addButton(\"Name\", ...)" einbaut, laesst diesen Test scheitern. Der Aufruf braucht den Pfad
 * des Ordners "gui" als Argument; mit der Seite der Analyse (HTML) als zweitem Argument werden auch deren Knoepfe geprueft.
 */
public class HilfeTest
{
  private static int fehler = 0;
  private static int geprueft = 0;

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  /** Zerlegt eine Argumentliste an den Kommas ausserhalb von Zeichenketten und Klammern; leere Reste fallen weg. */
  private static java.util.List<String> argumente(String text)
  {
    java.util.List<String> l = new java.util.ArrayList<String>();
    StringBuilder cur = new StringBuilder();
    boolean str = false;
    int tiefe = 0;
    for (int i = 0; i < text.length(); ++i)
    {
      char c = text.charAt(i);
      if (str)
      {
        cur.append(c);
        if (c == '\\' && i + 1 < text.length())
          cur.append(text.charAt(++i));
        else if (c == '"')
          str = false;
        continue;
      }
      if (c == '"')
        str = true;
      else if (c == '(')
        ++tiefe;
      else if (c == ')')
        --tiefe;
      if (c == ',' && tiefe == 0)
      {
        l.add(cur.toString().trim());
        cur.setLength(0);
        continue;
      }
      cur.append(c);
    }
    if (cur.toString().trim().length() > 0)
      l.add(cur.toString().trim());
    return l;
  }

  public static void main(String[] args) throws Exception
  {
    File dir = new File(args.length > 0 ? args[0] : "plugin/src/hibiscus/depot/gui");
    File[] dateien = dir.listFiles();
    if (dateien == null || dateien.length == 0)
    {
      System.out.println("FEHLER: keine Quelltexte in " + dir);
      System.exit(1);
    }
    Pattern addString = Pattern.compile("\\.addButton\\(\\s*\"");
    for (File f : dateien)
    {
      if (!f.getName().endsWith(".java") || f.getName().equals("HilfeButton.java"))
        continue;
      String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1);
      String[] zeilen = text.split("\n");
      for (int i = 0; i < zeilen.length; ++i)
      {
        String z = zeilen[i];
        String t = z.trim();
        if (t.startsWith("*") || t.startsWith("//") || t.startsWith("/*"))
          continue;
        if (z.contains("new Button(") && !z.contains("SWT."))
          pruefe(f.getName() + ":" + (i + 1) + " Knopf ohne Hilfezeile (new Button statt new HilfeButton)", false);
        if (addString.matcher(z).find())
          pruefe(f.getName() + ":" + (i + 1) + " addButton(\"Name\", ...) ohne Hilfezeile", false);
        if (z.contains("new Button(") && z.contains("SWT.PUSH"))
        {
          // SWT-Knopf: Die Hilfezeile muss in den naechsten Zeilen folgen (HilfeButton.setze mit demselben Namen).
          Matcher m = Pattern.compile("(\\w+)\\s*=\\s*new Button\\(").matcher(z);
          String name = m.find() ? m.group(1) : null;
          boolean gefunden = false;
          for (int j = i + 1; j < Math.min(zeilen.length, i + 4) && name != null; ++j)
            gefunden |= !zeilen[j].trim().startsWith("//")
                && (zeilen[j].contains("HilfeButton.setze(" + name + ",") || zeilen[j].contains("HilfeButton.setze(this." + name + ","));
          pruefe(f.getName() + ":" + (i + 1) + " SWT-Knopf ohne Hilfezeile", gefunden);
          ++geprueft;
        }
        if (z.contains("new HilfeButton("))
        {
          // Nach der Beschriftung muss ein nicht leerer Hilfetext (Zeichenkette oder Konstante) vor der Action stehen.
          StringBuilder sb = new StringBuilder(z.substring(z.indexOf("new HilfeButton(") + "new HilfeButton(".length()));
          for (int k = i + 1; k < Math.min(zeilen.length, i + 6) && sb.indexOf("new Action") < 0; ++k)
            sb.append('\n').append(zeilen[k]);
          int ende = sb.indexOf("new Action");
          String vorAction = ende >= 0 ? sb.substring(0, ende) : sb.toString();
          java.util.List<String> teile = argumente(vorAction);
          pruefe(f.getName() + ":" + (i + 1) + " HilfeButton ohne Hilfetext", teile.size() >= 2);
          pruefe(f.getName() + ":" + (i + 1) + " Hilfetext leer", teile.size() < 2 || !teile.get(1).equals("\"\""));
          ++geprueft;
        }
      }
    }
    pruefe("es wurden Knoepfe geprueft", geprueft > 10);

    // Die Seite der Analyse (HTML): jeder Knopf braucht einen Hilfetext (title), der beim Darueberfahren erscheint.
    if (args.length > 1)
    {
      File seite = new File(args[1]);
      pruefe("die Seite der Analyse ist vorhanden: " + seite, seite.isFile());
      if (seite.isFile())
      {
        String html = new String(Files.readAllBytes(seite.toPath()), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("<button\\b([^>]*)>").matcher(html);
        int knoepfe = 0;
        while (m.find())
        {
          ++knoepfe;
          Matcher t = Pattern.compile("\\btitle=\"([^\"]*)\"").matcher(m.group(1));
          boolean ok = t.find() && t.group(1).trim().length() > 0;
          int zeile = html.substring(0, m.start()).split("\n", -1).length;
          pruefe("Analyse-Seite, Zeile " + zeile + ": Knopf ohne Hilfetext (title)", ok);
        }
        pruefe("die Analyse-Seite hat Knoepfe im Quelltext", knoepfe > 10);
        geprueft += knoepfe;
      }
    }
    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler");
      System.exit(1);
    }
    System.out.println("HilfeTest: alles in Ordnung (" + geprueft + " Knoepfe geprueft)");
  }
}

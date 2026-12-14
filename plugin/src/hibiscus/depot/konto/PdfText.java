package hibiscus.depot.konto;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Liest den Text einer PDF-Datei zeilenweise. Benutzt PDFBox, das Hibiscus mitbringt (Ordner lib/pdfbox von Hibiscus); das Plugin liefert
 * keine eigene Bibliothek mit. Die Zeilen sind nach ihrer Lage auf der Seite sortiert, damit die Spalten einer Tabelle in einer Zeile
 * bleiben.
 */
public final class PdfText
{
  private PdfText()
  {
  }

  /**
   * @param datei eine PDF-Datei mit Textebene
   * @return die Zeilen aller Seiten in der Reihenfolge des Dokuments
   * @throws IOException wenn die Datei nicht lesbar oder kein PDF ist
   */
  public static List<String> lesen(File datei) throws IOException
  {
    PDDocument doc = Loader.loadPDF(datei);
    try
    {
      PDFTextStripper s = new PDFTextStripper();
      s.setSortByPosition(true);
      String text = s.getText(doc);
      List<String> zeilen = new ArrayList<String>();
      for (String z : text.split("\\r?\\n"))
        zeilen.add(z);
      return zeilen;
    }
    finally
    {
      doc.close();
    }
  }
}

package hibiscus.depot.konto;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Eine gewaehlte PDF-Datei: entweder der gelesene Auszug oder der Grund, warum er nicht gelesen werden konnte. Die Datei wird nur gelesen,
 * nie veraendert; Zugangsdaten oder Netz gibt es hier nicht.
 */
public final class AuszugDatei
{
  private final File datei;
  private final Auszug auszug;
  private final String fehler;

  private AuszugDatei(File datei, Auszug auszug, String fehler)
  {
    this.datei = datei;
    this.auszug = auszug;
    this.fehler = fehler;
  }

  /**
   * Liest eine PDF-Datei. Wirft nichts: jedes Problem steht danach in {@link #getFehler()}.
   * @param datei die PDF-Datei.
   * @return der Auszug oder der Fehlertext.
   */
  public static AuszugDatei lesen(File datei)
  {
    try
    {
      List<String> zeilen = PdfText.lesen(datei);
      return new AuszugDatei(datei, AuszugParser.lesen(zeilen), null);
    }
    catch (AuszugFehler e)
    {
      return new AuszugDatei(datei, null, e.getMessage());
    }
    catch (IOException e)
    {
      return new AuszugDatei(datei, null, "Die Datei konnte nicht gelesen werden: " + e.getMessage());
    }
    catch (LinkageError e)
    {
      return new AuszugDatei(datei, null, "Das PDF-Lesen von Hibiscus (PDFBox) ist nicht erreichbar: " + e);
    }
    catch (RuntimeException e)
    {
      return new AuszugDatei(datei, null, "Die Datei konnte nicht gelesen werden: " + e);
    }
  }

  public File getDatei()
  {
    return this.datei;
  }

  public String getName()
  {
    return this.datei.getName();
  }

  /** @return der gelesene Auszug oder null, wenn die Datei nicht gelesen werden konnte. */
  public Auszug getAuszug()
  {
    return this.auszug;
  }

  /** @return der Grund, warum die Datei nicht gelesen werden konnte, sonst null. */
  public String getFehler()
  {
    return this.fehler;
  }
}

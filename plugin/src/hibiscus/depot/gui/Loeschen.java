package hibiscus.depot.gui;

import java.util.Date;

import de.willuhn.jameica.gui.dialogs.YesNoDialog;
import de.willuhn.jameica.system.OperationCanceledException;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.model.CsvQuelle;
import hibiscus.depot.model.Depot;
import hibiscus.depot.store.DepotSpeicher;
import hibiscus.depot.store.DepotSpeicher.LoeschZahlen;

/**
 * Die Rueckfragen und Meldungen zum Loeschen eines Papiers aus einem Depot und zum Leeren eines Depots. Die Rueckfrage nennt vorher, was
 * entfernt wird; ein Loeschen laesst sich nicht rueckgaengig machen. Weder "Ja" noch "Nein" ist vorbelegt, Esc bricht ab.
 */
public final class Loeschen
{
  private Loeschen()
  {
  }

  /** "1 Position", "3 Positionen". */
  private static String anzahl(int n, String einzahl, String mehrzahl)
  {
    return n + " " + (n == 1 ? einzahl : mehrzahl);
  }

  /**
   * Der Text der Rueckfrage zum Loeschen eines Papiers.
   * @param name die Bezeichnung des Papiers.
   * @param z was entfernt wuerde.
   * @param csv true bei einem Depot, das aus einer CSV-Datei gerechnet wird (Trade Republic, Bitpanda).
   * @return der Text.
   */
  static String papierText(String name, LoeschZahlen z, boolean csv)
  {
    StringBuilder sb = new StringBuilder();
    sb.append("Das Papier \u201e").append(name).append("\u201c aus diesem Depot l\u00f6schen?\n\nDas wird entfernt:\n");
    if (z.getPositionen() > 0)
    {
      sb.append("\u2022 ").append(anzahl(z.getPositionen(), "Position", "Positionen")).append(" in ").append(anzahl(z.getStaende(), "Stand", "St\u00e4nden"));
      if (z.getLeereStaende() > 0)
        sb.append(" (St\u00e4nde nur mit diesem Papier: ").append(z.getLeereStaende()).append(", sie werden ganz entfernt)");
      sb.append("\n");
    }
    if (z.getUmsaetze() > 0)
      sb.append("\u2022 ").append(anzahl(z.getUmsaetze(), "importierter Umsatz", "importierte Ums\u00e4tze")).append("\n");
    if (z.getBuchungen() > 0)
      sb.append("\u2022 ").append(anzahl(z.getBuchungen(), "Zeile", "Zeilen")).append(" des CSV-Imports\n");
    sb.append("\n");
    if (z.getPositionen() > 0)
      sb.append("Die Summe jedes betroffenen Standes sinkt um den Wert des Papiers. ");
    if (csv)
      sb.append("Bestand und Bargeld werden danach ohne diese Zeilen neu gerechnet; das Bargeld \u00e4ndert sich dadurch (ein gel\u00f6schter Kauf zum Beispiel erh\u00f6ht es). ");
    else
      sb.append("Ein sp\u00e4terer Abruf bringt das Papier zur\u00fcck, solange die Bank es f\u00fchrt. ");
    sb.append("Kurse, Symbole und Klassen bleiben.\n\nDas l\u00e4sst sich nicht r\u00fcckg\u00e4ngig machen.");
    return sb.toString();
  }

  /**
   * Der Text der Rueckfrage zum Leeren eines Depots.
   * @param name der Name des Depots.
   * @param z was entfernt wuerde.
   * @param depot das Depot (Quelle der Daten).
   * @return der Text.
   */
  static String depotText(String name, LoeschZahlen z, Depot depot)
  {
    StringBuilder sb = new StringBuilder();
    sb.append("Das Depot \u201e").append(name).append("\u201c leeren?\n\nDas wird entfernt:\n");
    sb.append("\u2022 ").append(anzahl(z.getStaende(), "gespeicherter Stand", "gespeicherte St\u00e4nde"));
    if (z.getHandStaende() > 0)
      sb.append(" (davon ").append(z.getHandStaende()).append(" von Hand oder als Nachtrag eingetragen)");
    if (z.getPositionen() > 0)
      sb.append("\n\u2022 ").append(anzahl(z.getPositionen(), "Position", "Positionen"));
    if (z.getUmsaetze() > 0)
      sb.append("\n\u2022 ").append(anzahl(z.getUmsaetze(), "importierter Umsatz", "importierte Ums\u00e4tze"));
    if (z.getBuchungen() > 0)
      sb.append("\n\u2022 ").append(anzahl(z.getBuchungen(), "Zeile", "Zeilen")).append(" des CSV-Imports");
    sb.append("\n\n");
    sb.append("Das Depot bleibt in der Liste. Kurse, Symbole, Klassen, Zugangsdaten und Einstellungen bleiben. ");
    if (depot.isCsv())
      sb.append("Danach liest du die CSV-Datei neu ein, wenn du das Depot wieder f\u00fcllen willst.");
    else if (depot.isFlex())
      sb.append("Der n\u00e4chste Abruf bei Interactive Brokers liefert nur den letzten Berichtstag; der bisherige Verlauf ist dann weg.");
    else
      sb.append("Fr\u00fchere St\u00e4nde lassen sich bei der Bank nicht noch einmal abrufen; der n\u00e4chste Abruf liefert nur den heutigen Bestand.");
    sb.append("\n\nDas l\u00e4sst sich nicht r\u00fcckg\u00e4ngig machen.");
    return sb.toString();
  }

  /** Stellt die Frage und liefert die Antwort; Abbrechen, Nein und Esc ergeben false. */
  private static boolean frage(String titel, String text) throws Exception
  {
    try
    {
      YesNoDialog d = new YesNoDialog(YesNoDialog.POSITION_CENTER);
      d.setTitle(titel);
      d.setText(text);
      Boolean ja = (Boolean) d.open();
      return ja != null && ja.booleanValue();
    }
    catch (OperationCanceledException e)
    {
      return false;
    }
  }

  /**
   * Fragt nach und loescht ein Papier aus einem Depot.
   * @param speicher der Speicher.
   * @param depotId die Nummer des Depots.
   * @param schluessel der Schluessel des Papiers (siehe {@link hibiscus.depot.model.Klassen#schluessel(hibiscus.depot.model.Position)}).
   * @param name die Bezeichnung des Papiers fuer die Rueckfrage; darf null sein.
   * @return die Meldung ueber das Ergebnis, oder null, wenn nichts geloescht wurde.
   * @throws ApplicationException wenn zum Papier nichts gespeichert ist oder das Loeschen scheitert.
   */
  public static String papier(DepotSpeicher speicher, int depotId, String schluessel, String name) throws ApplicationException
  {
    String anzeige = name != null && name.trim().length() > 0 ? name.trim() : schluessel;
    try
    {
      LoeschZahlen z = speicher.papierVorschau(depotId, schluessel);
      if (z.istLeer())
        throw new ApplicationException("Zu diesem Papier ist in diesem Depot nichts gespeichert.");
      if (!frage("Papier l\u00f6schen", papierText(anzeige, z, CsvQuelle.fuer(depotId) != null)))
        return null;
      LoeschZahlen getan = speicher.papierLoeschen(depotId, schluessel, new Date());
      return "Papier \u201e" + anzeige + "\u201c gel\u00f6scht: " + anzahl(getan.getPositionen(), "Position", "Positionen") + ", "
          + anzahl(getan.getUmsaetze(), "Umsatz", "Ums\u00e4tze") + ", " + anzahl(getan.getBuchungen(), "CSV-Zeile", "CSV-Zeilen") + ".";
    }
    catch (ApplicationException e)
    {
      throw e;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to delete paper", e);
      throw new ApplicationException("Das Papier konnte nicht gel\u00f6scht werden: " + e.getMessage());
    }
  }

  /**
   * Fragt nach und leert ein Depot.
   * @param speicher der Speicher.
   * @param depot das Depot.
   * @return die Meldung ueber das Ergebnis, oder null, wenn nichts geloescht wurde.
   * @throws ApplicationException wenn das Depot nichts enthaelt oder das Leeren scheitert.
   */
  public static String depot(DepotSpeicher speicher, Depot depot) throws ApplicationException
  {
    try
    {
      LoeschZahlen z = speicher.depotVorschau(depot.getId());
      if (z.istLeer())
        throw new ApplicationException("Dieses Depot enth\u00e4lt nichts, das sich l\u00f6schen lie\u00dfe.");
      if (!frage("Depot leeren", depotText(depot.getName(), z, depot)))
        return null;
      LoeschZahlen getan = speicher.depotLeeren(depot.getId());
      return "Depot \u201e" + depot.getName() + "\u201c geleert: " + anzahl(getan.getStaende(), "Stand", "St\u00e4nde") + ", "
          + anzahl(getan.getPositionen(), "Position", "Positionen") + ", " + anzahl(getan.getUmsaetze(), "Umsatz", "Ums\u00e4tze") + ", "
          + anzahl(getan.getBuchungen(), "CSV-Zeile", "CSV-Zeilen") + " entfernt.";
    }
    catch (ApplicationException e)
    {
      throw e;
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to empty depot", e);
      throw new ApplicationException("Das Depot konnte nicht geleert werden: " + e.getMessage());
    }
  }
}

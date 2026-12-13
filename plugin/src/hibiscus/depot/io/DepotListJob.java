package hibiscus.depot.io;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.List;

import org.kapott.hbci.GV_Result.GVRWPDepotList;
import org.kapott.hbci.GV_Result.GVRWPDepotList.Entry;

import de.willuhn.jameica.hbci.rmi.HibiscusDBObject;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.server.Converter;
import de.willuhn.jameica.hbci.server.hbci.AbstractHBCIJob;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.model.Position;

/**
 * Depotabfrage per FinTS (Geschaeftsvorfall "WPDepotList", Depotaufstellung).
 * Der Auftrag laeuft ueber die normale Hibiscus-Synchronisierung: gleicher Bankzugang,
 * gleiche PIN- und TAN-Abfrage wie bei jedem anderen Abruf. Das Ergebnis wird nur an den
 * Listener gemeldet. Es wird nichts gespeichert und es entstehen keine Umsaetze.
 */
public class DepotListJob extends AbstractHBCIJob
{
  private final Konto konto;
  private final DepotAbrufListener listener;

  /**
   * ct.
   * @param konto das Depotkonto in Hibiscus.
   * @param depotnummer optional: Depotnummer, falls sie von der Kontonummer des Hibiscus-Kontos abweicht.
   * @param unterkonto optional: Unterkonto (bei comdirect "Depot"), falls es vom Hibiscus-Konto abweicht. Gilt nur zusammen mit einer Depotnummer.
   * @param listener wird nach dem Abruf benachrichtigt (darf null sein).
   * @throws ApplicationException
   * @throws RemoteException
   */
  public DepotListJob(Konto konto, String depotnummer, String unterkonto, DepotAbrufListener listener) throws ApplicationException, RemoteException
  {
    if (konto == null)
      throw new ApplicationException("Bitte w\u00e4hlen Sie ein Konto aus");

    this.konto = konto;
    this.listener = listener;

    org.kapott.hbci.structures.Konto k = Converter.HibiscusKonto2HBCIKonto(konto);
    if (depotnummer != null && depotnummer.trim().length() > 0)
    {
      k.number = depotnummer.trim();
      k.subnumber = (unterkonto != null && unterkonto.trim().length() > 0) ? unterkonto.trim() : null;
    }
    setJobParam("my", k);
  }

  @Override
  public String getIdentifier()
  {
    return "WPDepotList";
  }

  @Override
  public String getName() throws RemoteException
  {
    return "Depotabruf " + this.konto.getLongName();
  }

  @Override
  protected HibiscusDBObject getContext()
  {
    return this.konto;
  }

  @Override
  protected void markExecuted() throws RemoteException, ApplicationException
  {
    ProbeErgebnis ergebnis = null;
    try
    {
      GVRWPDepotList result = (GVRWPDepotList) getJobResult();
      List<Position> positionen = new ArrayList<Position>();
      Entry[] entries = result != null ? result.getEntries() : null;
      if (entries != null)
      {
        for (Entry e : entries)
          positionen.addAll(DepotListMapper.convert(e));
      }
      Logger.info("hibiscus.depot: depot list received, positions: " + positionen.size());
      ergebnis = ProbeErgebnis.ok(positionen);
    }
    catch (Exception e)
    {
      Logger.error("hibiscus.depot: unable to read depot list", e);
      ergebnis = ProbeErgebnis.fehler("Die Antwort der Bank konnte nicht ausgewertet werden: " + e.getMessage());
    }
    notifyListener(ergebnis);
  }

  @Override
  protected String markFailed(String error) throws RemoteException, ApplicationException
  {
    Logger.warn("hibiscus.depot: depot list failed");
    notifyListener(ProbeErgebnis.fehler(error));
    return error;
  }

  @Override
  protected void markCancelled() throws RemoteException, ApplicationException
  {
    Logger.info("hibiscus.depot: depot list cancelled");
    notifyListener(ProbeErgebnis.abgebrochen());
  }

  private void notifyListener(ProbeErgebnis ergebnis)
  {
    if (this.listener == null)
      return;
    try
    {
      this.listener.abrufBeendet(ergebnis);
    }
    catch (Throwable t)
    {
      Logger.error("hibiscus.depot: listener failed", t);
    }
  }
}

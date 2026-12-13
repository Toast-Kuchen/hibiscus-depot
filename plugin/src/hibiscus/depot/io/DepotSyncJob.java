package hibiscus.depot.io;

import java.rmi.RemoteException;

import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.server.hbci.AbstractHBCIJob;
import de.willuhn.jameica.hbci.synchronize.hbci.HBCISynchronizeJob;
import de.willuhn.jameica.hbci.synchronize.jobs.AbstractSynchronizeJob;
import de.willuhn.util.ApplicationException;

/**
 * Synchronisierungs-Job fuer die Depotabfrage. Er gehoert nicht zur normalen Synchronisierung
 * ("Alle Konten abrufen"), sondern wird nur gezielt aus der Depot-Ansicht gestartet.
 */
public class DepotSyncJob extends AbstractSynchronizeJob implements HBCISynchronizeJob
{
  /** Kontext: optionale Depotnummer (String). */
  public final static String CTX_DEPOTNUMMER = "hibiscus.depot.ctx.depotnummer";

  /** Kontext: optionales Unterkonto (String), nur zusammen mit der Depotnummer. */
  public final static String CTX_UNTERKONTO = "hibiscus.depot.ctx.unterkonto";

  /** Kontext: {@link DepotAbrufListener}, der das Ergebnis erhaelt. */
  public final static String CTX_LISTENER = "hibiscus.depot.ctx.listener";

  @Override
  public boolean isRecurring()
  {
    return false;
  }

  @Override
  public String getName() throws ApplicationException
  {
    try
    {
      Konto k = getKonto();
      return "Depotabruf" + (k != null ? ": " + k.getLongName() : "");
    }
    catch (RemoteException re)
    {
      throw new ApplicationException(re.getMessage());
    }
  }

  @Override
  public void configure() throws ApplicationException
  {
    // Keine eigene Konfiguration.
  }

  @Override
  public AbstractHBCIJob[] createHBCIJobs() throws RemoteException, ApplicationException
  {
    Konto k = getKonto();
    if (k == null)
      k = (Konto) getContext(CTX_ENTITY);

    String nummer = (String) getContext(CTX_DEPOTNUMMER);
    DepotAbrufListener listener = (DepotAbrufListener) getContext(CTX_LISTENER);
    String unterkonto = (String) getContext(CTX_UNTERKONTO);
    return new AbstractHBCIJob[] { new DepotListJob(k, nummer, unterkonto, listener) };
  }
}

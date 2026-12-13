package hibiscus.depot.io;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

import de.willuhn.annotation.Lifecycle;
import de.willuhn.annotation.Lifecycle.Type;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.synchronize.hbci.AbstractHBCISynchronizeJobProvider;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJob;

/**
 * Meldet den Depotabruf bei der FinTS-Synchronisierung von Hibiscus an, damit er dieselbe
 * Bankverbindung samt PIN- und TAN-Abfrage nutzt.
 * Der Provider liefert bewusst keine Jobs fuer die normale Gesamt-Synchronisierung.
 */
@Lifecycle(Type.CONTEXT)
public class DepotSyncJobProvider extends AbstractHBCISynchronizeJobProvider
{
  private final static List<Class<? extends SynchronizeJob>> JOBS = new ArrayList<Class<? extends SynchronizeJob>>();

  static
  {
    JOBS.add(DepotSyncJob.class);
  }

  @Override
  public List<SynchronizeJob> getSynchronizeJobs(Konto k)
  {
    // Der Depotabruf ist nicht Teil von "Alle Konten abrufen".
    return new LinkedList<SynchronizeJob>();
  }

  @Override
  public List<Class<? extends SynchronizeJob>> getJobTypes()
  {
    return JOBS;
  }

  @Override
  public boolean supports(Class<? extends SynchronizeJob> type, Konto k)
  {
    return true;
  }

  @Override
  public int compareTo(Object o)
  {
    return 1;
  }
}

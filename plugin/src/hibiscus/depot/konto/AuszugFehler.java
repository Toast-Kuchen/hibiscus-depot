package hibiscus.depot.konto;

/** Die Datei ist kein lesbarer easybank-Kontoauszug oder wichtige Angaben fehlen. Die Meldung ist fuer den Anwender gedacht. */
public class AuszugFehler extends Exception
{
  private static final long serialVersionUID = 1L;

  public AuszugFehler(String meldung)
  {
    super(meldung);
  }

  public AuszugFehler(String meldung, Throwable ursache)
  {
    super(meldung, ursache);
  }
}

package hibiscus.depot.io;

import java.io.File;
import java.io.IOException;

import hibiscus.depot.model.CsvQuelle;

/**
 * W\u00e4hlt zum Depot den passenden Leser f\u00fcr die CSV-Datei der Bank.
 */
public final class CsvImport
{
  private CsvImport()
  {
  }

  /**
   * @param quelle die Bank.
   * @param datei die Datei.
   * @return der Inhalt.
   * @throws IOException wenn die Datei nicht gelesen werden kann oder nicht von dieser Bank ist.
   */
  public static CsvErgebnis lies(CsvQuelle quelle, File datei) throws IOException
  {
    if (quelle == CsvQuelle.TRADE_REPUBLIC)
      return TradeRepublicLeser.lies(datei);
    if (quelle == CsvQuelle.BITPANDA)
      return BitpandaLeser.lies(datei);
    throw new IOException("F\u00fcr diese Bank gibt es keinen Import.");
  }
}

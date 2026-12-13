package hibiscus.depot.model;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Ein Kurs eines Wertpapiers an einem Tag mit Angabe der Quelle, z.B. "Manuell". Dient dazu, Nachtraege
 * mit denselben Kursen wiederholen zu koennen.
 */
public class Kurs
{
  /**
   * Der Schluessel, unter dem die Kurse eines Papiers gespeichert und gesucht werden: die ISIN. Papiere ohne ISIN (zum Beispiel
   * Optionen) bekommen aus ihrem Namen einen kurzen Schluessel mit vorangestelltem Tilde, damit er in die Spalte der ISIN passt
   * (zwoelf Zeichen) und mit keiner echten ISIN verwechselt wird.
   * @param isin die ISIN oder null.
   * @param name die Bezeichnung oder null.
   * @return der Schluessel oder null, wenn weder ISIN noch Bezeichnung da sind.
   */
  public static String schluessel(String isin, String name)
  {
    if (isin != null && isin.trim().length() > 0)
      return isin.trim();
    if (name == null || name.trim().length() == 0)
      return null;
    java.util.zip.CRC32 crc = new java.util.zip.CRC32();
    byte[] b = name.trim().toUpperCase(java.util.Locale.ROOT).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    crc.update(b, 0, b.length);
    String hex = Long.toHexString(crc.getValue());
    while (hex.length() < 8)
      hex = "0" + hex;
    return "~" + hex;
  }


  private String isin;
  private Date tag;
  private BigDecimal kurs;
  private String einheit;
  private String quelle;

  public String getIsin()
  {
    return this.isin;
  }

  public void setIsin(String isin)
  {
    this.isin = isin;
  }

  public Date getTag()
  {
    return this.tag;
  }

  public void setTag(Date tag)
  {
    this.tag = tag;
  }

  public BigDecimal getKurs()
  {
    return this.kurs;
  }

  public void setKurs(BigDecimal kurs)
  {
    this.kurs = kurs;
  }

  /**
   * @return "%" bei Anleihen, sonst die Waehrung.
   */
  public String getEinheit()
  {
    return this.einheit;
  }

  public void setEinheit(String einheit)
  {
    this.einheit = einheit;
  }

  public String getQuelle()
  {
    return this.quelle;
  }

  public void setQuelle(String quelle)
  {
    this.quelle = quelle;
  }
}

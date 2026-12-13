package hibiscus.depot.model;

import java.util.Locale;

/**
 * Die Anlageklassen, nach denen die Papiere gruppiert und sortiert werden. Die Reihenfolge der Konstanten ist die Reihenfolge in den
 * Listen: Bargeld zuerst, "Nicht zugeordnet" zuletzt.
 * <p>
 * Eine Klasse kommt nur dort her, wo eine Quelle sie liefert (Export der Bank, Bericht von Interactive Brokers, Kursquelle) oder
 * wo der Benutzer sie zugeordnet hat. Es wird nicht aus dem Namen eines Papiers geraten: Was keine Quelle nennt, bleibt
 * "Nicht zugeordnet".
 */
public enum Anlageklasse
{
  BARGELD("Bargeld"),
  ETF("ETFs/Fonds"),
  AKTIE("Aktien"),
  ANLEIHE("Anleihen"),
  KRYPTO("Krypto"),
  OPTIONSSCHEIN("Optionsscheine"),
  OPTION("Optionen"),
  SONSTIGES("Sonstiges"),
  UNBEKANNT("Nicht zugeordnet");

  private final String name;

  private Anlageklasse(String name)
  {
    this.name = name;
  }

  /** @return die Bezeichnung, wie sie angezeigt und gespeichert wird. */
  public String getName()
  {
    return this.name;
  }

  /** @return true bei "Nicht zugeordnet". */
  public boolean istUnbekannt()
  {
    return this == UNBEKANNT;
  }

  /**
   * @param name die gespeicherte oder angezeigte Bezeichnung.
   * @return die Klasse oder null, wenn der Name keine Klasse ist.
   */
  public static Anlageklasse ausName(String name)
  {
    if (name == null)
      return null;
    String n = name.trim();
    for (Anlageklasse k : values())
    {
      if (k.name.equalsIgnoreCase(n))
        return k;
    }
    return null;
  }

  /**
   * Die Klasse aus der Angabe einer Bank oder von Interactive Brokers (Trade Republic: asset_class, Bitpanda: Asset class, Flex:
   * assetCategory). Unbekannte Angaben ergeben null, damit sie nicht fuer eine Klasse gehalten werden.
   * @param angabe die Angabe der Quelle, zum Beispiel STOCK, FUND, CRYPTO, BOND, STK, WAR, OPT.
   * @param unterart eine genauere Angabe (Flex: subCategory, zum Beispiel ETF oder Common) oder null. Bei Flex ist STK ohne Unterart
   * weder Aktie noch ETF (beides heisst STK): dann ergibt sich keine Klasse.
   * @return die Klasse oder null.
   */
  public static Anlageklasse ausQuelle(String angabe, String unterart)
  {
    String a = angabe == null ? "" : angabe.trim().toUpperCase(Locale.ROOT);
    String u = unterart == null ? "" : unterart.trim().toUpperCase(Locale.ROOT);
    if (a.length() == 0)
      return null;
    if (a.equals("CRYPTO") || a.equals("CRYPTOCURRENCY") || a.equals("CRYPT"))
      return KRYPTO;
    if (a.equals("FUND") || a.equals("ETF") || a.equals("MUTUALFUND") || a.equals("ETC") || a.equals("ETN"))
      return ETF;
    if (a.equals("STOCK") || a.equals("EQUITY") || a.equals("SHARE"))
      return AKTIE;
    if (a.equals("STK"))
    {
      // Interactive Brokers meldet Aktien und ETFs beide als STK; nur die Unterart (subCategory) unterscheidet sie.
      if (u.contains("ETF") || u.contains("FUND"))
        return ETF;
      if (u.contains("COMMON") || u.contains("ADR") || u.contains("PREFERRED") || u.contains("REIT") || u.contains("ORDINARY"))
        return AKTIE;
      return null;
    }
    if (a.equals("BOND") || a.equals("BND") || a.equals("BILL"))
      return ANLEIHE;
    if (a.equals("WAR") || a.equals("WARRANT") || a.equals("DERIVATIVE") || a.equals("CERTIFICATE"))
      return OPTIONSSCHEIN;
    if (a.equals("OPT") || a.equals("OPTION") || a.equals("FOP"))
      return OPTION;
    if (a.equals("CASH") || a.equals("FIAT") || a.equals("CSH"))
      return BARGELD;
    if (a.equals("FUT") || a.equals("CFD") || a.equals("COMMODITY") || a.equals("METAL") || a.equals("CMDTY") || a.equals("FXCFD"))
      return SONSTIGES;
    return null;
  }

  /**
   * Die Klasse aus dem Typ, den Yahoo zu einem Symbol meldet (instrumentType). Nur eindeutige Typen ergeben eine Klasse; was Yahoo
   * sonst meldet (Index, Waehrung, Terminkontrakt ...), bleibt ohne Klasse.
   * @param typ der Typ von Yahoo, zum Beispiel EQUITY, ETF, MUTUALFUND, CRYPTOCURRENCY, OPTION.
   * @return die Klasse oder null.
   */
  public static Anlageklasse ausYahoo(String typ)
  {
    String t = typ == null ? "" : typ.trim().toUpperCase(Locale.ROOT);
    if (t.equals("EQUITY"))
      return AKTIE;
    if (t.equals("ETF") || t.equals("MUTUALFUND"))
      return ETF;
    if (t.equals("CRYPTOCURRENCY"))
      return KRYPTO;
    if (t.equals("OPTION"))
      return OPTION;
    return null;
  }
}

package hibiscus.depot.io;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import hibiscus.depot.model.Anlageklasse;
import hibiscus.depot.model.FlexBericht;
import hibiscus.depot.model.Position;

/**
 * Liest einen Flex-Bericht (XML) von Interactive Brokers. Gebraucht werden zwei Abschnitte der Abfrage:
 * das Nettovermoegen in der Basiswaehrung (Element EquitySummaryByReportDateInBase, eine Zeile je Berichtstag) und,
 * wenn gewuenscht, die offenen Positionen (Element OpenPosition, Detailstufe Summary).
 *
 * Es wird nichts geschaetzt: Fehlt ein noetiges Feld, bricht das Lesen mit einer Meldung ab, die sagt, welches Feld in der
 * Abfrage zu ergaenzen ist. Werte in Fremdwaehrung werden nur mit dem Kurs umgerechnet, den IBKR selbst im Bericht
 * liefert (fxRateToBase); der Kurs steht bei der Position. Der Lesecode ist vom Netzzugriff getrennt und wird mit
 * erfundenen Berichten getestet. Der Bericht wird als XML ohne DTD und ohne externe Entitaeten gelesen.
 */
public class FlexLeser
{
  /** Quelle der Staende aus einem Flex-Bericht. */
  public final static String QUELLE = "Flex";
  /** Bezeichnung der Zeile fuer den Rest zwischen Nettovermoegen und Positionen. */
  public final static String REST_NAME = "Bargeld und Abgrenzungen";

  private final static BigDecimal KLEIN = new BigDecimal("0.005");
  private final static Pattern ISIN = Pattern.compile("[A-Z]{2}[A-Z0-9]{9}[0-9]");
  private final static String NAV = "EquitySummaryByReportDateInBase";

  /**
   * Liest XML sicher: ohne DTD und ohne externe Entitaeten.
   * @param xml der Text.
   * @return das Dokument.
   * @throws IOException wenn der Text kein lesbares XML ist.
   */
  public static Document dokument(String xml) throws IOException
  {
    if (xml == null)
      throw new IOException("Die Antwort von Interactive Brokers ist leer.");
    String text = xml;
    if (text.length() > 0 && text.charAt(0) == '\ufeff')
      text = text.substring(1);
    text = text.trim();
    if (text.length() == 0)
      throw new IOException("Die Antwort von Interactive Brokers ist leer.");
    try
    {
      DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
      f.setNamespaceAware(false);
      f.setXIncludeAware(false);
      f.setExpandEntityReferences(false);
      f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      boolean doctypeAus = merke(f, "http://apache.org/xml/features/disallow-doctype-decl", true);
      boolean allgemein = merke(f, "http://xml.org/sax/features/external-general-entities", false);
      boolean parameter = merke(f, "http://xml.org/sax/features/external-parameter-entities", false);
      merke(f, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
      if (!doctypeAus && !(allgemein && parameter))
        throw new IOException("Der XML-Leser dieses Rechners l\u00e4sst sich nicht sicher einstellen. Der Bericht wird nicht gelesen.");
      DocumentBuilder b = f.newDocumentBuilder();
      b.setErrorHandler(null);
      return b.parse(new InputSource(new StringReader(text)));
    }
    catch (IOException e)
    {
      throw e;
    }
    catch (Exception e)
    {
      throw new IOException("Die Antwort von Interactive Brokers ist kein lesbares XML. Ist in der Flex-Query das Format XML eingestellt?");
    }
  }

  private static boolean merke(DocumentBuilderFactory f, String feature, boolean wert)
  {
    try
    {
      f.setFeature(feature, wert);
      return true;
    }
    catch (Exception e)
    {
      return false;
    }
  }

  /**
   * Liest einen Flex-Bericht.
   * @param xml der Bericht.
   * @return der Inhalt, die Berichtstage aufsteigend.
   * @throws IOException wenn der Bericht nicht lesbar ist oder ein noetiges Feld oder Abschnitt fehlt.
   */
  public static FlexBericht lies(String xml) throws IOException
  {
    Document doc = dokument(xml);
    Element root = doc.getDocumentElement();
    if (!"FlexQueryResponse".equals(root.getTagName()))
      throw new IOException("Das ist kein Flex-Bericht (Wurzelelement \u201e" + kurz(root.getTagName()) + "\u201c).");

    // Nettovermoegen je Berichtstag, bei mehreren Konten zusammengezaehlt
    Map<String, BigDecimal> nav = new TreeMap<String, BigDecimal>();
    // Cash je Berichtstag (Cash plus Zins- und Dividendenabgrenzung); fehlt das Feld Cash bei einem Konto, ist der Tag unbekannt
    Map<String, BigDecimal> cash = new TreeMap<String, BigDecimal>();
    Set<String> cashUnbekannt = new HashSet<String>();
    Set<String> gesehen = new HashSet<String>();
    Set<String> konten = new LinkedHashSet<String>();
    String basis = null;
    for (Element e : elemente(root, NAV))
    {
      String konto = attr(e, "accountId");
      String tagText = pflicht(e, "reportDate", NAV);
      Date tag = tag(tagText, "reportDate");
      String waehrung = pflicht(e, "currency", NAV);
      BigDecimal total = zahl(pflicht(e, "total", NAV), "total");
      if (basis == null)
        basis = waehrung;
      else if (!basis.equals(waehrung))
        throw new IOException("Der Bericht enth\u00e4lt Konten mit verschiedenen Basisw\u00e4hrungen (" + basis + " und " + waehrung
            + "). Das wird nicht zusammengez\u00e4hlt.");
      String schluessel = (konto != null ? konto : "") + "|" + schluessel(tag);
      if (!gesehen.add(schluessel))
        throw new IOException("Der Bericht enth\u00e4lt den Tag " + anzeige(tag) + " mehrfach f\u00fcr dasselbe Konto.");
      konten.add(konto != null ? konto : "");
      String k = schluessel(tag);
      BigDecimal alt = nav.get(k);
      nav.put(k, alt == null ? total : alt.add(total));
      BigDecimal c = cashTag(e);
      if (c == null)
        cashUnbekannt.add(k);
      else
      {
        BigDecimal altCash = cash.get(k);
        cash.put(k, altCash == null ? c : altCash.add(c));
      }
    }
    if (nav.size() == 0)
      throw new IOException("Der Bericht enth\u00e4lt keinen Abschnitt \u201eNettoverm\u00f6genswert (NAV) in der Basisw\u00e4hrung\u201c "
          + "(Net Asset Value in Base, Element " + NAV + ") oder er ist leer. Bitte den Abschnitt in der Flex-Query erg\u00e4nzen "
          + "(siehe docs/IBKR-FLEX.md).");

    // Positionen je Berichtstag
    List<Element> zeilen = elemente(root, "OpenPosition");
    boolean summary = false;
    for (Element e : zeilen)
    {
      String lod = attr(e, "levelOfDetail");
      if (lod == null || "SUMMARY".equalsIgnoreCase(lod))
        summary = true;
    }
    if (zeilen.size() > 0 && !summary)
      throw new IOException("Die offenen Positionen kommen als Einzellots. Bitte in der Flex-Query die Zusammenfassung (Summary) "
          + "statt Lot w\u00e4hlen.");

    Map<String, List<Position>> proTag = new TreeMap<String, List<Position>>();
    for (Element e : zeilen)
    {
      String lod = attr(e, "levelOfDetail");
      if (lod != null && !"SUMMARY".equalsIgnoreCase(lod))
        continue;
      Position p = position(e, basis);
      String k = schluessel(p.getStichtag());
      List<Position> l = proTag.get(k);
      if (l == null)
      {
        l = new ArrayList<Position>();
        proTag.put(k, l);
      }
      l.add(p);
    }

    FlexBericht bericht = new FlexBericht();
    bericht.setKonten(Math.max(1, konten.size()));
    if (konten.size() > 1)
      bericht.getHinweise().add("Der Bericht enth\u00e4lt " + konten.size() + " Konten; sie sind zusammengez\u00e4hlt.");
    for (Map.Entry<String, BigDecimal> en : nav.entrySet())
    {
      Date tag = tag(en.getKey(), "reportDate");
      FlexBericht.Tag t = new FlexBericht.Tag(tag, en.getValue(), basis);
      if (!cashUnbekannt.contains(en.getKey()))
        t.setBargeld(cash.get(en.getKey()));
      List<Position> l = proTag.remove(en.getKey());
      if (l != null)
      {
        BigDecimal summe = BigDecimal.ZERO;
        for (Position p : l)
        {
          t.getPositionen().add(p);
          summe = summe.add(p.getWert());
        }
        BigDecimal rest = en.getValue().subtract(summe);
        if (rest.abs().compareTo(KLEIN) >= 0)
        {
          Position r = new Position();
          r.setName(REST_NAME);
          r.setKlasse(Anlageklasse.BARGELD.getName());
          r.setWert(rest);
          r.setWertWaehrung(basis);
          r.setKursArt("Rest aus dem Nettoverm\u00f6gen (Bargeld, Zinsen, Abgrenzungen)");
          r.setStichtag(tag);
          r.setQuelle(QUELLE);
          t.getPositionen().add(r);
        }
      }
      bericht.getTage().add(t);
    }
    for (Map.Entry<String, List<Position>> en : proTag.entrySet())
      bericht.getHinweise().add("Positionen vom " + anzeige(tag(en.getKey(), "reportDate"))
          + " ohne Nettoverm\u00f6gen im Bericht wurden nicht \u00fcbernommen.");
    return bericht;
  }

  /**
   * Das Cash einer Nettovermoegen-Zeile: Feld cash plus Zinsabgrenzung (interestAccruals) und Dividendenabgrenzung (dividendAccruals),
   * die zusammen mit dem Cash den Teil des Vermoegens ausmachen, der nicht in Papieren steckt. Fehlt cash, ist das Cash unbekannt;
   * fehlt eine Abgrenzung, zaehlt sie 0.
   * @return das Cash oder null.
   */
  private static BigDecimal cashTag(Element e) throws IOException
  {
    String c = attr(e, "cash");
    if (c == null)
      return null;
    BigDecimal summe = zahl(c, "cash");
    String zins = attr(e, "interestAccruals");
    if (zins != null)
      summe = summe.add(zahl(zins, "interestAccruals"));
    String div = attr(e, "dividendAccruals");
    if (div != null)
      summe = summe.add(zahl(div, "dividendAccruals"));
    return summe;
  }

  private static Position position(Element e, String basis) throws IOException
  {
    String art = "OpenPosition";
    Date tag = tag(pflicht(e, "reportDate", art), "reportDate");
    String waehrung = pflicht(e, "currency", art);
    BigDecimal stueck = zahl(pflicht(e, "position", art), "position");
    BigDecimal wertOriginal = zahl(pflicht(e, "positionValue", art), "positionValue");
    String fxText = attr(e, "fxRateToBase");
    BigDecimal fx;
    if (fxText != null)
      fx = zahl(fxText, "fxRateToBase");
    else if (waehrung.equals(basis))
      fx = BigDecimal.ONE;
    else
      throw new IOException("Bei einer Position in " + waehrung + " fehlt das Feld fxRateToBase (FX Rate To Base). "
          + "Bitte in der Flex-Query bei den offenen Positionen erg\u00e4nzen.");
    if (fx.signum() <= 0)
      throw new IOException("Das Feld fxRateToBase hat keinen g\u00fcltigen Wert.");

    BigDecimal faktor = BigDecimal.ONE;
    String mult = attr(e, "multiplier");
    if (mult != null)
    {
      faktor = zahl(mult, "multiplier");
      if (faktor.signum() <= 0)
        faktor = BigDecimal.ONE;
    }

    Position p = new Position();
    String name = attr(e, "description");
    if (name == null)
      name = attr(e, "symbol");
    if (name == null)
      name = "Position";
    p.setName(kuerze(name, 255));
    String isin = attr(e, "isin");
    if (isin != null && ISIN.matcher(isin.toUpperCase()).matches())
      p.setIsin(isin.toUpperCase());
    p.setStueck(stueck);
    p.setBestandsart("St\u00fcck");
    // Die Anlageklasse nur, wenn der Bericht sie nennt (die Attribute muessen in der Flex-Query angekreuzt sein).
    Anlageklasse klasse = Anlageklasse.ausQuelle(attr(e, "assetCategory"), attr(e, "subCategory"));
    if (klasse != null)
      p.setKlasse(klasse.getName());
    String mark = attr(e, "markPrice");
    if (mark != null)
    {
      p.setKurs(zahl(mark, "markPrice"));
      p.setKursEinheit(waehrung);
      p.setKursZeit(tag);
      // Kurs je Stueck in Basiswaehrung (IBKR-Kurs vom Berichtstag), fuer den Kursverlauf. Nur wenn Bestand mal Kurs mal Faktor zum
      // Positionswert passt: bei Anleihen steht der Kurs in Prozent des Nennwerts, daraus waere kein Kurs je Stueck abzuleiten.
      BigDecimal erwartet = stueck.multiply(p.getKurs()).multiply(faktor);
      if (erwartet.subtract(wertOriginal).abs().compareTo(wertOriginal.abs().multiply(new BigDecimal("0.01")).add(new BigDecimal("0.01"))) <= 0)
        p.setKursEuro(p.getKurs().multiply(fx).setScale(6, RoundingMode.HALF_UP));
    }
    p.setWert(wertOriginal.multiply(fx).setScale(6, RoundingMode.HALF_UP));
    p.setWertWaehrung(basis);
    String cost = attr(e, "costBasisPrice");
    if (cost != null)
    {
      // Je Stueck (bei Optionen je Kontrakt, also mit dem Multiplikator): Bestand mal Einstandskurs ist der Einstandswert.
      p.setEinstandskurs(zahl(cost, "costBasisPrice").multiply(faktor));
      p.setEinstandEinheit(waehrung);
    }

    StringBuilder sb = new StringBuilder("IBKR-Berichtspreis");
    if (faktor.compareTo(BigDecimal.ONE) != 0)
      sb.append(", Faktor ").append(faktor.stripTrailingZeros().toPlainString());
    if (!waehrung.equals(basis))
      sb.append(", ").append(wertOriginal.setScale(2, RoundingMode.HALF_UP).toPlainString()).append(' ').append(waehrung)
          .append(" zum IBKR-Kurs vom Berichtstag (1 ").append(waehrung).append(" = ").append(fx.stripTrailingZeros().toPlainString())
          .append(' ').append(basis).append(')');
    p.setKursArt(kuerze(sb.toString(), 250));
    p.setStichtag(tag);
    p.setQuelle(QUELLE);
    return p;
  }

  private static List<Element> elemente(Element wurzel, String name)
  {
    NodeList nl = wurzel.getElementsByTagName(name);
    List<Element> l = new ArrayList<Element>();
    for (int i = 0; i < nl.getLength(); ++i)
      l.add((Element) nl.item(i));
    return l;
  }

  /** @return der Wert des Attributs, getrimmt, oder null wenn es fehlt oder leer ist. */
  private static String attr(Element e, String name)
  {
    if (!e.hasAttribute(name))
      return null;
    String v = e.getAttribute(name).trim();
    return v.length() == 0 ? null : v;
  }

  private static String pflicht(Element e, String name, String abschnitt) throws IOException
  {
    String v = attr(e, name);
    if (v == null)
      throw new IOException("Im Bericht fehlt das Feld \u201e" + name + "\u201c (Abschnitt " + abschnitt + "). "
          + "Bitte in der Flex-Query ausw\u00e4hlen (siehe docs/IBKR-FLEX.md).");
    return v;
  }

  private static BigDecimal zahl(String s, String feld) throws IOException
  {
    try
    {
      return new BigDecimal(s.trim());
    }
    catch (NumberFormatException e)
    {
      throw new IOException("Das Feld \u201e" + feld + "\u201c enth\u00e4lt keine Zahl. Ist in der Flex-Query der Dezimaltrenner Punkt eingestellt?");
    }
  }

  /** @return der Tag; erlaubt sind yyyyMMdd und yyyy-MM-dd. */
  private static Date tag(String s, String feld) throws IOException
  {
    String t = s.trim();
    String format = t.length() == 8 ? "yyyyMMdd" : "yyyy-MM-dd";
    try
    {
      SimpleDateFormat f = new SimpleDateFormat(format);
      f.setLenient(false);
      return f.parse(t);
    }
    catch (ParseException e)
    {
      throw new IOException("Das Feld \u201e" + feld + "\u201c enth\u00e4lt kein Datum. Bitte in der Flex-Query das Datumsformat yyyyMMdd einstellen.");
    }
  }

  private static String schluessel(Date d)
  {
    return new SimpleDateFormat("yyyyMMdd").format(d);
  }

  private static String anzeige(Date d)
  {
    return new SimpleDateFormat("dd.MM.yyyy").format(d);
  }

  private static String kurz(String s)
  {
    return kuerze(s, 40);
  }

  private static String kuerze(String s, int max)
  {
    return s.length() <= max ? s : s.substring(0, max);
  }
}

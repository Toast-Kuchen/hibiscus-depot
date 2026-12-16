package hibiscus.depot.konto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import hibiscus.depot.konto.KontoPruefung.Stufe;

/**
 * Prueft den Abgleich der Offline-Konten mit den PDF-Auszuegen (Suche nach einem passenden Konto, Urteil ueber Saldo und Inhalt) mit
 * erfundenen Konten und dem erfundenen Auszug aus dem AuszugTest (Zeitraum 11.09. bis 11.10.2030, Alter Saldo 1.000,00, Neuer Saldo 499,50).
 */
public class KontoTest
{
  private static int fehler = 0;

  private static void pruefe(boolean ok, String text)
  {
    if (ok)
      System.out.println("ok   " + text);
    else
    {
      System.out.println("FEHL " + text);
      fehler++;
    }
  }

  private static KontoInhalt konto(String name, String nr, String iban, Long saldo, long anzahl, LocalDate erster, LocalDate letzter)
  {
    return new KontoInhalt("1", name, nr, iban, "Kreditkartenkonto", saldo, anzahl, erster, letzter);
  }

  private static LocalDate tag(int j, int m, int t)
  {
    return LocalDate.of(j, m, t);
  }

  public static void main(String[] args) throws Exception
  {
    Auszug a = AuszugParser.lesen(AuszugTest.zeilen());
    List<Auszug> liste = Collections.singletonList(a);
    List<Auszug> keine = new ArrayList<Auszug>();

    // Urteil
    KontoPruefung.Urteil u = KontoPruefung.bewerten(konto("Karte", "1", null, Long.valueOf(0), 0, null, null), keine);
    pruefe(u.getStufe() == Stufe.KEINE_AUSZUEGE, "ohne PDF: noch kein Urteil");

    u = KontoPruefung.bewerten(konto("Karte", "1", null, Long.valueOf(0), 0, null, null), liste);
    pruefe(u.getStufe() == Stufe.PASST && u.getText().contains("Leer"), "leeres Konto mit Saldo 0 passt: " + u.getText());
    u = KontoPruefung.bewerten(konto("Karte", "1", null, null, 0, null, null), liste);
    pruefe(u.getStufe() == Stufe.PASST, "leeres Konto ohne Saldo passt");
    u = KontoPruefung.bewerten(konto("Karte", "1", null, Long.valueOf(100000), 0, null, null), liste);
    pruefe(u.getStufe() == Stufe.PASST, "leeres Konto mit dem Alten Saldo passt");
    u = KontoPruefung.bewerten(konto("Karte", "1", null, Long.valueOf(5000), 0, null, null), liste);
    pruefe(u.getStufe() == Stufe.HINWEIS && u.getText().contains("50,00"), "leeres Konto mit fremdem Saldo: Hinweis");

    u = KontoPruefung.bewerten(konto("Karte", "1", null, Long.valueOf(100000), 12, tag(2030, 1, 3), tag(2030, 9, 10)), liste);
    pruefe(u.getStufe() == Stufe.PASST && u.getText().contains("12 Ums"), "Konto schliesst an den Alten Saldo an");
    u = KontoPruefung.bewerten(konto("Karte", "1", null, Long.valueOf(99000), 12, tag(2030, 1, 3), tag(2030, 9, 10)), liste);
    pruefe(u.getStufe() == Stufe.PROBLEM && u.getText().contains("10,00"), "Saldo weicht ab: Problem mit dem Unterschied");
    u = KontoPruefung.bewerten(konto("Karte", "1", null, Long.valueOf(49950), 12, tag(2030, 1, 3), tag(2030, 10, 11)), liste);
    pruefe(u.getStufe() == Stufe.HINWEIS && u.getText().contains("schon eingetragen"), "Saldo ist der Neue Saldo: vermutlich schon eingetragen");
    u = KontoPruefung.bewerten(konto("Karte", "1", null, Long.valueOf(7777), 12, tag(2030, 1, 3), tag(2030, 9, 30)), liste);
    pruefe(u.getStufe() == Stufe.PROBLEM && u.getText().contains("doppelte"), "Umsaetze im Zeitraum des Auszugs: Problem");
    u = KontoPruefung.bewerten(konto("Karte", "1", null, null, 12, tag(2030, 1, 3), tag(2030, 9, 10)), liste);
    pruefe(u.getStufe() == Stufe.HINWEIS, "Saldo unbekannt: Hinweis");
    u = KontoPruefung.bewerten(konto("Karte", "1234567890", null, Long.valueOf(100000), 12, tag(2030, 1, 3), tag(2030, 9, 10)), liste);
    pruefe(u.getText().contains("Kontonummer stimmt"), "gleiche Kontonummer wird genannt");
    u = KontoPruefung.bewerten(konto("Karte", "999", null, Long.valueOf(100000), 12, tag(2030, 1, 3), tag(2030, 9, 10)), liste);
    pruefe(!u.getText().contains("Kontonummer stimmt"), "andere Kontonummer wird nicht genannt");

    // Suche
    List<KontoInhalt> alle = Arrays.asList(
        konto("Haushalt", "111", null, Long.valueOf(0), 0, null, null),
        konto("easyBank Kreditkarte", "222", null, Long.valueOf(0), 0, null, null),
        konto("Zweitkarte", "1234567890", null, Long.valueOf(0), 0, null, null),
        konto("Dritte", "333", "DE00123456781234567890", Long.valueOf(0), 0, null, null),
        konto("Vierte", "444", "DE00 9999 9999 5555 5555 55", Long.valueOf(0), 0, null, null));
    pruefe(KontoSuche.kandidaten(alle, keine).size() == 1 && KontoSuche.kandidaten(alle, keine).get(0).getName().equals("easyBank Kreditkarte"),
        "ohne PDF findet die Suche nur den Namen mit \"easy\"");
    List<KontoInhalt> mit = KontoSuche.kandidaten(alle, liste);
    pruefe(mit.size() == 3, "mit PDF auch Kontonummer und Ende der IBAN: " + mit.size());
    pruefe(KontoSuche.kandidaten(Arrays.asList(alle.get(0), alle.get(4)), liste).isEmpty(), "keine Treffer: leere Liste (dann darf das Konto angelegt werden)");
    pruefe(KontoSuche.kandidaten(new ArrayList<KontoInhalt>(), liste).isEmpty(), "ohne Konten: leere Liste");

    // Anzeige im Reiter Konten der easyBank-Seite: Kreditkartenkonten und passende Konten, nicht die Bargeldkasse
    KontoInhalt kasse = new KontoInhalt("9", "Kasse", "9001", null, "Girokonto", Long.valueOf(0), 0, null, null);
    KontoInhalt karte = new KontoInhalt("8", "Zweitkarte", "7", null, "Kreditkartenkonto", Long.valueOf(0), 0, null, null);
    KontoInhalt easy = new KontoInhalt("7", "easy Giro", "5", null, "Girokonto", Long.valueOf(0), 0, null, null);
    KontoInhalt nummer = new KontoInhalt("6", "Sonstiges", "1234567890", null, "Sonstige", Long.valueOf(0), 0, null, null);
    KontoInhalt ohneArt = new KontoInhalt("5", "Ohne Art", "42", null, null, Long.valueOf(0), 0, null, null);
    List<KontoInhalt> viele = Arrays.asList(kasse, karte, easy, nummer, ohneArt);
    List<KontoInhalt> z1 = KontoSuche.zeigen(viele, keine);
    pruefe(z1.size() == 2 && z1.contains(karte) && z1.contains(easy), "ohne PDF: Kreditkartenkonto und Konto mit easy im Namen: " + z1.size());
    pruefe(!z1.contains(kasse) && !z1.contains(ohneArt), "ohne PDF: Bargeldkasse und Konto ohne Art stehen nicht in der Liste");
    List<KontoInhalt> z2 = KontoSuche.zeigen(viele, liste);
    pruefe(z2.size() == 3 && z2.contains(nummer) && !z2.contains(kasse), "mit PDF kommt das Konto mit gleicher Kontonummer dazu, die Kasse nicht: " + z2.size());
    pruefe(KontoSuche.zeigen(new ArrayList<KontoInhalt>(), liste).isEmpty(), "ohne Konten: leere Anzeige");
    pruefe(KontoSuche.zeigen(Arrays.asList(kasse), liste).isEmpty(), "nur die Bargeldkasse: leere Anzeige");

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler");
      System.exit(1);
    }
    System.out.println("KontoTest: alles in Ordnung");
  }
}

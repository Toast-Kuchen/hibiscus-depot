package hibiscus.depot.konto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Prueft, ob mehrere Kontoauszuege zusammenpassen: Der Zeitraum eines Auszugs beginnt am Tag nach dem Ende des vorigen, und der Alte
 * Saldo ist der Neue Saldo des vorigen. So fallen fehlende Monate und doppelt gewaehlte Dateien auf.
 */
public final class AuszugKette
{
  private AuszugKette()
  {
  }

  /** @return die Auszuege nach Beginn des Zeitraums sortiert (die Eingabe bleibt unveraendert). */
  public static List<Auszug> sortiert(List<Auszug> auszuege)
  {
    List<Auszug> r = new ArrayList<Auszug>(auszuege);
    Collections.sort(r, new Comparator<Auszug>()
    {
      public int compare(Auszug a, Auszug b)
      {
        int c = a.getVon().compareTo(b.getVon());
        return c != 0 ? c : a.getBis().compareTo(b.getBis());
      }
    });
    return r;
  }

  /**
   * @param vorher der zuletzt bekannte Auszug (zum Beispiel der juengste schon abgelegte) oder null
   * @param auszuege die zu pruefenden Auszuege, in beliebiger Reihenfolge
   * @return Meldungen zu Luecken, Ueberschneidungen und nicht passenden Salden; leer, wenn die Kette stimmt
   */
  public static List<String> pruefen(Auszug vorher, List<Auszug> auszuege)
  {
    List<String> r = new ArrayList<String>();
    Auszug prev = vorher;
    for (Auszug a : sortiert(auszuege))
    {
      if (prev != null)
      {
        LocalDate erwartet = prev.getBis().plusDays(1);
        if (a.getVon().equals(prev.getVon()) && a.getBis().equals(prev.getBis()))
          r.add("Der Zeitraum " + zeitraum(a) + " kommt doppelt vor.");
        else if (a.getVon().isBefore(erwartet))
          r.add("Der Zeitraum " + zeitraum(a) + " ueberschneidet sich mit dem davor (" + zeitraum(prev) + ").");
        else if (a.getVon().isAfter(erwartet))
          r.add("Zwischen " + zeitraum(prev) + " und " + zeitraum(a) + " fehlt mindestens ein Auszug.");
        else if (prev.getNeuerSaldoCent() != a.getAlterSaldoCent())
          r.add("Der Alte Saldo von " + zeitraum(a) + " (" + Geld.text(a.getAlterSaldoCent()) + ") ist nicht der Neue Saldo des Auszugs davor ("
              + Geld.text(prev.getNeuerSaldoCent()) + ").");
      }
      prev = a;
    }
    return r;
  }

  /** @return der Zeitraum als Text, zum Beispiel "11.09.2030 - 11.10.2030". */
  public static String zeitraum(Auszug a)
  {
    return tag(a.getVon()) + " - " + tag(a.getBis());
  }

  static String tag(LocalDate d)
  {
    return String.format("%02d.%02d.%04d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
  }
}

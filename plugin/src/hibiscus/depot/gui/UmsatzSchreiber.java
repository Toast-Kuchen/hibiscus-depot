package hibiscus.depot.gui;

import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import de.willuhn.datasource.rmi.DBService;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.messaging.ImportMessage;
import de.willuhn.jameica.hbci.messaging.ObjectChangedMessage;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.Kontoauszug;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.server.KontoauszugPdfUtil;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import hibiscus.depot.konto.Auszug;
import hibiscus.depot.konto.AuszugKette;
import hibiscus.depot.konto.AuszugRegister;
import hibiscus.depot.konto.Geld;
import hibiscus.depot.konto.Importplan;
import hibiscus.depot.konto.KontoInhalt;
import hibiscus.depot.konto.KontoPruefung;
import hibiscus.depot.store.HibiscusSql;

/**
 * Traegt die Umsaetze eines geprueften {@link Importplan} in ein Offline-Konto von Hibiscus ein. Vor dem Schreiben wird alles noch
 * einmal frisch gelesen und gerechnet; geschrieben wird in einer Datenbank-Transaktion (bei einem Fehler bleibt nichts zurueck),
 * danach muss der Saldo des Kontos dem Neuen Saldo des letzten Auszugs entsprechen. Die PDF-Dateien werden anschliessend wie
 * Kontoauszuege von Hibiscus abgelegt; schlaegt das fehl, bleiben die Umsaetze trotzdem eingetragen.
 */
class UmsatzSchreiber
{
  /** Was beim Eintragen herauskam. */
  static class Ergebnis
  {
    int umsaetze = 0;
    long saldoCent = 0;
    boolean saldoGestellt = false;
    final List<String> meldungen = new ArrayList<String>();
  }

  private UmsatzSchreiber()
  {
  }

  /**
   * @param vorher das Konto, wie es der Plan gesehen hat.
   * @param plan der Plan, den die Oberflaeche gezeigt und der Benutzer bestaetigt hat.
   * @param pdfs die PDF-Dateien der Auszuege (zum Ablegen).
   * @return das Ergebnis.
   * @throws ApplicationException wenn sich seit dem Plan etwas geaendert hat oder Hibiscus etwas ablehnt (dann ist nichts eingetragen).
   */
  static Ergebnis schreiben(KontoInhalt vorher, Importplan plan, Map<Auszug, File> pdfs) throws Exception
  {
    final DBService db = Settings.getDBService();
    final int kontoId = Integer.parseInt(vorher.getId());

    // 1. Alles noch einmal frisch lesen und rechnen; der Plan darf sich nicht veraendert haben.
    KontoInhalt jetzt = null;
    for (KontoInhalt k : OfflineKontenLeser.lesen())
      if (k.getId().equals(vorher.getId()))
        jetzt = k;
    if (jetzt == null)
      throw new ApplicationException("Das Konto \"" + vorher.getName() + "\" gibt es nicht mehr.");
    AuszugRegister register = new AuszugRegister(new HibiscusSql());
    List<Auszug> alle = new ArrayList<Auszug>(plan.getNeue());
    alle.addAll(plan.getSchonDa());
    Importplan frisch = Importplan.berechnen(jetzt, alle, register.eingetragen(kontoId));
    if (!frisch.isMoeglich())
      throw new ApplicationException("Es wird nichts eingetragen: " + frisch.getGruende());
    if (frisch.getPosten().size() != plan.getPosten().size() || frisch.getEndSaldoCent() != plan.getEndSaldoCent()
        || frisch.getStartSaldoCent() != plan.getStartSaldoCent())
      throw new ApplicationException("Seit der Vorschau hat sich etwas ge\u00e4ndert. Bitte die Seite neu aufbauen und noch einmal pr\u00fcfen.");

    // 2. In einer Transaktion eintragen.
    Ergebnis erg = new Ergebnis();
    final Konto konto = (Konto) db.createObject(Konto.class, vorher.getId());
    konto.transactionBegin();
    try
    {
      if (frisch.isKontoLeer())
      {
        konto.setSaldo(frisch.getStartSaldoCent() / 100.0d);
        konto.store();
      }
      for (Importplan.Posten p : frisch.getPosten())
      {
        Umsatz u = (Umsatz) db.createObject(Umsatz.class, null);
        u.setKonto(konto);
        u.setDatum(datum(p.getDatum()));
        u.setValuta(datum(p.getValuta()));
        u.setBetrag(p.getBetragCent() / 100.0d);
        u.setGegenkontoName(kuerzen(p.getGegenkonto(), 255));
        u.setZweck(kuerzen(p.getZweck(), 255));
        u.setArt(p.getArt());
        u.setSaldo(p.getSaldoDanachCent() / 100.0d);
        u.store();
        Application.getMessagingFactory().sendMessage(new ImportMessage(u));
        erg.umsaetze++;
      }
      String jetztText = LocalDateTime.now().withNano(0).toString().replace('T', ' ');
      for (Auszug a : frisch.getNeue())
        register.merken(kontoId, a, jetztText);

      // Der Saldo muss jetzt der Neue Saldo des letzten Auszugs sein; frisch aus der Datenbank gelesen, nicht aus dem Zwischenspeicher.
      Konto f = (Konto) db.createObject(Konto.class, vorher.getId());
      long ist = Math.round(f.getSaldo() * 100.0d);
      if (ist != frisch.getEndSaldoCent())
      {
        f.setSaldo(frisch.getEndSaldoCent() / 100.0d);
        f.store();
        erg.saldoGestellt = true;
        erg.meldungen.add("Der Saldo des Kontos stand nach dem Eintragen auf " + Geld.text(ist) + " und wurde auf " + Geld.text(frisch.getEndSaldoCent())
            + " gestellt (Neuer Saldo des letzten Auszugs).");
      }
      erg.saldoCent = frisch.getEndSaldoCent();
      konto.transactionCommit();
    }
    catch (Exception e)
    {
      try
      {
        konto.transactionRollback();
      }
      catch (Exception e2)
      {
        Logger.error("hibiscus.depot: rollback failed", e2);
      }
      Logger.error("hibiscus.depot: unable to write transactions", e);
      if (e instanceof ApplicationException)
        throw new ApplicationException("Nichts wurde eingetragen: " + e.getMessage());
      throw new ApplicationException("Nichts wurde eingetragen: " + e);
    }

    // 3. Hibiscus melden, dass sich das Konto geaendert hat.
    try
    {
      Konto neu = (Konto) db.createObject(Konto.class, vorher.getId());
      Application.getMessagingFactory().sendMessage(new ObjectChangedMessage(neu));
    }
    catch (Exception e)
    {
      Logger.warn("hibiscus.depot: unable to notify about changed account: " + e);
    }

    // 4. Die PDF-Dateien wie Kontoauszuege von Hibiscus ablegen (nur Versuch; die Umsaetze sind schon drin).
    for (Auszug a : frisch.getNeue())
    {
      File pdf = pdfs.get(a);
      if (pdf == null)
        continue;
      Kontoauszug ka = null;
      try
      {
        ka = (Kontoauszug) db.createObject(Kontoauszug.class, null);
        ka.setKonto(konto);
        ka.setVon(datum(a.getVon()));
        ka.setBis(datum(a.getBis()));
        ka.setErstellungsdatum(datum(a.getErstellt()));
        ka.setFormat("3");
        ka.setJahr(Integer.valueOf(a.getBis().getYear()));
        ka.setNummer(Integer.valueOf(a.getBis().getMonthValue()));
        ka.setGelesenAm(new Date());
        ka.store();
        KontoauszugPdfUtil.receive(ka, Files.readAllBytes(pdf.toPath()));
        Application.getMessagingFactory().sendMessage(new ImportMessage(ka));
        erg.meldungen.add("Abgelegt: " + AuszugKette.zeitraum(a) + " (" + pdf.getName() + ") unter den Kontoausz\u00fcgen von Hibiscus.");
      }
      catch (Exception e)
      {
        Logger.error("hibiscus.depot: unable to store statement pdf", e);
        erg.meldungen.add("Die PDF " + pdf.getName() + " konnte nicht abgelegt werden (die Ums\u00e4tze sind trotzdem eingetragen): " + e.getMessage());
        if (ka != null)
        {
          try
          {
            if (!ka.isNewObject())
              ka.delete();
          }
          catch (Exception e2)
          {
            Logger.warn("hibiscus.depot: unable to remove incomplete statement entry: " + e2);
          }
        }
      }
    }
    return erg;
  }

  /** @return die Pruefung des Kontos gegen die Auszuege, wie sie die Oberflaeche zeigt (zur Anzeige im Dialog). */
  static String urteil(KontoInhalt k, List<Auszug> auszuege)
  {
    return KontoPruefung.bewerten(k, auszuege).getText();
  }

  private static Date datum(LocalDate d)
  {
    return java.sql.Date.valueOf(d);
  }

  private static String kuerzen(String s, int max)
  {
    if (s == null)
      return null;
    return s.length() <= max ? s : s.substring(0, max);
  }
}

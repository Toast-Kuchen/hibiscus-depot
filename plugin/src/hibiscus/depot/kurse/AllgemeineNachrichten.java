package hibiscus.depot.kurse;

import java.io.IOException;
import java.util.List;

/**
 * Eine Quelle allgemeiner Schlagzeilen, die zu keinem Papier gehoeren (zum Beispiel Nachrichten-Feeds). Die Quellen sind fest eingebaut und
 * werden ueber eine Kennung gewaehlt; die Seite kann keine Adresse vorgeben.
 */
public interface AllgemeineNachrichten
{
  /** @return true, wenn es eine Quelle mit dieser Kennung gibt. */
  public boolean kennt(String kennung);

  /** @return der Name der Quelle fuer die Anzeige, oder null bei unbekannter Kennung. */
  public String getName(String kennung);

  /**
   * Holt die neuesten Schlagzeilen.
   * @param kennung die Kennung der Quelle.
   * @param hinweis Platz fuer einen Hinweis an den Nutzer (Index 0), zum Beispiel "drei Bezahlartikel ausgeblendet".
   * @return die Schlagzeilen, die juengste zuerst; Titel und Links sind schon bereinigt und geprueft.
   * @throws IOException wenn die Quelle nicht erreichbar oder nicht lesbar ist.
   */
  public List<Nachricht> holen(String kennung, String[] hinweis) throws IOException;
}

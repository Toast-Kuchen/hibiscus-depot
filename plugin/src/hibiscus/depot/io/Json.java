package hibiscus.depot.io;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kleiner JSON-Leser ohne Zusatzbibliothek. Liefert Map (Objekt), List (Liste), String, BigDecimal (Zahl),
 * Boolean oder null. Reicht fuer die Antworten der Kursquellen; Eingaben sind nicht vertrauenswuerdig, deshalb
 * gibt es eine Tiefengrenze, und Fehler werden als IllegalArgumentException gemeldet.
 */
public class Json
{
  private final static int MAX_TIEFE = 64;

  private final String s;
  private int pos = 0;

  private Json(String s)
  {
    this.s = s;
  }

  /**
   * @param text der JSON-Text.
   * @return der gelesene Wert.
   * @throws IllegalArgumentException wenn der Text kein gueltiges JSON ist.
   */
  public static Object parse(String text)
  {
    if (text == null)
      throw new IllegalArgumentException("JSON fehlt");
    Json p = new Json(text);
    p.skip();
    Object o = p.wert(0);
    p.skip();
    if (p.pos < p.s.length())
      throw p.fehler("unerwartetes Zeichen");
    return o;
  }

  /**
   * Geht einen Pfad entlang. Textschluessel gelten fuer Objekte, Zahlen (Integer) fuer Listen.
   * @param wurzel der Anfang.
   * @param pfad die Schritte.
   * @return der Wert oder null, wenn ein Schritt fehlt.
   */
  @SuppressWarnings("unchecked")
  public static Object pfad(Object wurzel, Object... pfad)
  {
    Object o = wurzel;
    for (Object step : pfad)
    {
      if (o == null)
        return null;
      if (step instanceof Integer)
      {
        if (!(o instanceof List))
          return null;
        List<Object> l = (List<Object>) o;
        int i = ((Integer) step).intValue();
        if (i < 0 || i >= l.size())
          return null;
        o = l.get(i);
      }
      else
      {
        if (!(o instanceof Map))
          return null;
        o = ((Map<String, Object>) o).get(step.toString());
      }
    }
    return o;
  }

  /**
   * @param o ein Wert.
   * @return die Liste oder null.
   */
  @SuppressWarnings("unchecked")
  public static List<Object> liste(Object o)
  {
    return o instanceof List ? (List<Object>) o : null;
  }

  /**
   * @param o ein Wert.
   * @return der Text oder null, wenn es kein Text ist.
   */
  public static String text(Object o)
  {
    return o instanceof String ? (String) o : null;
  }

  /**
   * @param o ein Wert.
   * @return die Zahl oder null, wenn es keine Zahl ist.
   */
  public static BigDecimal zahl(Object o)
  {
    return o instanceof BigDecimal ? (BigDecimal) o : null;
  }

  private IllegalArgumentException fehler(String was)
  {
    return new IllegalArgumentException("JSON ung\u00fcltig bei Zeichen " + this.pos + ": " + was);
  }

  private void skip()
  {
    while (this.pos < this.s.length())
    {
      char c = this.s.charAt(this.pos);
      if (c == ' ' || c == '\t' || c == '\r' || c == '\n')
        this.pos++;
      else
        break;
    }
  }

  private Object wert(int tiefe)
  {
    if (tiefe > MAX_TIEFE)
      throw fehler("zu tief verschachtelt");
    if (this.pos >= this.s.length())
      throw fehler("unerwartetes Ende");
    char c = this.s.charAt(this.pos);
    if (c == '{')
      return objekt(tiefe);
    if (c == '[')
      return liste(tiefe);
    if (c == '"')
      return string();
    if (c == '-' || (c >= '0' && c <= '9'))
      return zahl();
    if (this.s.startsWith("true", this.pos))
    {
      this.pos += 4;
      return Boolean.TRUE;
    }
    if (this.s.startsWith("false", this.pos))
    {
      this.pos += 5;
      return Boolean.FALSE;
    }
    if (this.s.startsWith("null", this.pos))
    {
      this.pos += 4;
      return null;
    }
    throw fehler("unerwartetes Zeichen");
  }

  private Object objekt(int tiefe)
  {
    Map<String, Object> m = new LinkedHashMap<String, Object>();
    this.pos++;
    skip();
    if (this.pos < this.s.length() && this.s.charAt(this.pos) == '}')
    {
      this.pos++;
      return m;
    }
    while (true)
    {
      skip();
      if (this.pos >= this.s.length() || this.s.charAt(this.pos) != '"')
        throw fehler("Schl\u00fcssel erwartet");
      String key = string();
      skip();
      if (this.pos >= this.s.length() || this.s.charAt(this.pos) != ':')
        throw fehler("Doppelpunkt erwartet");
      this.pos++;
      skip();
      m.put(key, wert(tiefe + 1));
      skip();
      if (this.pos >= this.s.length())
        throw fehler("unerwartetes Ende");
      char c = this.s.charAt(this.pos++);
      if (c == '}')
        return m;
      if (c != ',')
        throw fehler("Komma oder Klammer erwartet");
    }
  }

  private Object liste(int tiefe)
  {
    List<Object> l = new ArrayList<Object>();
    this.pos++;
    skip();
    if (this.pos < this.s.length() && this.s.charAt(this.pos) == ']')
    {
      this.pos++;
      return l;
    }
    while (true)
    {
      skip();
      l.add(wert(tiefe + 1));
      skip();
      if (this.pos >= this.s.length())
        throw fehler("unerwartetes Ende");
      char c = this.s.charAt(this.pos++);
      if (c == ']')
        return l;
      if (c != ',')
        throw fehler("Komma oder Klammer erwartet");
    }
  }

  private String string()
  {
    StringBuilder sb = new StringBuilder();
    this.pos++;
    while (this.pos < this.s.length())
    {
      char c = this.s.charAt(this.pos++);
      if (c == '"')
        return sb.toString();
      if (c != '\\')
      {
        sb.append(c);
        continue;
      }
      if (this.pos >= this.s.length())
        break;
      char e = this.s.charAt(this.pos++);
      switch (e)
      {
        case '"':
        case '\\':
        case '/':
          sb.append(e);
          break;
        case 'b':
          sb.append('\b');
          break;
        case 'f':
          sb.append('\f');
          break;
        case 'n':
          sb.append('\n');
          break;
        case 'r':
          sb.append('\r');
          break;
        case 't':
          sb.append('\t');
          break;
        case 'u':
          if (this.pos + 4 > this.s.length())
            throw fehler("unvollst\u00e4ndige Unicode-Folge");
          try
          {
            sb.append((char) Integer.parseInt(this.s.substring(this.pos, this.pos + 4), 16));
          }
          catch (NumberFormatException nfe)
          {
            throw fehler("ung\u00fcltige Unicode-Folge");
          }
          this.pos += 4;
          break;
        default:
          throw fehler("ung\u00fcltige Escape-Folge");
      }
    }
    throw fehler("Text nicht beendet");
  }

  private Object zahl()
  {
    int start = this.pos;
    while (this.pos < this.s.length() && "+-0123456789.eE".indexOf(this.s.charAt(this.pos)) >= 0)
      this.pos++;
    try
    {
      return new BigDecimal(this.s.substring(start, this.pos));
    }
    catch (NumberFormatException e)
    {
      this.pos = start;
      throw fehler("ung\u00fcltige Zahl");
    }
  }
}

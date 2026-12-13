package hibiscus.depot.io;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Test des JSON-Lesers mit erfundenen Texten.
 */
public class JsonTest
{
  private static int fehler = 0;

  private static void pruefe(String was, boolean ok)
  {
    if (!ok)
    {
      ++fehler;
      System.out.println("FEHLER: " + was);
    }
  }

  private static boolean ungueltig(String text)
  {
    try
    {
      Json.parse(text);
      return false;
    }
    catch (IllegalArgumentException e)
    {
      return true;
    }
  }

  public static void main(String[] args) throws Exception
  {
    Object o = Json.parse("{\"a\": [1, 2.50, -3e2, null, true, false, \"x\\u00e4\\n\\\"y\"], \"b\": {\"c\": \"d\"}, \"leer\": {}, \"liste\": []}");
    pruefe("Objekt gelesen", o instanceof Map);
    pruefe("Zahl ganz", new BigDecimal("1").compareTo(Json.zahl(Json.pfad(o, "a", Integer.valueOf(0)))) == 0);
    pruefe("Zahl mit Komma", new BigDecimal("2.50").compareTo(Json.zahl(Json.pfad(o, "a", Integer.valueOf(1)))) == 0);
    pruefe("Zahl mit Exponent", new BigDecimal("-300").compareTo(Json.zahl(Json.pfad(o, "a", Integer.valueOf(2)))) == 0);
    pruefe("null bleibt null", Json.pfad(o, "a", Integer.valueOf(3)) == null);
    pruefe("true", Boolean.TRUE.equals(Json.pfad(o, "a", Integer.valueOf(4))));
    pruefe("false", Boolean.FALSE.equals(Json.pfad(o, "a", Integer.valueOf(5))));
    String s = Json.text(Json.pfad(o, "a", Integer.valueOf(6)));
    pruefe("Text mit Escape", s != null && s.equals("x\u00e4\n\"y"));
    pruefe("verschachtelt", "d".equals(Json.text(Json.pfad(o, "b", "c"))));
    pruefe("fehlender Schluessel", Json.pfad(o, "b", "z") == null && Json.pfad(o, "z", "c") == null);
    pruefe("Index ausserhalb", Json.pfad(o, "a", Integer.valueOf(99)) == null && Json.pfad(o, "a", Integer.valueOf(-1)) == null);
    pruefe("Schluessel auf Liste", Json.pfad(o, "a", "x") == null);
    pruefe("Index auf Objekt", Json.pfad(o, "b", Integer.valueOf(0)) == null);
    List<Object> l = Json.liste(Json.pfad(o, "liste"));
    pruefe("leere Liste", l != null && l.size() == 0);
    pruefe("Text ist keine Zahl", Json.zahl("5") == null && Json.text(BigDecimal.ONE) == null && Json.liste("x") == null);
    pruefe("Leerraum drumherum", Json.parse(" \n [1] \t ") instanceof List);

    pruefe("leerer Text", ungueltig(""));
    pruefe("null als Text", ungueltig(null));
    pruefe("abgeschnitten", ungueltig("{\"a\": [1, 2"));
    pruefe("Rest hinter dem Wert", ungueltig("{} x"));
    pruefe("Komma zu viel", ungueltig("[1,]"));
    pruefe("Schluessel ohne Anfuehrung", ungueltig("{a: 1}"));
    pruefe("offener Text", ungueltig("\"abc"));
    pruefe("kaputte Zahl", ungueltig("[1.2.3]"));
    pruefe("kaputtes Escape", ungueltig("\"\\q\""));

    StringBuilder tief = new StringBuilder();
    for (int i = 0; i < 100; ++i)
      tief.append('[');
    for (int i = 0; i < 100; ++i)
      tief.append(']');
    pruefe("zu tief verschachtelt wird abgelehnt", ungueltig(tief.toString()));
    StringBuilder ok = new StringBuilder();
    for (int i = 0; i < 20; ++i)
      ok.append('[');
    for (int i = 0; i < 20; ++i)
      ok.append(']');
    pruefe("normal tief geht", Json.parse(ok.toString()) instanceof List);

    if (fehler > 0)
    {
      System.out.println(fehler + " Fehler in JsonTest");
      System.exit(1);
    }
    System.out.println("JsonTest: alles in Ordnung");
  }
}

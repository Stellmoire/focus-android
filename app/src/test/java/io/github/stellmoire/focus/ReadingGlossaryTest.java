package io.github.stellmoire.focus;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class ReadingGlossaryTest {
    private JSONObject row(String term)throws Exception{return new JSONObject().put("term",term).put("label","Пяльцы").put("definition","Рамка для вышивания");}
    @Test public void optionalAndSearch()throws Exception{
        assertEquals(0,ReadingGlossary.parse(new JSONObject()).length());
        JSONArray g=ReadingGlossary.parse(new JSONObject().put("glossary",new JSONArray().put(row("пяльцами"))));
        assertEquals(1,ReadingGlossary.search(g,"ПЯЛЬЦЫ").size());
        assertEquals(1,ReadingGlossary.search(g,"пяльцами").size());
        assertEquals(0,ReadingGlossary.search(g,"другое").size());
    }
    @Test(expected=JSONException.class)public void duplicateRejected()throws Exception{
        ReadingGlossary.parse(new JSONObject().put("glossary",new JSONArray().put(row("Слово")).put(row("слово"))));
    }
    @Test(expected=JSONException.class)public void invalidRejected()throws Exception{
        ReadingGlossary.parse(new JSONObject().put("glossary",new JSONArray().put(row("слово").put("definition",""))));
    }
    @Test public void personalWordsDeduplicateAndEdit()throws Exception{
        JSONArray saved=ReadingGlossary.save(new JSONArray(),"Пяльцы","Первый вариант");
        saved=ReadingGlossary.save(saved,"пяльцы","Уточнение");
        assertEquals(1,saved.length());assertEquals("Уточнение",saved.getJSONObject(0).getString("definition"));
    }
    @Test public void contextIsBoundedAndOnlyCurrentPage(){
        String page="А".repeat(900)+" слово "+"Б".repeat(900);
        String excerpt=ReadingGlossary.context(page,"слово");assertTrue(excerpt.contains("слово"));assertTrue(excerpt.length()<=600);
        assertEquals("",ReadingGlossary.context(page,"другое"));
        assertTrue(ReadingGlossary.prompt("слово",excerpt).contains("не раскрывай дальнейший сюжет"));
    }
}

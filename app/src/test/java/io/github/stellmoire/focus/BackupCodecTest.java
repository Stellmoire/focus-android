package io.github.stellmoire.focus;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class BackupCodecTest {
    private JSONObject sample()throws Exception{
        return new JSONObject().put("format","focus-backup").put("version",1)
            .put("wpm",900).put("font",2).put("history",new JSONArray())
            .put("books",new JSONArray().put(new JSONObject().put("id","../unsafe")
                .put("title","Книга").put("text","Первое слово. Второе здесь.")
                .put("pos",99).put("mode","Focus").put("notes","Заметка")));
    }
    @Test public void roundTripAndBounds()throws Exception{
        JSONObject decoded=BackupCodec.parse(sample().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        JSONObject book=decoded.getJSONArray("books").getJSONObject(0);
        assertEquals("Первое слово. Второе здесь.",book.getString("text"));
        assertEquals("Заметка",book.getString("notes"));assertEquals(4,book.getInt("pos"));
        assertEquals("Focus",book.getString("mode"));assertEquals(550,decoded.getInt("wpm"));
        assertEquals(15,decoded.getInt("font"));assertNotEquals("../unsafe",book.getString("id"));
        java.util.UUID.fromString(book.getString("id"));
    }
    @Test(expected=java.io.IOException.class) public void rejectsUnknownVersion()throws Exception{
        BackupCodec.parse(sample().put("version",2).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    @Test(expected=java.io.IOException.class) public void rejectsOversizeStream()throws Exception{
        BackupCodec.read(new java.io.ByteArrayInputStream(new byte[8]),4);
    }
    @Test public void glossaryRoundTripAndLegacyCompatibility()throws Exception{
        assertFalse(BackupCodec.parse(sample().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).has("readingGlossary"));
        JSONArray saved=ReadingGlossary.save(new JSONArray(),"Пяльцы","Рамка");
        saved=ReadingGlossary.save(saved,"Фижмы","");
        JSONObject decoded=BackupCodec.parse(sample().put("readingGlossary",saved).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(2,decoded.getJSONArray("readingGlossary").length());
        assertEquals("",decoded.getJSONArray("readingGlossary").getJSONObject(1).getString("definition"));
    }
    @Test(expected=JSONException.class)public void rejectsDuplicateSavedWord()throws Exception{
        JSONObject row=new JSONObject().put("term","Слово").put("definition","Значение");
        BackupCodec.parse(sample().put("readingGlossary",new JSONArray().put(row).put(row)).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}

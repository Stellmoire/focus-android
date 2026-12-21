package io.github.stellmoire.focus;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.zip.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

public class BookImportTest {
    private byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private byte[] zip(String... pairs)throws Exception{
        ByteArrayOutputStream o=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(o)){
            for(int i=0;i<pairs.length;i+=2){z.putNextEntry(new ZipEntry(pairs[i]));z.write(bytes(pairs[i+1]));z.closeEntry();}
        }return o.toByteArray();
    }
    @Test public void epubUsesSpineAndMetadata()throws Exception{
        BookImport.Book b=BookImport.epub(zip(
            "META-INF/container.xml","<container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>",
            "OPS/book.opf","<package><metadata><dc:title>Роман</dc:title><dc:creator>Автор</dc:creator></metadata><manifest><item id='a' href='a.xhtml'/><item id='b' href='b.xhtml'/></manifest><spine><itemref idref='b'/><itemref idref='a'/></spine></package>",
            "OPS/a.xhtml","<html><body><h1>Вторая</h1><p>Другой текст.</p></body></html>",
            "OPS/b.xhtml","<html><body><h1>Первая</h1><p>Начало <em>истории</em>.</p><script>hidden</script></body></html>"
        ),"fallback");
        assertEquals("Роман",b.title);assertEquals("Автор",b.author);assertTrue(b.text().startsWith("Первая"));
        assertTrue(b.text().contains("Начало истории."));assertFalse(b.text().contains("hidden"));
        ReadingEngine e=new ReadingEngine(b.text());JSONArray chapters=b.chapters(e);
        assertEquals(2,chapters.length());assertEquals("Вторая",chapters.getJSONObject(1).getString("title"));
        assertEquals("Вторая",e.words.get(chapters.getJSONObject(1).getInt("pos")).text);
    }
    @Test public void fb2MetadataAndNotes()throws Exception{
        BookImport.Book b=BookImport.fb2(bytes("<FictionBook><description><title-info><book-title>Тест</book-title><author><first-name>Анна</first-name><last-name>Иванова</last-name></author></title-info></description><body><section><title><p>Глава 1</p></title><p>Привет мир.</p></section></body><body name='notes'><section><p>Сноска</p></section></body></FictionBook>"),"x");
        assertEquals("Тест",b.title);assertEquals("Анна Иванова",b.author);assertTrue(b.text().contains("Привет мир."));assertFalse(b.text().contains("Сноска"));
        assertEquals(1,b.chapters(new ReadingEngine(b.text())).length());
    }
    @Test public void docxJoinsRuns()throws Exception{
        BookImport.Book b=BookImport.docx(zip("word/document.xml","<w:document xmlns:w='urn:w'><w:body><w:p><w:pPr><w:pStyle w:val='Heading1'/></w:pPr><w:r><w:t>Глава</w:t></w:r></w:p><w:p><w:r><w:t>При</w:t></w:r><w:r><w:t>вет</w:t></w:r></w:p></w:body></w:document>"),"Документ");
        assertTrue(b.text().contains("Привет"));assertEquals(1,b.chapters(new ReadingEngine(b.text())).length());
    }
    @Test public void plainRetainsOffsets()throws Exception{
        String source="Пролог.\n\nГлава 1\n\nТекст.";
        BookImport.Book b=BookImport.plain("x",source);assertEquals(source,b.text());
        assertEquals(1,b.chapters(new ReadingEngine(source)).getJSONObject(0).getInt("pos"));
    }
    @Test public void backupMetadataKeepsValidPositions()throws Exception{
        JSONObject src=new JSONObject().put("author","А").put("collection","Романы").put("bookmarks",new JSONArray().put(new JSONObject().put("pos",1).put("note","Заметка")).put(new JSONObject().put("pos",999)));
        JSONObject out=new JSONObject();BookImport.copyMetadata(src,out,3);
        assertEquals("Романы",out.getString("collection"));assertEquals(1,out.getJSONArray("bookmarks").length());
        assertEquals("Заметка",out.getJSONArray("bookmarks").getJSONObject(0).getString("note"));
    }
    @Test(expected=IOException.class) public void rejectsEncryptedEpub()throws Exception{
        BookImport.epub(zip("META-INF/encryption.xml","<encryption/>"),"x");
    }
}

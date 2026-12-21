package io.github.stellmoire.focus;
import org.junit.Test;
import static org.junit.Assert.*;
public class ReadingEngineTest {
    @Test public void normalizedTiming(){
        ReadingEngine e=new ReadingEngine("Да, это длинное предложение.\n\n— Хорошо!");
        double sum=0;
        for(int i=0;i<e.words.size();i++)sum+=e.duration(i,350);
        assertEquals(5,e.words.size());
        assertEquals(5*60000.0/350,sum,0.001);
        assertTrue(e.words.get(3).paragraph);
        assertTrue(e.words.get(4).text.startsWith("—"));
        assertTrue(e.words.get(4).sentence);
    }
    @Test public void preservesTextAndBack(){
        ReadingEngine e=new ReadingEngine("Первое предложение. Второе здесь.");
        assertEquals(2,e.sentenceStart(3));
        assertEquals(0,e.previousSentence(2));
        assertEquals("Второе здесь.",e.page(2,4));
    }
    @Test public void pivotAlwaysOnLetter(){
        ReadingEngine e=new ReadingEngine("— Привет! «Мир». 123");
        for(ReadingEngine.Word w:e.words)
            assertTrue(Character.isLetterOrDigit(w.text.codePointAt(w.pivot)));
    }
    @Test public void emptyIsSafe(){ assertTrue(new ReadingEngine(" — ... ").words.isEmpty()); }
    @Test public void russianImportUnicode(){
        ReadingEngine e=new ReadingEngine("\uFEFF— Привет!\r\n\r\nЭрик\u00A0ответил: «Хорошо».");
        assertEquals(4,e.words.size());
        assertTrue(e.words.get(0).paragraph);
        assertEquals("Эрик",e.words.get(1).text);
        assertTrue(e.words.get(3).sentence);
    }
}

package io.github.stellmoire.focus;
import org.junit.Test;
import org.json.JSONObject;
import static org.junit.Assert.*;
public class ReaderProfileTest {
    @Test public void classicTimingIsIdentical(){
        ReadingEngine e=new ReadingEngine("Привет! Это длинное повествование, которое продолжается.\n\nКонец.");
        ReaderProfile.Timing t=new ReaderProfile.Timing(e);
        for(int i=0;i<e.words.size();i++)assertEquals(e.duration(i,350),t.duration(i,350,100),0.0);
    }
    @Test public void rhythmPreservesMeanAndPositiveDurations(){
        ReadingEngine e=new ReadingEngine("А. Очень длинное слово, последовательность.\n\nКонец!");
        ReaderProfile.Timing t=new ReaderProfile.Timing(e);
        for(int strength=0;strength<=200;strength+=25){
            double sum=0;for(int i=0;i<e.words.size();i++){double d=t.duration(i,250,strength);assertTrue(d>0);sum+=d;}
            assertEquals(e.words.size()*60000.0/250,sum,0.000001);
        }
    }
    @Test public void settingsRoundTripAndBounds()throws Exception{
        ReaderProfile p=new ReaderProfile(new JSONObject().put("speed",999).put("wordFont",80).put("theme",2).put("rhythm",-20).put("rests",false));
        assertEquals(550,p.speed);assertEquals(60,p.wordFont);assertEquals(0,p.rhythm);assertFalse(p.rests);
        assertEquals(p.background(),new ReaderProfile(p.json()).background());
        assertEquals(p.json().toString(),new ReaderProfile(p.json()).json().toString());
    }
    @Test public void defaultPreservesOriginal(){
        ReaderProfile p=ReaderProfile.defaults("classic",250,19,true);
        assertEquals(250,p.speed);assertEquals(100,p.rhythm);assertEquals(120,p.interval);assertEquals(15,p.restSeconds);
        assertEquals(36,p.wordFont);assertEquals(0,p.typeface);assertEquals(0xffff6275,p.highlight());assertTrue(p.guides);
    }
}

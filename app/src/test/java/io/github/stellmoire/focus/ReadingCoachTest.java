package io.github.stellmoire.focus;

import org.json.*;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class ReadingCoachTest {
    private JSONObject row(String task,String genre,int speed,int right)throws Exception{
        return new JSONObject().put("resultId",UUID.randomUUID().toString()).put("taskId",task).put("genre",genre)
            .put("completedAt",1000000).put("reading",new JSONObject().put("mode","Focus").put("initialWpm",speed).put("finalWpm",speed).put("actualWpm",speed))
            .put("score",new JSONObject().put("total",10).put("withoutGuess",right).put("correct",right)
                .put("memoryTotal",5).put("memoryCorrect",right/2).put("understandingTotal",5).put("understandingCorrect",right-right/2));
    }
    private JSONArray rows(String genre,int speed,int right)throws Exception{
        return new JSONArray().put(row("a",genre,speed,right)).put(row("b",genre,speed,right)).put(row("c",genre,speed,right));
    }
    private JSONObject ratings(JSONArray rows,int comfort,int fatigue)throws Exception{
        JSONObject meta=new JSONObject();
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.getJSONObject(i);
            meta.put(r.getString("resultId"),new JSONObject().put("genre",r.getString("genre")).put("comfort",comfort).put("fatigue",fatigue));
        }
        return meta;
    }
    @Test public void noEvidenceDoesNotRecommendIncrease()throws Exception{
        JSONObject a=ReadingCoach.advise(new JSONArray(),new JSONObject(),"fiction",250);
        assertEquals(250,a.getInt("speed"));assertEquals("collect",a.getString("state"));
    }
    @Test public void goodEvidenceSuggestsOnlyOneStep()throws Exception{
        JSONArray r=rows("fiction",250,10);
        JSONObject a=ReadingCoach.advise(r,ratings(r,5,0),"fiction",250);
        assertEquals(275,a.getInt("speed"));assertEquals("trial",a.getString("state"));
    }
    @Test public void genreThresholdsAndMissingRatings()throws Exception{
        JSONArray f=rows("fiction",250,8),s=rows("study",250,8);
        assertEquals("trial",ReadingCoach.advise(f,ratings(f,4,0),"fiction",250).getString("state"));
        assertEquals("hold",ReadingCoach.advise(s,ratings(s,4,0),"study",250).getString("state"));
        assertEquals("hold",ReadingCoach.advise(f,new JSONObject(),"fiction",250).getString("state"));
        assertEquals("collect",ReadingCoach.advise(f,ratings(f,5,0),"study",225).getString("state"));
    }
    @Test public void lowComprehensionOrFatigueReducesTempo()throws Exception{
        JSONArray r=rows("study",300,6);
        assertEquals(275,ReadingCoach.advise(r,ratings(r,5,0),"study",225).getInt("speed"));
        r=rows("fiction",300,10);
        assertEquals("reduce",ReadingCoach.advise(r,ratings(r,5,3),"fiction",250).getString("state"));
    }
    @Test public void repeatedTasksAndChangedSpeedAreNotIndependent()throws Exception{
        JSONArray r=rows("fiction",250,10);
        r.getJSONObject(1).put("taskId","a");
        r.getJSONObject(2).getJSONObject("reading").put("speedChanged",true);
        assertEquals(1,ReadingCoach.advise(r,ratings(r,5,0),"fiction",250).getInt("runs"));
    }
    @Test public void freeReadingAndDifferentSpeedsDoNotMix()throws Exception{
        JSONArray r=rows("fiction",250,10);
        r.getJSONObject(1).getJSONObject("reading").put("mode","Immersion");
        r.getJSONObject(2).getJSONObject("reading").put("initialWpm",275).put("finalWpm",275).put("actualWpm",275);
        assertEquals("collect",ReadingCoach.advise(r,ratings(r,5,0),"fiction",250).getString("state"));
    }
    @Test public void weakDelayedRecallBlocksIncrease()throws Exception{
        JSONArray r=rows("fiction",250,10);
        JSONObject meta=ratings(r,5,0);
        JSONObject delay=row("delay","fiction",250,2).put("parentResultId",r.getJSONObject(0).getString("resultId")).put("completedAt",1000000+ReadingCoach.DAY);
        r.put(delay);
        assertEquals("reduce",ReadingCoach.advise(r,meta,"fiction",250).getString("state"));
        delay.put("completedAt",1000000+ReadingCoach.DAY-1);
        assertEquals("trial",ReadingCoach.advise(r,meta,"fiction",250).getString("state"));
    }
    @Test public void delayedPackageGatedAndDoesNotContainOriginalText()throws Exception{
        LabPackage p=new LabPackage(new JSONObject("{\"format\":\"focus-lab\",\"version\":1,\"id\":\"a\",\"title\":\"Рассказ\",\"text\":\"Секретный текст\",\"questions\":[{\"id\":\"q\",\"type\":\"open\",\"prompt\":\"Пересказ\"}]}"));
        JSONObject r=row("a","fiction",250,10);
        LabPackage delay=new LabPackage(ReadingCoach.delayedPackage(p,r));
        assertEquals("",delay.text);assertEquals(3,delay.questions.length());
        assertFalse(delay.data.toString().contains("Секретный текст"));
        assertFalse(ReadingCoach.isDue(delay,1000000+ReadingCoach.DAY-1));
        assertTrue(ReadingCoach.isDue(delay,1000000+ReadingCoach.DAY));
        assertEquals(ReadingCoach.delayedKey(r.getString("resultId")),ReadingCoach.delayedKey(r.getString("resultId")));
    }
    @Test(expected=JSONException.class)public void invalidRatingsRejected()throws Exception{
        ReadingCoach.cleanMeta(new JSONObject().put(UUID.randomUUID().toString(),new JSONObject().put("comfort",6)));
    }
    @Test public void speedLimitsAreNotNewRecommendations()throws Exception{
        JSONArray r=rows("fiction",550,10);
        assertEquals("hold",ReadingCoach.advise(r,ratings(r,5,0),"fiction",250).getString("state"));
    }
}

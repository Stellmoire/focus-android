package io.github.stellmoire.focus;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class LabArchiveTest {
    private JSONObject result(String id,int total,int correct)throws JSONException{
        return new JSONObject().put("format","focus-lab-result").put("version",1).put("title",id).put("taskId",id)
            .put("score",new JSONObject().put("total",total).put("correct",correct))
            .put("reading",new JSONObject().put("mode","Focus").put("totalWords",600).put("active",120000).put("wall",150000));
    }
    @Test public void oldReportsMigrateAndDeduplicate()throws Exception{
        JSONObject r=result("old",10,6);
        JSONArray a=LabArchive.merge(new JSONArray(),new JSONArray().put(r));
        assertEquals(1,LabArchive.merge(a,new JSONArray().put(r)).length());
        assertEquals(1,LabArchive.merge(a,a).length());
    }
    @Test public void aggregateUsesDenominatorsAndMissingValues()throws Exception{
        JSONObject a=result("a",10,6),b=result("b",20,10);
        b.getJSONObject("score").put("withoutGuess",8);
        JSONObject agg=LabArchive.aggregate(LabArchive.merge(new JSONArray(),new JSONArray().put(a).put(b)),"Focus");
        assertEquals(16,agg.getInt("correct"));assertEquals(30,agg.getInt("total"));
        assertEquals(8,agg.getInt("knownCorrect"));assertEquals(20,agg.getInt("knownTotal"));
        assertEquals(300,agg.getInt("actualWpm"));assertEquals(240,agg.getInt("withBreaksWpm"));
        assertEquals(0,LabArchive.aggregate(new JSONArray().put(a),"Immersion").getInt("runs"));
    }
    @Test(expected=JSONException.class)public void rejectsInvalidCounts()throws Exception{LabArchive.normalize(result("bad",10,11));}
    @Test(expected=JSONException.class)public void rejectsConflictingId()throws Exception{
        JSONObject a=LabArchive.normalize(result("a",10,6)),b=result("b",10,5);
        b.put("resultId",a.getString("resultId"));
        LabArchive.merge(new JSONArray().put(a),new JSONArray().put(b));
    }
    private LabPackage pack()throws Exception{
        return new LabPackage(new JSONObject("{\"format\":\"focus-lab\",\"version\":1,\"id\":\"t\",\"title\":\"Тест\",\"text\":\"Первое слово.\",\"questions\":[{\"id\":\"q\",\"type\":\"open\",\"prompt\":\"Пересказ\"}]}"));
    }
    @Test public void validatesReadingCheckpointAndQuizDraft()throws Exception{
        LabArchive.validateState("lab-draft:key","{\"phase\":\"reading\",\"position\":1,\"wpm\":250,\"active\":1000,\"wall\":1500}",pack());
        LabArchive.validateState("lab-draft:key","{\"phase\":\"questions\",\"index\":1,\"reading\":{},\"answers\":[{\"answer\":\"Пересказ\"}]}",pack());
        LabArchive.validateState("lab-input:key:0","Ответ",pack());
    }
    @Test(expected=JSONException.class)public void rejectsInvalidPosition()throws Exception{
        LabArchive.validateState("lab-draft:key","{\"phase\":\"reading\",\"position\":99,\"wpm\":250}",pack());
    }
    @Test(expected=JSONException.class)public void rejectsWrongDraftType()throws Exception{
        LabArchive.validateState("lab-input:key:0",true,pack());
    }
}

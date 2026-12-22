package io.github.stellmoire.focus;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class LabPackageTest {
    private JSONObject pack()throws Exception{
        return new JSONObject("{\"format\":\"focus-lab\",\"version\":1,\"id\":\"test\",\"title\":\"Тест\",\"text\":\"Пример текста.\",\"reading\":{\"mode\":\"Focus\",\"wpm\":250,\"autoBreaks\":true},\"questions\":[{\"id\":\"a\",\"type\":\"open\",\"prompt\":\"Пересказ\"},{\"id\":\"b\",\"type\":\"choice\",\"category\":\"memory\",\"prompt\":\"Предмет?\",\"options\":[\"А\",\"Б\"],\"correctIndex\":1},{\"id\":\"c\",\"type\":\"choice\",\"category\":\"understanding\",\"prompt\":\"Почему?\",\"options\":[\"А\",\"Б\"],\"correctIndex\":0},{\"id\":\"d\",\"type\":\"survey\",\"prompt\":\"Комфорт?\",\"options\":[\"Да\",\"Нет\"]}]}");
    }
    @Test public void scoringExcludesGuessAndPreservesOpen()throws Exception{
        LabPackage p=new LabPackage(pack());
        JSONArray a=new JSONArray().put(new JSONObject().put("answer","Мой ответ").put("recall","partial"))
            .put(new JSONObject().put("selected",1).put("confidence",3))
            .put(new JSONObject().put("selected",-1).put("confidence",-1))
            .put(new JSONObject().put("selected",0));
        JSONObject r=p.summarize(a),s=r.getJSONObject("score");
        assertEquals(2,s.getInt("total"));assertEquals(1,s.getInt("correct"));assertEquals(0,s.getInt("withoutGuess"));
        assertEquals(1,s.getInt("unknown"));assertEquals(0,s.getInt("wrong"));assertEquals(1,s.getInt("guessed"));
        assertEquals("Мой ответ",r.getJSONArray("answers").getJSONObject(0).getString("answer"));
    }
    @Test(expected=JSONException.class)public void rejectsInvalidAnswerKey()throws Exception{
        JSONObject p=pack();p.getJSONArray("questions").getJSONObject(1).put("correctIndex",5);new LabPackage(p);
    }
    @Test(expected=JSONException.class)public void rejectsOpenAfterChoice()throws Exception{
        JSONObject p=pack();p.getJSONArray("questions").put(new JSONObject().put("id","e").put("type","open").put("prompt","Поздний вопрос"));new LabPackage(p);
    }
    @Test public void surveyOnlyIsNotScored()throws Exception{
        JSONObject p=pack();p.put("text","").put("questions",new JSONArray().put(p.getJSONArray("questions").getJSONObject(3)));
        assertEquals(0,new LabPackage(p).summarize(new JSONArray().put(new JSONObject().put("selected",1))).getJSONObject("score").getInt("total"));
    }
    @Test public void recallPolicyIsOptInForHobbyAndBackwardCompatible()throws Exception{
        assertTrue(new LabPackage(pack()).shouldScheduleRecall());
        assertFalse(new LabPackage(pack().put("text","")).shouldScheduleRecall());
        assertFalse(new LabPackage(pack().put("recallPolicy","none")).shouldScheduleRecall());
        assertTrue(new LabPackage(pack().put("recallPolicy","standard")).shouldScheduleRecall());
    }
    @Test(expected=JSONException.class)public void rejectsUnknownRecallPolicy()throws Exception{
        new LabPackage(pack().put("recallPolicy","unexpected"));
    }
    @Test(expected=JSONException.class)public void rejectsDisabledPolicyWithDelayedQuestions()throws Exception{
        JSONObject p=pack();p.put("recallPolicy","none").put("delayedQuestions",p.getJSONArray("questions"));new LabPackage(p);
    }
}

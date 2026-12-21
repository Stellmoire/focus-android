package io.github.stellmoire.focus;

import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class RecallReminderPlanTest {
    private JSONObject task(String id,long due)throws JSONException{return new JSONObject().put("parentResultId",id).put("dueAt",due);}
    private JSONObject result(String id)throws JSONException{return new JSONObject().put("resultId",id);}
    @Test public void excludesCompletedAndOrphanedTrials()throws Exception{
        JSONArray history=new JSONArray().put(result("a")).put(result("b")).put(result("retake").put("parentResultId","b"));
        JSONArray tasks=new JSONArray().put(task("a",100)).put(task("b",200)).put(task("missing",50)).put(task("a",150));
        JSONObject p=RecallReminderPlan.pending(tasks,history);
        assertEquals(1,p.length());assertEquals(100,p.getLong("a"));
    }
    @Test public void dueAndFutureAreSeparated()throws Exception{
        JSONObject p=new JSONObject().put("a",100).put("b",200);
        JSONObject n=new JSONObject();
        assertEquals(Collections.emptyList(),RecallReminderPlan.ready(p,n,99));
        assertEquals(Arrays.asList("a"),RecallReminderPlan.ready(p,n,100));
        assertEquals(100,RecallReminderPlan.next(p,n));
        n=RecallReminderPlan.mark(p,n,Arrays.asList("a"));
        assertTrue(RecallReminderPlan.ready(p,n,150).isEmpty());
        assertEquals(200,RecallReminderPlan.next(p,n));
        n=RecallReminderPlan.mark(p,n,Arrays.asList("b"));
        assertEquals(Long.MAX_VALUE,RecallReminderPlan.next(p,n));
    }
    @Test public void completedAndRescheduledEntriesDoNotSuppressFutureAlarms()throws Exception{
        JSONObject n=new JSONObject().put("old",100).put("a",100);
        JSONObject p=new JSONObject().put("a",300);
        n=RecallReminderPlan.mark(p,n,Collections.emptyList());
        assertEquals(0,n.length());
        assertEquals(300,RecallReminderPlan.next(p,n));
    }
}

package io.github.stellmoire.focus;

import org.json.*;
import java.util.*;

/** One reminder per pending trial; no title or reading content leaves the app. */
final class RecallReminderPlan {
    static JSONObject pending(JSONArray packages,JSONArray history)throws JSONException{
        Set<String> completed=new HashSet<>(),parents=new HashSet<>();
        for(int i=0;i<history.length();i++){
            JSONObject r=history.optJSONObject(i);if(r==null)continue;
            String id=r.optString("resultId"),parent=r.optString("parentResultId");
            if(!id.isEmpty()&&parent.isEmpty())parents.add(id);
            if(!parent.isEmpty())completed.add(parent);
        }
        JSONObject pending=new JSONObject();
        for(int i=0;i<packages.length();i++){
            JSONObject p=packages.optJSONObject(i);if(p==null)continue;
            String parent=p.optString("parentResultId");long due=p.optLong("dueAt",0);
            if(due>0&&parents.contains(parent)&&!completed.contains(parent)){
                long old=pending.optLong(parent,Long.MAX_VALUE);
                pending.put(parent,Math.min(old,due));
            }
        }
        return pending;
    }
    static List<String> ready(JSONObject pending,JSONObject notified,long now){
        List<String> result=new ArrayList<>();
        for(Iterator<String> it=pending.keys();it.hasNext();){
            String key=it.next();long due=pending.optLong(key,0);
            if(due>0&&due<=now&&notified.optLong(key,-1)!=due)result.add(key);
        }
        Collections.sort(result);return result;
    }
    static long next(JSONObject pending,JSONObject notified){
        long next=Long.MAX_VALUE;
        for(Iterator<String> it=pending.keys();it.hasNext();){
            String key=it.next();long due=pending.optLong(key,0);
            if(due>0&&notified.optLong(key,-1)!=due)next=Math.min(next,due);
        }
        return next;
    }
    static JSONObject mark(JSONObject pending,JSONObject notified,List<String> delivered)throws JSONException{
        JSONObject out=new JSONObject();Set<String> sent=new HashSet<>(delivered);
        for(Iterator<String> it=pending.keys();it.hasNext();){
            String key=it.next();long due=pending.getLong(key);
            if(sent.contains(key)||notified.optLong(key,-1)==due)out.put(key,due);
        }
        return out;
    }
}

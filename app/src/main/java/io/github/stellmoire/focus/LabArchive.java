package io.github.stellmoire.focus;

import org.json.*;
import java.util.UUID;
import java.nio.charset.StandardCharsets;

/** Private archive with bounded imports and explicit missing metrics. */
final class LabArchive {
    static final int LIMIT=24*1024*1024, MAX_RESULTS=1000;
    static JSONObject normalize(JSONObject src)throws JSONException{
        if(!"focus-lab-result".equals(src.optString("format"))||src.optInt("version")!=1)
            throw new JSONException("Неподдерживаемый отчёт");
        JSONObject r=new JSONObject(src.toString()), s=r.getJSONObject("score");
        if(r.optString("title").trim().isEmpty()||r.optString("title").length()>250||r.optString("taskId").isEmpty())
            throw new JSONException("Нет названия или ID");
        int total=s.getInt("total"), correct=s.getInt("correct");
        if(total<0||total>100||correct<0||correct>total)throw new JSONException("Некорректный счёт");
        bound(s,"withoutGuess",correct);bound(s,"unknown",total-correct);bound(s,"wrong",total-correct);
        bound(s,"guessed",total);bound(s,"confidentCorrect",correct);bound(s,"confidentWrong",total-correct);
        if(s.has("unknown")&&s.has("wrong")&&s.getInt("unknown")+s.getInt("wrong")+correct!=total)
            throw new JSONException("Несогласованные ответы");
        category(s,"memory",total);category(s,"understanding",total);
        if(s.has("memoryTotal")&&s.has("understandingTotal")&&s.getInt("memoryTotal")+s.getInt("understandingTotal")!=total)
            throw new JSONException("Несогласованные категории");
        if(s.has("memoryCorrect")&&s.has("understandingCorrect")&&s.getInt("memoryCorrect")+s.getInt("understandingCorrect")!=correct)
            throw new JSONException("Несогласованные категории");
        JSONArray answers=r.optJSONArray("answers");
        if(answers==null)r.put("answers",new JSONArray());else if(answers.length()>100)throw new JSONException("Слишком много ответов");
        if(r.optJSONObject("reading")==null)r.put("reading",new JSONObject());
        if(!r.has("resultId")){
            r.put("resultId",UUID.nameUUIDFromBytes(src.toString().getBytes(StandardCharsets.UTF_8)).toString());
        }else UUID.fromString(r.getString("resultId"));
        return r;
    }
    private static void bound(JSONObject s,String key,int max)throws JSONException{
        if(s.has(key)){int v=s.getInt(key);if(v<0||v>max)throw new JSONException("Некорректная метрика "+key);}
    }
    private static void category(JSONObject s,String prefix,int total)throws JSONException{
        bound(s,prefix+"Total",total);
        if(s.has(prefix+"Correct")){
            if(!s.has(prefix+"Total"))throw new JSONException("Нет знаменателя категории");
            bound(s,prefix+"Correct",s.getInt(prefix+"Total"));
        }
    }
    static JSONArray merge(JSONArray old,JSONArray incoming)throws JSONException{
        java.util.LinkedHashMap<String,JSONObject> byId=new java.util.LinkedHashMap<>();
        for(JSONArray source:new JSONArray[]{old,incoming})for(int i=0;i<source.length();i++){
            JSONObject r=normalize(source.getJSONObject(i));String id=r.getString("resultId");
            if(byId.containsKey(id)&&!byId.get(id).toString().equals(r.toString()))throw new JSONException("Конфликт ID отчёта");
            byId.put(id,r);
            if(byId.size()>MAX_RESULTS)throw new JSONException("Архив содержит более 1000 отчётов");
        }
        JSONArray result=new JSONArray();for(JSONObject r:byId.values())result.put(r);
        if(result.toString().getBytes(StandardCharsets.UTF_8).length>LIMIT)throw new JSONException("Архив слишком большой");
        return result;
    }
    static JSONArray incoming(JSONObject o)throws JSONException{
        if("focus-lab-result".equals(o.optString("format")))return new JSONArray().put(normalize(o));
        if(!"focus-lab-history".equals(o.optString("format"))||o.optInt("version")!=1)throw new JSONException("Нужен отчёт или история FOCUS");
        return o.getJSONArray("results");
    }
    static void validateState(String key,Object value,LabPackage pack)throws JSONException{
        String[] parts=key.split(":",-1);
        if(parts[0].equals("lab-draft")){
            if(parts.length!=2||!(value instanceof String))throw new JSONException("Некорректный черновик");
            JSONObject d=new JSONObject((String)value);
            if(d.has("attemptId"))UUID.fromString(d.getString("attemptId"));
            if("reading".equals(d.optString("phase"))){
                int n=new ReadingEngine(pack.text).words.size(),p=d.getInt("position"),w=d.getInt("wpm");
                if(n==0||p<0||p>n||w<200||w>550||d.optLong("active")<0||d.optLong("active")>864000000L||d.optLong("wall")<0||d.optLong("wall")>864000000L)
                    throw new JSONException("Некорректная позиция");
            }else{
                int index=d.getInt("index");JSONArray answers=d.getJSONArray("answers");
                d.getJSONObject("reading");
                if(index<0||index>pack.questions.length()||answers.length()!=index)throw new JSONException("Некорректный индекс");
                for(int i=0;i<index;i++){
                    JSONObject q=pack.questions.getJSONObject(i),a=answers.getJSONObject(i);
                    String type=q.getString("type");
                    if(type.equals("open"))a.getString("answer");
                    else{
                        int sel=a.getInt("selected");
                        if(sel<(type.equals("choice")?-1:0)||sel>=q.getJSONArray("options").length())throw new JSONException("Некорректный вариант");
                        if(type.equals("choice")&&sel!=-1&&(a.getInt("confidence")<0||a.getInt("confidence")>3))throw new JSONException("Некорректная уверенность");
                    }
                }
            }
            return;
        }
        if(parts.length!=3)throw new JSONException("Некорректный ключ");
        int idx;try{idx=Integer.parseInt(parts[2]);}catch(NumberFormatException e){throw new JSONException("Некорректный индекс");}
        if(idx<0||idx>=pack.questions.length())throw new JSONException("Некорректный индекс");
        JSONObject q=pack.questions.getJSONObject(idx);
        switch(parts[0]){
            case "lab-input": if(!(value instanceof String)||!q.getString("type").equals("open"))throw new JSONException("Некорректный текст");break;
            case "lab-partial": if(!(value instanceof Boolean)||!q.getString("type").equals("open"))throw new JSONException("Некорректный флаг");break;
            case "lab-choice": if(!(value instanceof Integer)||q.optJSONArray("options")==null||(Integer)value< -1||(Integer)value>=q.getJSONArray("options").length()+(q.getString("type").equals("choice")?1:0))throw new JSONException("Некорректный вариант");break;
            case "lab-cert": if(!(value instanceof Integer)||!q.getString("type").equals("choice")||(Integer)value< -1||(Integer)value>3)throw new JSONException("Некорректная уверенность");break;
            default: throw new JSONException("Некорректное поле");
        }
    }
    static JSONObject aggregate(JSONArray rows,String mode)throws JSONException{
        int runs=0,scored=0,right=0,total=0,knownRight=0,knownTotal=0,memory=0,memoryTotal=0,meaning=0,meaningTotal=0;
        long words=0,active=0,wall=0,wallWords=0;
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.getJSONObject(i), read=r.optJSONObject("reading"),s=r.getJSONObject("score");
            if(read==null)read=new JSONObject();
            if(r.has("parentResultId"))continue;
            if(!mode.equals("all")&&!mode.equals(read.optString("mode")))continue;
            runs++;int t=s.getInt("total");if(t>0){scored++;total+=t;right+=s.getInt("correct");}
            if(s.has("withoutGuess")){knownRight+=s.getInt("withoutGuess");knownTotal+=t;}
            if(s.has("memoryCorrect")){memory+=s.getInt("memoryCorrect");memoryTotal+=s.getInt("memoryTotal");}
            if(s.has("understandingCorrect")){meaning+=s.getInt("understandingCorrect");meaningTotal+=s.getInt("understandingTotal");}
            long w=read.optLong("totalWords",0),a=read.optLong("active",0),b=read.optLong("wall",0);
            if(w>0&&w<=5000000&&a>0&&a<=864000000){words+=w;active+=a;}
            if(w>0&&w<=5000000&&b>0&&b<=864000000){wallWords+=w;wall+=b;}
        }
        return new JSONObject().put("runs",runs).put("scored",scored).put("total",total).put("correct",right)
            .put("knownTotal",knownTotal).put("knownCorrect",knownRight).put("memoryTotal",memoryTotal).put("memoryCorrect",memory)
            .put("understandingTotal",meaningTotal).put("understandingCorrect",meaning).put("words",words).put("active",active)
            .put("actualWpm",active==0?0:Math.round(words*60000.0/active)).put("withBreaksWpm",wall==0?0:Math.round(wallWords*60000.0/wall));
    }
}

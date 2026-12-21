package io.github.stellmoire.focus;

import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Conservative, local rules. Recommendations are trial settings, not measured optimums. */
final class ReadingCoach {
    static final long DAY=86400000L;
    static final String[] GENRES={"fiction","study","other"};
    static boolean genre(String v){for(String g:GENRES)if(g.equals(v))return true;return false;}
    static String label(String g){return g.equals("fiction")?"Художественная":g.equals("study")?"Учебная":"Другая / не указана";}
    static JSONObject meta(JSONObject map,JSONObject result){
        JSONObject x=map.optJSONObject(result.optString("resultId"));return x==null?new JSONObject():x;
    }
    static String genreOf(JSONObject map,JSONObject r){
        String g=meta(map,r).optString("genre",r.optString("genre","other"));return genre(g)?g:"other";
    }
    static int tempo(JSONObject r){
        JSONObject x=r.optJSONObject("reading");
        if(x==null||!("Focus".equals(x.optString("mode"))||"RSVP".equals(x.optString("mode"))))return 0;
        int w=x.optInt("initialWpm",x.optInt("targetWpm",0));
        if(w<200||w>550||w%25!=0||x.optInt("finalWpm",w)!=w||x.optBoolean("speedChanged",false))return 0;
        if(!x.has("actualWpm")||Math.abs(x.optInt("actualWpm")-w)>w*.20)return 0;
        return w;
    }
    static boolean eligible(JSONObject r){
        JSONObject s=r.optJSONObject("score");
        return !r.has("parentResultId")&&tempo(r)>0&&s!=null&&s.optInt("total")>=8&&s.has("withoutGuess")&&s.optInt("memoryTotal")>=2&&s.optInt("understandingTotal")>=2&&s.has("memoryCorrect")&&s.has("understandingCorrect");
    }
    static JSONObject advise(JSONArray rows,JSONObject metadata,String genre,int fallback)throws JSONException{
        ArrayList<JSONObject> eligible=new ArrayList<>();
        for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);if(genre.equals(genreOf(metadata,r))&&eligible(r))eligible.add(r);}
        eligible.sort((a,b)->Long.compare(b.optLong("completedAt"),a.optLong("completedAt")));
        int speed=eligible.isEmpty()?fallback:tempo(eligible.get(0));
        speed=ReaderProfile.clamp(speed,200,550);
        HashSet<String> tasks=new HashSet<>();HashSet<String> attemptIds=new HashSet<>();HashMap<String,Long> completion=new HashMap<>();
        int count=0,n=0,right=0,m=0,mr=0,u=0,ur=0,comfortCount=0,comfortSum=0,fatigueCount=0,highFatigue=0,lowComfort=0;
        for(JSONObject r:eligible){
            if(tempo(r)!=speed||!tasks.add(r.optString("taskId")))continue;
            JSONObject s=r.getJSONObject("score"), meta=meta(metadata,r);
            count++;attemptIds.add(r.optString("resultId"));completion.put(r.optString("resultId"),r.optLong("completedAt",0));n+=s.getInt("total");right+=s.getInt("withoutGuess");
            m+=s.getInt("memoryTotal");mr+=s.getInt("memoryCorrect");u+=s.getInt("understandingTotal");ur+=s.getInt("understandingCorrect");
            int c=meta.optInt("comfort",-1),f=meta.optInt("fatigue",-1);
            if(c>=1&&c<=5){comfortCount++;comfortSum+=c;if(c<=2)lowComfort++;}
            if(f>=0&&f<=4){fatigueCount++;if(f>=3)highFatigue++;}
            if(count==5)break;
        }
        int delayedN=0,delayedRight=0;HashSet<String> delayedParents=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.getJSONObject(i),s=r.optJSONObject("score");
            String parent=r.optString("parentResultId");
            if(attemptIds.contains(parent)&&completion.get(parent)>0&&r.optLong("completedAt",0)>=completion.get(parent)+DAY&&s!=null&&s.has("withoutGuess")&&s.optInt("total")>0&&delayedParents.add(parent)){
                delayedN+=s.optInt("total");delayedRight+=s.optInt("withoutGuess");
            }
        }
        double score=n==0?0:right/(double)n,mem=m==0?0:mr/(double)m,meaning=u==0?0:ur/(double)u;
        int proposed=speed;String state="collect",reason="Нужно 3 разных текста одного жанра при одинаковом темпе, минимум 8 закрытых вопросов на текст.";
        if(count>=3){
            state="hold";reason="Сохрани темп и собери дополнительные данные.";
            double threshold=genre.equals("study")?.85:.80;
            if(score<.65||mem<.60||meaning<.70||lowComfort>0||highFatigue>0||(delayedN>=4&&delayedRight/(double)delayedN<.60)){
                proposed=Math.max(200,speed-25);state="reduce";reason="Есть слабый результат памяти, понимания или комфорта. Попробуй на 25 слов/мин медленнее; обычное чтение тоже остаётся вариантом.";
            }else if(score>=threshold&&mem>=threshold&&meaning>=threshold&&comfortCount==count&&fatigueCount==count&&comfortSum>=4*count&&highFatigue==0&&(delayedN<4||delayedRight/(double)delayedN>=threshold)){
                proposed=Math.min(550,speed+25);state="trial";reason="Результаты достаточно устойчивы для пробного шага +25. Это гипотеза, не доказанный оптимум.";
            }else if(comfortCount<count||fatigueCount<count){reason="Не хватает оценок комфорта и усталости. Скорость не повышается.";}
        }
        if(proposed==speed&&state.equals("trial")){state="hold";reason="Достигнут верхний предел диапазона. Сохрани темп.";}
        if(proposed==speed&&state.equals("reduce")){state="hold";reason="Достигнут нижний предел RSVP. Попробуй обычное чтение или более короткие сеансы.";}
        return new JSONObject().put("speed",proposed).put("baseline",speed).put("state",state).put("reason",reason)
            .put("runs",count).put("total",n).put("right",right).put("memory",mr).put("memoryTotal",m)
            .put("meaning",ur).put("meaningTotal",u).put("comfortCount",comfortCount).put("fatigueCount",fatigueCount).put("delayedTotal",delayedN).put("delayedRight",delayedRight);
    }
    static JSONObject delayedPackage(LabPackage original,JSONObject result)throws JSONException{
        String parent=result.getString("resultId");UUID.fromString(parent);
        long due=result.getLong("completedAt")+DAY;
        JSONArray qs=original.data.optJSONArray("delayedQuestions");
        if(qs==null||qs.length()==0){
            qs=new JSONArray().put(new JSONObject().put("id","recall").put("type","open").put("prompt","Не перечитывая текст, восстанови его содержание своими словами."))
                .put(new JSONObject().put("id","details").put("type","open").put("prompt","Какие конкретные детали или аргументы сохранились в памяти?"))
                .put(new JSONObject().put("id","meaning").put("type","open").put("prompt","Какую главную мысль или причинно-следственную связь ты помнишь?"));
        }
        String id="delay-"+parent;
        String title="Через 24 ч · "+original.title;if(title.length()>200)title=title.substring(0,200);
        JSONObject p=new JSONObject().put("format","focus-lab").put("version",1).put("id",id).put("title",title).put("text","")
            .put("genre",result.optString("genre","other")).put("parentResultId",parent).put("dueAt",due).put("questions",qs);
        new LabPackage(p);return p;
    }
    static String delayedKey(String parent){return UUID.nameUUIDFromBytes(("focus-delay:"+parent).getBytes(StandardCharsets.UTF_8)).toString();}
    static boolean isDue(LabPackage p,long now){return !p.data.has("parentResultId")||now>=p.data.optLong("dueAt",Long.MAX_VALUE);}
    static JSONObject cleanMeta(JSONObject src)throws JSONException{
        JSONObject out=new JSONObject();if(src.length()>1000)throw new JSONException("Слишком много оценок");
        for(Iterator<String> it=src.keys();it.hasNext();){
            String key=it.next();UUID.fromString(key);JSONObject x=src.getJSONObject(key),v=new JSONObject();
            String g=x.optString("genre","other");if(!genre(g))throw new JSONException("Неизвестный жанр");
            v.put("genre",g);
            if(x.has("comfort")){int c=x.getInt("comfort");if(c<1||c>5)throw new JSONException("Комфорт вне диапазона");v.put("comfort",c);}
            if(x.has("fatigue")){int f=x.getInt("fatigue");if(f<0||f>4)throw new JSONException("Усталость вне диапазона");v.put("fatigue",f);}
            out.put(key,v);
        }return out;
    }
}

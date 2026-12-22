package io.github.stellmoire.focus;

import org.json.*;
import java.util.HashSet;

final class LabPackage {
    static final int MAX_BYTES=2*1024*1024;
    final JSONObject data;
    final String id,title,text,mode,recallPolicy;
    final int wpm;
    final boolean breaks;
    final JSONArray questions,glossary;
    LabPackage(JSONObject obj)throws JSONException {
        if(!"focus-lab".equals(obj.optString("format"))||obj.optInt("version")!=1)
            throw new JSONException("Нужен focus-lab версии 1.");
        id=required(obj,"id",100);title=required(obj,"title",200);
        text=obj.optString("text","");if(text.length()>500000)throw new JSONException("Слишком длинный текст.");
        JSONObject r=obj.optJSONObject("reading");
        mode=r==null?"Focus":r.optString("mode","Focus");
        if(!mode.equals("Focus")&&!mode.equals("Immersion"))throw new JSONException("Неизвестный режим.");
        wpm=r==null?250:r.optInt("wpm",250);
        if(wpm<200||wpm>550||wpm%25!=0)throw new JSONException("Скорость 200–550 с шагом 25.");
        breaks=r==null||r.optBoolean("autoBreaks",true);
        questions=obj.getJSONArray("questions");
        if(questions.length()<1||questions.length()>100)throw new JSONException("Допустимо 1–100 вопросов.");
        HashSet<String> ids=new HashSet<>();boolean closed=false;
        for(int i=0;i<questions.length();i++){
            JSONObject q=questions.getJSONObject(i);
            if(!ids.add(required(q,"id",100)))throw new JSONException("Повтор ID вопроса.");
            required(q,"prompt",3000);
            String type=q.getString("type");
            if(type.equals("open")){
                if(closed)throw new JSONException("Открытые вопросы должны идти первыми.");
            }else if(type.equals("choice")||type.equals("survey")){
                closed=true;JSONArray options=q.getJSONArray("options");
                if(options.length()<2||options.length()>12)throw new JSONException("Допустимо 2–12 вариантов.");
                HashSet<String> unique=new HashSet<>();
                for(int j=0;j<options.length();j++){
                    String option=options.getString(j);
                    if(option.trim().isEmpty()||option.length()>1000||!unique.add(option))throw new JSONException("Некорректные варианты.");
                }
                if(type.equals("choice")){
                    int key=q.getInt("correctIndex");
                    if(key<0||key>=options.length())throw new JSONException("Некорректный ключ.");
                    String category=q.getString("category");
                    if(!category.equals("memory")&&!category.equals("understanding"))throw new JSONException("Неизвестная категория.");
                }
            }else throw new JSONException("Неизвестный тип вопроса.");
        }
        if(obj.has("genre")&&!ReadingCoach.genre(obj.getString("genre")))throw new JSONException("Неизвестный жанр");
        if(obj.has("parentResultId")){
            java.util.UUID.fromString(obj.getString("parentResultId"));
            if(!text.trim().isEmpty()||obj.optLong("dueAt",0)<=0||obj.has("delayedQuestions"))throw new JSONException("Некорректная отложенная проверка");
        }
        recallPolicy=obj.optString("recallPolicy","standard");
        if(!"standard".equals(recallPolicy)&&!"none".equals(recallPolicy))throw new JSONException("Неизвестный режим повторения");
        if("none".equals(recallPolicy)&&obj.has("delayedQuestions"))throw new JSONException("Повторение отключено");
        if(obj.has("delayedQuestions")){
            JSONArray delayed=obj.getJSONArray("delayedQuestions");
            if(delayed.length()==0)throw new JSONException("Пустая отложенная проверка");
            new LabPackage(new JSONObject().put("format","focus-lab").put("version",1).put("id","validation").put("title","validation").put("questions",delayed));
        }
        glossary=ReadingGlossary.parse(obj);
        data=obj;
    }
    boolean shouldScheduleRecall(){return "standard".equals(recallPolicy)&&!text.trim().isEmpty()&&!data.has("parentResultId");}
    private static String required(JSONObject o,String key,int max)throws JSONException{
        String v=o.getString(key);if(v.trim().isEmpty()||v.length()>max)throw new JSONException("Некорректное поле: "+key);return v;
    }
    JSONObject summarize(JSONArray answers)throws JSONException{
        int total=0,right=0,noGuess=0,unknown=0,wrong=0,guess=0,confident=0,confidentWrong=0,memory=0,memoryRight=0,meaning=0,meaningRight=0;
        int[] counts=new int[4],correct=new int[4];
        JSONArray detailed=new JSONArray();
        for(int i=0;i<questions.length();i++){
            JSONObject q=questions.getJSONObject(i), a=answers.getJSONObject(i);
            String type=q.getString("type");JSONObject out=new JSONObject(a.toString()).put("id",q.getString("id")).put("prompt",q.getString("prompt")).put("type",type);
            if(type.equals("choice")){
                total++;boolean m=q.getString("category").equals("memory");if(m)memory++;else meaning++;
                int selected=a.optInt("selected",-1),certainty=a.optInt("confidence",-1),key=q.getInt("correctIndex");
                boolean ok=selected==key;out.put("category",q.getString("category")).put("correctIndex",key).put("correctAnswer",q.getJSONArray("options").getString(key)).put("correct",ok);
                if(selected==-1){unknown++;out.put("answer","Не помню");}
                else{
                    out.put("answer",q.getJSONArray("options").getString(selected));
                    if(certainty>=0&&certainty<4){counts[certainty]++;if(ok)correct[certainty]++;}
                    if(certainty==3)guess++;if(certainty==0){if(ok)confident++;else confidentWrong++;}
                    if(ok){right++;if(certainty!=3)noGuess++;if(m)memoryRight++;else meaningRight++;}else wrong++;
                }
            }else if(type.equals("survey"))out.put("answer",q.getJSONArray("options").getString(a.getInt("selected")));
            detailed.put(out);
        }
        JSONArray levels=new JSONArray();for(int i=0;i<4;i++)levels.put(new JSONObject().put("count",counts[i]).put("correct",correct[i]));
        return new JSONObject().put("format","focus-lab-result").put("version",1).put("taskId",id).put("title",title)
            .put("score",new JSONObject().put("total",total).put("correct",right).put("withoutGuess",noGuess)
                .put("unknown",unknown).put("wrong",wrong).put("guessed",guess).put("confidentCorrect",confident).put("confidentWrong",confidentWrong)
                .put("memoryTotal",memory).put("memoryCorrect",memoryRight).put("understandingTotal",meaning).put("understandingCorrect",meaningRight).put("confidence",levels))
            .put("answers",detailed);
    }
}

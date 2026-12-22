package io.github.stellmoire.focus;

import org.json.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;

final class ReadingGlossary {
    static final int MAX_ENTRIES=200, MAX_SAVED=500;
    private static String field(JSONObject row,String key,int max)throws JSONException{
        Object v=row.get(key);
        if(!(v instanceof String)||((String)v).trim().isEmpty()||((String)v).length()>max)throw new JSONException("Некорректное поле словаря: "+key);
        return ((String)v).trim();
    }
    static String normalize(String s){return s.trim().toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[\\s\\p{Punct}«»—–]+"," ").trim();}
    static JSONArray parse(JSONObject task)throws JSONException{
        JSONArray result=new JSONArray();if(!task.has("glossary"))return result;
        JSONArray rows=task.getJSONArray("glossary");if(rows.length()>MAX_ENTRIES)throw new JSONException("Слишком большой словарь");
        HashSet<String> seen=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String term=field(row,"term",200),label=field(row,"label",200),def=field(row,"definition",1000);
            String key=normalize(term);
            if(key.isEmpty()||!seen.add(key))throw new JSONException("Повтор или пустой термин");
            result.put(new JSONObject().put("term",term).put("label",label).put("definition",def));
        }
        return result;
    }
    static ArrayList<JSONObject> search(JSONArray rows,String query){
        ArrayList<JSONObject> result=new ArrayList<>();String q=normalize(query);
        if(q.isEmpty())return result;
        for(int i=0;i<rows.length()&&result.size()<20;i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            String term=normalize(row.optString("term")),label=normalize(row.optString("label"));
            if(term.equals(q)||label.equals(q)||term.contains(q)||label.contains(q))result.add(row);
        }
        return result;
    }
    static String bounded(String value,int max){String s=value.trim();if(s.length()<=max)return s;int end=max;if(Character.isHighSurrogate(s.charAt(end-1)))end--;return s.substring(0,end);}
    static String context(String page,String query){
        if(query.trim().isEmpty())return "";
        String needle=query.trim().toLowerCase(Locale.ROOT);int at=page.toLowerCase(Locale.ROOT).indexOf(needle);
        if(at<0)return "";
        int start=Math.max(0,at-180),end=Math.min(page.length(),at+needle.length()+180);
        if(start>0&&Character.isLowSurrogate(page.charAt(start)))start--;
        if(end<page.length()&&Character.isHighSurrogate(page.charAt(end-1)))end--;
        return bounded(page.substring(start,end),600);
    }
    static String prompt(String query,String excerpt){
        return "Объясни по-русски простыми словами значение выражения: «"+bounded(query,200)+"». Укажи исторический или языковой контекст, если уместно. Не пересказывай произведение и не раскрывай дальнейший сюжет."+
            (excerpt.isEmpty()?"":"\nФрагмент только для контекста:\n"+bounded(excerpt,600));
    }
    static JSONArray validateSaved(JSONArray saved)throws JSONException{
        if(saved.length()>MAX_SAVED)throw new JSONException("Слишком большой личный словарь");
        JSONArray clean=new JSONArray();HashSet<String> seen=new HashSet<>();
        for(int i=0;i<saved.length();i++){
            JSONObject row=saved.getJSONObject(i);
            String term=field(row,"term",200),key=normalize(term);
            Object value=row.get("definition");
            if(key.isEmpty()||!seen.add(key)||!(value instanceof String)||((String)value).length()>1000)
                throw new JSONException("Некорректная статья личного словаря");
            clean.put(new JSONObject().put("term",term).put("label",term).put("definition",((String)value).trim()));
        }
        return clean;
    }
    static JSONArray save(JSONArray saved,String term,String definition)throws JSONException{
        term=bounded(term,200);definition=bounded(definition,1000);String key=normalize(term);
        if(key.isEmpty())throw new JSONException("Введи слово");
        JSONArray out=new JSONArray();boolean replaced=false;
        for(int i=0;i<saved.length();i++){
            JSONObject row=saved.getJSONObject(i);
            if(normalize(row.getString("term")).equals(key)){
                if(!replaced){out.put(new JSONObject().put("term",term).put("label",term).put("definition",definition));replaced=true;}
            }else out.put(row);
        }
        if(!replaced){if(out.length()>=MAX_SAVED)throw new JSONException("Словарь заполнен (500 слов)");out.put(new JSONObject().put("term",term).put("label",term).put("definition",definition));}
        return out;
    }
}

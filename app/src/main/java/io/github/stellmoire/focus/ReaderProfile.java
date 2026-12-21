package io.github.stellmoire.focus;

import org.json.*;

/** Reading-only appearance and rhythm settings. The original engine is not modified. */
final class ReaderProfile {
    static final String[] IDS={"classic","fiction","study"};
    static final String[] NAMES={"Классический","Художественная литература","Учебная литература"};
    static final String[] THEMES={"Графит","Чёрный","Сепия","Светлый"};
    static final String[] FONTS={"Моноширинный","Без засечек","С засечками"};
    static final String[] ACCENTS={"Красный","Янтарный","Бирюзовый","Синий"};
    final int speed,pageFont,wordFont,theme,typeface,accent,rhythm,interval,restSeconds;
    final boolean rests,guides;
    ReaderProfile(JSONObject o){
        speed=200+25*((clamp(o.optInt("speed",350),200,550)-200)/25);
        pageFont=clamp(o.optInt("pageFont",19),15,28);wordFont=clamp(o.optInt("wordFont",36),20,60);
        theme=clamp(o.optInt("theme",0),0,3);typeface=clamp(o.optInt("typeface",0),0,2);accent=clamp(o.optInt("accent",0),0,3);
        rhythm=clamp(o.optInt("rhythm",100),0,200);interval=clamp(o.optInt("interval",120),30,600);
        restSeconds=clamp(o.optInt("restSeconds",15),5,60);rests=o.optBoolean("rests",true);guides=o.optBoolean("guides",true);
    }
    static int clamp(int x,int a,int b){return Math.max(a,Math.min(b,x));}
    static ReaderProfile defaults(String id,int speed,int font,boolean rest){
        JSONObject o=new JSONObject();
        try{
            o.put("speed",id.equals("fiction")?250:id.equals("study")?225:speed).put("pageFont",font).put("rests",rest);
            if(id.equals("study"))o.put("rhythm",150).put("interval",90);
        }catch(JSONException impossible){throw new IllegalStateException(impossible);}
        return new ReaderProfile(o);
    }
    JSONObject json(){
        try{return new JSONObject().put("speed",speed).put("pageFont",pageFont).put("wordFont",wordFont).put("theme",theme)
            .put("typeface",typeface).put("accent",accent).put("rhythm",rhythm).put("interval",interval).put("restSeconds",restSeconds)
            .put("rests",rests).put("guides",guides);}
        catch(JSONException e){throw new IllegalStateException(e);}
    }
    ReaderProfile live(int wpm,int font,boolean rest){
        JSONObject o=json();try{o.put("speed",wpm).put("pageFont",font).put("rests",rest);}catch(JSONException e){throw new IllegalStateException(e);}
        return new ReaderProfile(o);
    }
    int background(){return new int[]{0xff08090d,0xff000000,0xfff0e2c7,0xfffafafa}[theme];}
    int foreground(){return theme<2?0xffeeedf2:0xff25221e;}
    int highlight(){return (theme<2?new int[]{0xffff6275,0xffffc15a,0xff66dfd1,0xff8fbfff}:new int[]{0xffa51b36,0xff835000,0xff006b63,0xff174b9c})[accent];}
    static boolean validId(String id){for(String v:IDS)if(v.equals(id))return true;return false;}
    static String name(String id){for(int i=0;i<IDS.length;i++)if(IDS[i].equals(id))return NAMES[i];return NAMES[0];}
    static final class Timing {
        private final ReadingEngine engine;
        private final double squares;
        Timing(ReadingEngine e){engine=e;double s=0;for(ReadingEngine.Word w:e.words)s+=w.weight*w.weight;squares=s;}
        double duration(int index,int wpm,int strength){
            double classic=engine.duration(index,wpm);
            if(strength==100)return classic;
            double flat=60000.0/wpm;
            if(strength<100)return flat+(classic-flat)*strength/100.0;
            double w=engine.words.get(index).weight, strong=w*w/squares*engine.words.size()*flat;
            return classic+(strong-classic)*(strength-100)/100.0;
        }
    }
}

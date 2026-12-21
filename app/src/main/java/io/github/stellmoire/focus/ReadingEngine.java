package io.github.stellmoire.focus;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure Java reading engine: offsets refer to the unchanged source text. */
public final class ReadingEngine {
    public static final class Word {
        public final String text;
        public final int start, end, pivot;
        public final boolean paragraph, sentence;
        public final double weight;
        Word(String text, int start, int end, boolean paragraph) {
            this.text=text; this.start=start; this.end=end; this.paragraph=paragraph;
            List<Integer> letters=new ArrayList<>();
            for(int i=0;i<text.length();) {
                int cp=text.codePointAt(i);
                if(Character.isLetterOrDigit(cp)) letters.add(i);
                i+=Character.charCount(cp);
            }
            int n=letters.size();
            pivot=n==0?0:letters.get(Math.min(n-1,(int)Math.floor(n*.38)));
            sentence=text.matches("(?s).*[.!?…][»”\"')\\]]*$");
            boolean comma=text.matches("(?s).*[,;:][»”\"')\\]]*$");
            weight=.77+Math.min(n,15)*.042+Math.max(0,n-7)*.055+
                (sentence?.80:comma?.30:0)+(paragraph?.65:0);
        }
    }
    public final String source;
    public final List<Word> words=new ArrayList<>();
    private double sum=0;
    public ReadingEngine(String source) {
        this.source=source;
        Matcher m=Pattern.compile("(?U)\\S+").matcher(source);
        List<int[]> offsets=new ArrayList<>();
        int pending=-1;
        while(m.find()){
            String t=m.group();
            if(t.codePoints().anyMatch(Character::isLetterOrDigit)){
                offsets.add(new int[]{pending<0?m.start():pending,m.end()});pending=-1;
            }else if(t.matches("[—–-]")){pending=m.start();}
        }
        for(int i=0;i<offsets.size();i++){
            int[] p=offsets.get(i);
            int next=i+1<offsets.size()?offsets.get(i+1)[0]:source.length();
            boolean para=i+1==offsets.size()||source.substring(p[1],next).matches("(?s).*\\n\\s*\\n.*");
            Word w=new Word(source.substring(p[0],p[1]),p[0],p[1],para);words.add(w);sum+=w.weight;
        }
    }
    public double duration(int index,int wpm){
        if(wpm<=0)throw new IllegalArgumentException("Positive WPM required");
        return words.get(index).weight/sum*words.size()*60000.0/wpm;
    }
    public int sentenceStart(int index){
        int p=Math.max(0,Math.min(index,words.size()-1));
        while(p>0&&!words.get(p-1).sentence&&!words.get(p-1).paragraph)p--;
        return p;
    }
    public int previousSentence(int index){
        int p=sentenceStart(index);
        return p==index&&p>0?sentenceStart(p-1):p;
    }
    public int pageEnd(int start,int limit){
        int max=Math.min(words.size(),start+limit);
        if(max==words.size())return max;
        for(int i=max;i>start+limit/2;i--)if(words.get(i-1).paragraph)return i;
        for(int i=max;i>start+limit/2;i--)if(words.get(i-1).sentence)return i;
        return max;
    }
    public String page(int from,int to){
        if(from>=to)return "";
        return source.substring(words.get(from).start,words.get(to-1).end);
    }
}


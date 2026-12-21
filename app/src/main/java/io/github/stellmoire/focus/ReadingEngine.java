package io.github.stellmoire.focus;

import java.util.ArrayList;
import java.util.List;

/** Unicode scanner with source offsets; no JVM-specific regex flags. */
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
            int last=text.length()-1;
            while(last>=0 && "»”\"')]".indexOf(text.charAt(last))>=0) last--;
            char mark=last<0?0:text.charAt(last);
            sentence=".!?…".indexOf(mark)>=0;
            boolean comma=",;:".indexOf(mark)>=0;
            weight=.77+Math.min(n,15)*.042+Math.max(0,n-7)*.055+
                (sentence?.80:comma?.30:0)+(paragraph?.65:0);
        }
    }
    public final String source;
    public final List<Word> words=new ArrayList<>();
    private double sum=0;
    private static boolean space(int c){return Character.isWhitespace(c)||Character.isSpaceChar(c)||c==0xfeff;}
    public ReadingEngine(String source) {
        this.source=source;
        int i=0,pending=-1;
        List<int[]> offsets=new ArrayList<>();
        while(i<source.length()){
            int cp=source.codePointAt(i);
            if(space(cp)){i+=Character.charCount(cp);continue;}
            int start=i; boolean hasLetter=false;
            while(i<source.length()){
                cp=source.codePointAt(i);
                if(space(cp))break;
                if(Character.isLetterOrDigit(cp))hasLetter=true;
                i+=Character.charCount(cp);
            }
            if(hasLetter){
                offsets.add(new int[]{pending<0?start:pending,i});
                pending=-1;
            }else if(i-start==1&&"—–-".indexOf(source.charAt(start))>=0){
                pending=start;
            }
        }
        for(int k=0;k<offsets.size();k++){
            int[] p=offsets.get(k);
            int next=k+1<offsets.size()?offsets.get(k+1)[0]:source.length();
            int lines=0;
            for(int j=p[1];j<next;j++){
                char c=source.charAt(j);
                if(c=='\n'||c=='\r'&&(j+1>=next||source.charAt(j+1)!='\n'))lines++;
                if(c=='\u2029')lines+=2;
            }
            Word w=new Word(source.substring(p[0],p[1]),p[0],p[1],k+1==offsets.size()||lines>=2);
            words.add(w);sum+=w.weight;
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

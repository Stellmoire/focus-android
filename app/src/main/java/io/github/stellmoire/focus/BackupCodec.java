package io.github.stellmoire.focus;

import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Versioned, bounded backup format. New IDs prevent overwriting live files before commit. */
final class BackupCodec {
    static final int MAX_BYTES=24*1024*1024, MAX_TEXT=5*1024*1024;
    static final String FORMAT="focus-backup";
    static byte[] read(InputStream in,int max)throws IOException{
        if(in==null)throw new IOException("Файл недоступен.");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buf=new byte[8192];int n;
        while((n=in.read(buf))!=-1){if(n==0)continue;if(n>max-out.size())throw new IOException("Слишком большой файл.");out.write(buf,0,n);}
        return out.toByteArray();
    }
    static JSONObject parse(byte[] bytes)throws Exception{
        if(bytes.length>MAX_BYTES)throw new IOException("Слишком большой архив.");
        JSONObject input=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        if(!FORMAT.equals(input.optString("format"))||input.optInt("version")!=1)throw new IOException("Неизвестный формат резервной копии.");
        JSONArray list=input.getJSONArray("books"), result=new JSONArray();
        if(list.length()>1000)throw new IOException("Слишком много книг.");
        for(int i=0;i<list.length();i++){
            JSONObject src=list.getJSONObject(i);
            String text=src.getString("text"), title=src.getString("title");
            if(text.getBytes(StandardCharsets.UTF_8).length>MAX_TEXT||text.indexOf(0)>=0)throw new IOException("Некорректный текст книги.");
            ReadingEngine engine=new ReadingEngine(text);
            if(engine.words.isEmpty())throw new IOException("В архиве пустая книга.");
            String mode=src.optString("mode","Immersion");
            if(!mode.equals("Immersion")&&!mode.equals("Focus")&&!mode.equals("Hybrid")&&!mode.equals("Study"))mode="Immersion";
            JSONObject book=new JSONObject();
            book.put("id",UUID.randomUUID().toString()).put("title",title).put("text",text)
                .put("words",engine.words.size()).put("pos",Math.max(0,Math.min(engine.words.size(),src.optInt("pos"))))
                .put("mode",mode).put("hybridFocus",src.optBoolean("hybridFocus")).put("notes",src.optString("notes",""));
            BookImport.copyMetadata(src,book,engine.words.size());
            result.put(book);
        }
        JSONArray hist=input.getJSONArray("history");
        if(hist.length()>500)throw new IOException("Слишком много записей статистики.");
        JSONArray clean=new JSONArray();
        for(int i=0;i<hist.length();i++){
            JSONObject row=hist.getJSONObject(i), x=new JSONObject();
            x.put("date",Math.max(0,row.optLong("date"))).put("title",row.optString("title",""))
             .put("mode",row.optString("mode","")).put("words",Math.max(0,row.optInt("words")))
             .put("active",Math.max(0,row.optLong("active"))).put("wall",Math.max(0,row.optLong("wall")))
             .put("pauses",Math.max(0,row.optInt("pauses"))).put("rewinds",Math.max(0,row.optInt("rewinds")))
             .put("rests",Math.max(0,row.optInt("rests")));
            clean.put(x);
        }
        if(input.has("readingGlossary"))input.put("readingGlossary",ReadingGlossary.validateSaved(input.getJSONArray("readingGlossary")));
        input.put("books",result).put("history",clean);
        input.put("wpm",Math.max(200,Math.min(550,200+25*((input.optInt("wpm",350)-200)/25))));
        input.put("font",Math.max(15,Math.min(28,input.optInt("font",19))));
        return input;
    }
}

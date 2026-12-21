package io.github.stellmoire.focus;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.parser.Parser;
import org.json.*;

/** Offline book conversion. ZIPs are never extracted to the filesystem. */
final class BookImport {
    static final int INPUT_LIMIT=32*1024*1024, TEXT_LIMIT=5*1024*1024;
    static final class Book {
        String title,author="",format;
        final StringBuilder content=new StringBuilder();
        final ArrayList<Integer> starts=new ArrayList<>();
        final ArrayList<String> labels=new ArrayList<>();
        byte[] cover;
        Book(String title,String format){this.title=title;this.format=format;}
        void chapter(String label){
            if(starts.size()<2000){starts.add(content.length());labels.add(label.trim().isEmpty()?"Раздел "+(starts.size()):label.trim());}
        }
        void paragraph(String text)throws IOException{
            String t=text.trim();if(t.isEmpty())return;
            if((long)content.length()+t.length()+2>TEXT_LIMIT)throw new IOException("Слишком большой текст");
            content.append(t).append("\n\n");
        }
        String text(){return content.toString();}
        JSONArray chapters(ReadingEngine e)throws JSONException{
            JSONArray a=new JSONArray();
            for(int i=0;i<starts.size();i++){
                int p=wordAt(e,starts.get(i));
                if(p<e.words.size()&&(a.length()==0||a.getJSONObject(a.length()-1).getInt("pos")!=p))
                    a.put(new JSONObject().put("title",labels.get(i)).put("pos",p));
            }
            return a;
        }
    }
    static int wordAt(ReadingEngine e,int offset){
        int l=0,r=e.words.size();while(l<r){int m=(l+r)>>>1;if(e.words.get(m).end<=offset)l=m+1;else r=m;}return l;
    }
    static String local(Element e){String n=e.tagName();int i=n.indexOf(':');return (i<0?n:n.substring(i+1)).toLowerCase(Locale.ROOT);}
    static List<Element> elements(Element root,String name){
        List<Element> found=new ArrayList<>();for(Element e:root.getAllElements())if(local(e).equals(name.toLowerCase(Locale.ROOT)))found.add(e);return found;
    }
    static Element first(Element root,String name){for(Element e:root.getAllElements())if(local(e).equals(name.toLowerCase(Locale.ROOT)))return e;return null;}
    static String value(Element root,String name){Element e=first(root,name);return e==null?"":e.text().trim();}
    static String attr(Element e,String name){for(Attribute a:e.attributes()){String k=a.getKey();if(k.equals(name)||k.endsWith(":"+name))return a.getValue();}return "";}
    static Document xml(byte[] bytes)throws IOException{
        // jsoup parses local bytes only; it does not resolve external DTDs or fetch linked files.
        return Jsoup.parse(new ByteArrayInputStream(bytes),null,"",Parser.xmlParser());
    }
    static Map<String,byte[]> unzip(byte[] bytes)throws IOException{
        Map<String,byte[]> m=new LinkedHashMap<>();long total=0;int count=0;
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(bytes))){
            ZipEntry entry;
            while((entry=zip.getNextEntry())!=null){
                if(++count>3000)throw new IOException("Слишком много файлов в архиве");
                if(entry.isDirectory())continue;
                byte[] data=BackupCodec.read(zip,Math.min(16*1024*1024,(int)(64*1024*1024-total)));
                total+=data.length;if(total>64*1024*1024)throw new IOException("Слишком большой распакованный архив");
                if(m.put(entry.getName(),data)!=null)throw new IOException("Повтор файла в архиве");
            }
        }
        return m;
    }
    static byte[] required(Map<String,byte[]> zip,String path)throws IOException{
        byte[] b=zip.get(path);if(b==null)throw new IOException("В книге отсутствует обязательный файл: "+path);return b;
    }
    static String resolve(String base,String href)throws IOException{
        try{
            java.net.URI u=new java.net.URI(null,null,"/"+base,null).resolve(href.replace(" ","%20")).normalize();
            if(u.getScheme()!=null||u.getAuthority()!=null||u.getPath()==null||u.getPath().contains("/../"))throw new IOException("Внешняя ссылка не поддерживается");
            return u.getPath().replaceFirst("^/","");
        }catch(java.net.URISyntaxException|IllegalArgumentException e){throw new IOException("Некорректная ссылка EPUB",e);}
    }
    static Book epub(byte[] bytes,String fallback)throws IOException{
        Map<String,byte[]> z=unzip(bytes);
        if(z.containsKey("META-INF/encryption.xml"))throw new IOException("EPUB с шифрованием или DRM не поддерживается");
        Element root=first(xml(required(z,"META-INF/container.xml")),"rootfile");
        if(root==null)throw new IOException("Нет структуры EPUB");
        String path=attr(root,"full-path");Document opf=xml(required(z,path));
        Book b=new Book(value(opf,"title"),"EPUB");if(b.title.isEmpty())b.title=fallback;b.author=value(opf,"creator");
        Map<String,Element> manifest=new HashMap<>();
        Element man=first(opf,"manifest"),spine=first(opf,"spine");
        if(man==null||spine==null)throw new IOException("Нет оглавления EPUB");
        for(Element e:elements(man,"item"))manifest.put(attr(e,"id"),e);
        String coverId="";
        for(Element e:elements(opf,"meta"))if("cover".equals(attr(e,"name")))coverId=attr(e,"content");
        for(Element e:manifest.values())if(attr(e,"properties").contains("cover-image")||(!coverId.isEmpty()&&coverId.equals(attr(e,"id")))){
            byte[] data=z.get(resolve(path,attr(e,"href")));if(data!=null&&data.length<=1024*1024)b.cover=data;break;
        }
        for(Element ref:elements(spine,"itemref")){
            if("no".equals(attr(ref,"linear")))continue;
            Element item=manifest.get(attr(ref,"idref"));if(item==null)continue;
            String href=resolve(path,attr(item,"href"));byte[] data=z.get(href);if(data==null)continue;
            Document doc=Jsoup.parse(new ByteArrayInputStream(data),null,"");Element body=doc.body();
            body.select("script,style,svg,noscript,nav").remove();
            Element heading=body.selectFirst("h1,h2,h3");
            b.chapter(heading==null?"Раздел "+(b.starts.size()+1):heading.text());
            // WholeText preserves text order; block separators are inserted explicitly.
            htmlText(body,b);
        }
        return b;
    }
    private static void htmlText(Element root,Book b)throws IOException{
        StringBuilder p=new StringBuilder();
        walk(root,p,b,0);b.paragraph(p.toString());
    }
    private static void flush(StringBuilder p,Book b)throws IOException{b.paragraph(p.toString());p.setLength(0);}
    private static void walk(Node n,StringBuilder p,Book b,int depth)throws IOException{
        if(depth>128)throw new IOException("Слишком сложная структура HTML");
        if(n instanceof TextNode){p.append(((TextNode)n).getWholeText().replace('\u00a0',' '));return;}
        if(n instanceof Element){
            Element e=(Element)n;String tag=e.normalName();
            if(tag.equals("br")){p.append('\n');return;}
            boolean block=e.isBlock();if(block)flush(p,b);
            for(Node child:e.childNodes())walk(child,p,b,depth+1);
            if(block)flush(p,b);
        }
    }
    static Book fb2(byte[] bytes,String fallback)throws IOException{
        Document doc=xml(bytes);Element desc=first(doc,"title-info");
        Book b=new Book(desc==null?"":value(desc,"book-title"),"FB2");if(b.title.isEmpty())b.title=fallback;
        if(desc!=null){
            List<String> authors=new ArrayList<>();
            for(Element a:elements(desc,"author")){String name=(value(a,"first-name")+" "+value(a,"middle-name")+" "+value(a,"last-name")).trim().replaceAll(" +"," ");if(!name.isEmpty())authors.add(name);}
            b.author=String.join(", ",authors);
            Element cp=first(desc,"coverpage"),img=cp==null?null:first(cp,"image");
            if(img!=null){String id=attr(img,"href").replaceFirst("^#","");
                for(Element bin:elements(doc,"binary"))if(attr(bin,"id").equals(id)){
                    try{String encoded=bin.text().replaceAll("\\s","");if(encoded.length()<=1400000)b.cover=Base64.getDecoder().decode(encoded);}catch(IllegalArgumentException ignored){}break;
                }
            }
        }
        for(Element body:elements(doc,"body")){
            if(!attr(body,"name").isEmpty())continue;
            for(Element e:body.getAllElements()){
                String tag=local(e);
                if(tag.equals("section")){
                    Element title=null;for(Element child:e.children())if(local(child).equals("title")){title=child;break;}
                    if(title!=null)b.chapter(title.text());
                }
                if(tag.equals("p")||tag.equals("v")||tag.equals("subtitle"))b.paragraph(e.text());
            }
        }
        return b;
    }
    static Book docx(byte[] bytes,String fallback)throws IOException{
        Map<String,byte[]> z=unzip(bytes);Book b=new Book(fallback,"DOCX");
        if(z.containsKey("docProps/core.xml")){
            Document core=xml(z.get("docProps/core.xml"));String title=value(core,"title");if(!title.isEmpty())b.title=title;b.author=value(core,"creator");
        }
        Document doc=xml(required(z,"word/document.xml"));
        for(Element p:elements(doc,"p")){
            StringBuilder t=new StringBuilder();
            for(Element el:p.getAllElements()){
                String tag=local(el);if(tag.equals("t"))t.append(el.wholeText());else if(tag.equals("tab"))t.append(' ');else if(tag.equals("br"))t.append('\n');
            }
            Element style=first(p,"pStyle");String v=style==null?"":attr(style,"val").toLowerCase(Locale.ROOT);
            if(v.startsWith("heading")||v.startsWith("заголовок")||v.equals("title"))b.chapter(t.toString());
            b.paragraph(t.toString());
        }
        return b;
    }
    static Book plain(String title,String source)throws IOException{
        Book b=new Book(title,"TXT");b.content.append(source);
        int start=0;
        while(start<source.length()){
            int end=source.indexOf('\n',start);if(end<0)end=source.length();
            String line=source.substring(start,end).trim();
            if(line.length()<160&&line.toLowerCase(Locale.ROOT).matches("^(глава|часть|chapter|part)\\s+.+")){b.starts.add(start);b.labels.add(line);if(b.starts.size()>=2000)break;}
            start=end+1;
        }
        return b;
    }
    static void copyMetadata(JSONObject src,JSONObject dst,int words)throws JSONException{
        if(src.has("lastRead"))dst.put("lastRead",Math.max(0,src.optLong("lastRead")));
        for(String k:new String[]{"author","format","collection","cover"})if(src.has(k)){
            String v=src.optString(k);if(v.length()<=(k.equals("cover")?350000:500))dst.put(k,v);
        }
        for(String k:new String[]{"chapters","bookmarks"}){
            JSONArray a=src.optJSONArray(k),out=new JSONArray();if(a==null)continue;
            for(int i=0;i<Math.min(2000,a.length());i++){
                JSONObject x=a.optJSONObject(i);if(x==null)continue;int p=x.optInt("pos",-1);
                if(p>=0&&p<words)out.put(new JSONObject().put("pos",p).put("title",x.optString("title")).put("quote",x.optString("quote")).put("note",x.optString("note")));
            }
            dst.put(k,out);
        }
    }
}

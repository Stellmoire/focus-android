package io.github.stellmoire.focus;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayDeque;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final int BG=0xff121318, PANEL=0xff22242e, TEXT=0xffeeedf2, MUTED=0xffa4a8b6, RED=0xffff6275;
    private static final int PICK=20, BACKUP_OUT=21, BACKUP_IN=22, LAB_IN=23, LAB_OUT=24, LAB_HISTORY_IN=25, LAB_BACKUP_OUT=26, LAB_BACKUP_IN=27, LIMIT=5*1024*1024;
    private final Handler h=new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private JSONArray books, history;
    private LinearLayout root, body;
    private TextView status, rateLabel;
    private Button play, back, forward;
    private PivotView pivot;
    private ReadingEngine engine;
    private JSONObject book;
    private String screen="home", mode="Immersion", sessionMode="Immersion";
    private boolean focus=false, playing=false, resting=false, autoRest=true, lab=false;
    private int pos=0, wpm=350, font=19, pageEnd=0, maxPos=0, sessionFrom=0;
    private long activeMs=0, clockStart=0, wallStart=0, breakAt=120000, restEnd=0;
    private int pauses=0, replays=0, rests=0;
    private boolean clockOn=false, sessionOpen=false, maintenanceBusy=false;
    private boolean glossaryOpen=false, selectionOpen=false, foreground=false;
    private final ArrayDeque<Integer> pageStack=new ArrayDeque<>();
    private final Runnable tick=this::nextWord;
    private final Runnable restTick=this::restUpdate;
    private static final String DEMO="Утром Лена пришла в маленькую мастерскую на берегу реки. На столе лежали письма и старый компас. Она собиралась продать мастерскую, но заметила конверт с именем деда.\n\nВ письме дед просил сохранить деревянную лодку для школьного кружка. Лена позвонила знакомому учителю. Вместе они договорились отремонтировать лодку и передать её детям.\n\nК вечеру Лена отменила продажу лодки. Мастерскую она всё же собиралась продать: ей было важно исполнить просьбу деда, а не хранить все его вещи. На прощание учитель подарил ей фотографию будущих учеников.";
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        prefs=getSharedPreferences("focus",MODE_PRIVATE);
        books=array(prefs.getString("books","[]"));history=array(prefs.getString("history","[]"));recoverSession();migrateLabHistory();
        wpm=prefs.getInt("wpm",350);font=prefs.getInt("font",19);autoRest=prefs.getBoolean("rest",true);
        initializeProfiles();loadProfile();home();
        if(getIntent().getBooleanExtra(RecallReminderReceiver.OPEN,false))delayedMenu();
        RecallReminderReceiver.refresh(this);
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);
        if(intent.getBooleanExtra(RecallReminderReceiver.OPEN,false)){
            if(maintenanceBusy){notice("Заверши текущую операцию, затем открой отложенную память.");return;}
            if(screen.equals("reader")){stopPlayback();record();}
            fullReader=false;activePack=null;lab=false;loadProfile();delayedMenu();
        }
    }
    private JSONArray array(String s){try{return new JSONArray(s);}catch(JSONException e){return new JSONArray();}}
    private void put(JSONObject obj,String key,Object value){try{obj.put(key,value);}catch(JSONException e){throw new IllegalStateException(e);}}
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size,int color){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(5),0,dp(5));return t;
    }
    private android.graphics.drawable.GradientDrawable surface(int color,int radius,boolean border){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
        d.setColor(color);d.setCornerRadius(dp(radius));if(border)d.setStroke(dp(1),0xff34353e);return d;
    }
    private android.graphics.drawable.RippleDrawable ripple(int color,int radius,boolean border){
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x20ffffff),surface(color,radius,border),surface(0xffffffff,radius,false));
    }
    private Button button(String s,Runnable action){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(TEXT);b.setTextSize(14);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(12),dp(10),dp(12),dp(10));
        b.setBackground(ripple(PANEL,12,true));b.setStateListAnimator(null);
        b.setOnClickListener(v->action.run());return b;
    }
    private Button primary(String s,Runnable action){
        Button b=button(s,action);b.setBackground(ripple(0xffeaeaf0,12,false));b.setTextColor(BG);return b;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private void equal(LinearLayout l,View v){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
        if(l.getChildCount()>0)lp.leftMargin=dp(8);l.addView(v,lp);
    }
    private void addSpaced(LinearLayout parent,View v,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(gap);parent.addView(v,lp);
    }
    private TextView brand(){
        TextView t=text("FOCUS",30,TEXT);t.setLetterSpacing(.10f);t.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));
        android.text.SpannableString logo=new android.text.SpannableString("FOCUS");
        logo.setSpan(new android.text.style.ForegroundColorSpan(RED),1,2,0);t.setText(logo);return t;
    }
    private void base(String title,boolean scroll){
        systemReaderUi(false);root=column();root.setBackgroundColor(BG);root.setPadding(dp(16),dp(10),dp(16),dp(12));setContentView(root);
        LinearLayout head=row();TextView brand=brand();equal(head,brand);
        TextView sub=text(title.equals("READING SYSTEM")?"":title,13,MUTED);head.addView(sub);
        if(title.equals("READING SYSTEM")){
            Button settings=button("",this::maintenance);settings.setCompoundDrawablesWithIntrinsicBounds(0,0,R.drawable.ic_settings,0);settings.setContentDescription("Настройки и резервная копия");
            head.addView(settings,new LinearLayout.LayoutParams(dp(48),dp(48)));
        }
        root.addView(head);
        if(title.equals("READING SYSTEM")){
            TextView subtitle=text("PERSONAL READING SYSTEM",12,MUTED);subtitle.setLetterSpacing(.08f);root.addView(subtitle);
        }
        View rule=new View(this);rule.setBackgroundColor(0xff30313b);
        LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,dp(1));line.topMargin=dp(8);line.bottomMargin=dp(10);root.addView(rule,line);
        body=column();
        if(scroll){ScrollView sv=new ScrollView(this);sv.setFillViewport(true);sv.setClipToPadding(false);sv.addView(body);root.addView(sv,new LinearLayout.LayoutParams(-1,0,1));}
        else root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
    }
    private void label(String s){TextView t=text(s,14,MUTED);t.setLineSpacing(dp(2),1.05f);body.addView(t);}
    private void title(String s){TextView t=text(s,21,TEXT);t.setTypeface(Typeface.DEFAULT_BOLD);addSpaced(body,t,8);}
    private void notice(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private LinearLayout card(){
        LinearLayout c=column();c.setPadding(dp(14),dp(12),dp(14),dp(12));c.setBackground(surface(PANEL,16,true));return c;
    }
    private int modeIcon(String icon){
        switch(icon){
            case "▤": return R.drawable.ic_book;
            case "⊡": return R.drawable.ic_scan;
            case "⇄": return R.drawable.ic_switch;
            case "✎": return R.drawable.ic_note;
            case "◉": return R.drawable.ic_lab;
            case "▥": return R.drawable.ic_chart;
            default: return R.drawable.ic_settings;
        }
    }
    private View modeCard(String icon,String name,String description,Runnable click){
        LinearLayout c=row();c.setPadding(dp(14),dp(12),dp(14),dp(12));c.setBackground(ripple(PANEL,16,false));c.setMinimumHeight(dp(92));
        ImageView symbol=new ImageView(this);symbol.setImageResource(modeIcon(icon));symbol.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        symbol.setPadding(dp(6),dp(6),dp(6),dp(6));symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        c.addView(symbol,new LinearLayout.LayoutParams(dp(38),dp(38)));
        LinearLayout words=column();TextView heading=text(name,19,TEXT);heading.setTypeface(Typeface.DEFAULT_BOLD);
        words.addView(heading);TextView desc=text(description,15,MUTED);desc.setPadding(0,0,0,dp(3));words.addView(desc);
        LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(0,-2,1);wp.leftMargin=dp(8);c.addView(words,wp);
        TextView chevron=text("›",24,MUTED);chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);c.addView(chevron);
        c.setFocusable(true);c.setClickable(true);c.setOnClickListener(v->click.run());return c;
    }
    private void home(){
        screen="home";base("READING SYSTEM",true);
        title("Твоя библиотека");
        LinearLayout actions=row();equal(actions,primary("+ Книга",this::pick));equal(actions,button("+ Вставить текст",this::paste));addSpaced(body,actions,6);
        if(books.length()==0){
            LinearLayout empty=card();empty.addView(text("Первый текст",19,TEXT));empty.addView(text("Добавь EPUB, FB2, DOCX, PDF или TXT. Всё хранится на телефоне.",14,MUTED));addSpaced(body,empty,10);
        }
        LinearLayout filters=row();equal(filters,button("Сортировка",this::sortBooks));equal(filters,button("Коллекции",this::filterCollections));addSpaced(body,filters,8);
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Название или автор");search.setText(libraryQuery);
        body.setFocusableInTouchMode(true);body.requestFocus();LinearLayout entries=column();body.addView(search);body.addView(entries);drawBooks(entries);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int c,int f){}
            public void onTextChanged(CharSequence t,int a,int b,int c){libraryQuery=t.toString();drawBooks(entries);}
            public void afterTextChanged(android.text.Editable e){}
        });
        title("Выбрать режим чтения");
        addSpaced(body,modeCard("▤","Immersion","Художественное погружение",()->chooseBook("Immersion")),8);
        addSpaced(body,modeCard("⊡","Focus","Одно слово · адаптивный RSVP",()->chooseBook("Focus")),10);
        addSpaced(body,modeCard("⇄","Hybrid","Комбинированное чтение",()->chooseBook("Hybrid")),10);
        addSpaced(body,modeCard("✎","Study","Заметки и свободный пересказ",()->chooseBook("Study")),10);
        addSpaced(body,modeCard("◉","Reading Lab","Проверка памяти и понимания",this::labMenu),10);
        title("Мой FOCUS");
        addSpaced(body,modeCard("Аа","Мой словарь","Слова и собственные объяснения",()->glossaryDialog("",false)),8);
        addSpaced(body,modeCard("▥","Статистика","Скорость, время и история чтения",this::stats),8);
        addSpaced(body,modeCard("⚙","Сервис","Резервная копия и диагностика",this::maintenance),10);
        label("Локальное чтение · Beta 02. Удерживай карточку книги для удаления.");
    }

    private String libraryQuery="",collectionFilter="",librarySort="recent";
    private void sortBooks(){
        String[] names={"Недавно прочитанные","По названию","По автору","По прогрессу"};
        String[] keys={"recent","title","author","progress"};
        new AlertDialog.Builder(this).setTitle("Сортировка").setItems(names,(d,i)->{librarySort=keys[i];home();}).show();
    }
    private void filterCollections(){
        java.util.TreeSet<String> names=new java.util.TreeSet<>();
        for(int i=0;i<books.length();i++){String c=books.optJSONObject(i).optString("collection");if(!c.isEmpty())names.add(c);}
        java.util.ArrayList<String> items=new java.util.ArrayList<>();items.add("Все книги");items.addAll(names);
        new AlertDialog.Builder(this).setTitle("Коллекции").setItems(items.toArray(new String[0]),(d,i)->{collectionFilter=i==0?"":items.get(i);home();}).show();
    }
    private void drawBooks(LinearLayout entries){
        entries.removeAllViews();java.util.ArrayList<JSONObject> list=new java.util.ArrayList<>();
        String q=libraryQuery.trim().toLowerCase(java.util.Locale.ROOT);
        for(int i=0;i<books.length();i++){
            JSONObject b=books.optJSONObject(i);if(b==null)continue;
            if(!collectionFilter.isEmpty()&&!collectionFilter.equals(b.optString("collection")))continue;
            if(!(b.optString("title")+" "+b.optString("author")).toLowerCase(java.util.Locale.ROOT).contains(q))continue;
            list.add(b);
        }
        list.sort((a,b)->{
            switch(librarySort){
                case "title":return a.optString("title").compareToIgnoreCase(b.optString("title"));
                case "author":return a.optString("author").compareToIgnoreCase(b.optString("author"));
                case "progress":return Double.compare(progress(b),progress(a));
                default:return Long.compare(b.optLong("lastRead"),a.optLong("lastRead"));
            }
        });
        if(!collectionFilter.isEmpty())entries.addView(text("Коллекция: "+collectionFilter,13,MUTED));
        if(list.isEmpty())entries.addView(text("Нет книг по этому фильтру",14,MUTED));
        for(JSONObject b:list){
            String name=b.optString("title");int pct=(int)(progress(b)*100);
            LinearLayout entry=row();entry.setPadding(dp(12),dp(12),dp(12),dp(12));entry.setBackground(ripple(PANEL,16,true));
            entry.addView(bookCover(b),new LinearLayout.LayoutParams(dp(56),dp(80)));
            LinearLayout info=column();TextView t=text(name,18,TEXT);t.setTypeface(Typeface.DEFAULT_BOLD);info.addView(t);
            if(!b.optString("author").isEmpty())info.addView(text(b.optString("author"),13,MUTED));
            info.addView(text(b.optString("format","TXT")+" · "+b.optInt("words")+" слов · "+pct+"%",13,MUTED));
            ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);p.setMax(100);p.setProgress(pct);p.setProgressTintList(android.content.res.ColorStateList.valueOf(RED));info.addView(p,new LinearLayout.LayoutParams(-1,dp(5)));
            LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(0,-2,1);ip.leftMargin=dp(12);entry.addView(info,ip);
            entry.setClickable(true);entry.setFocusable(true);entry.setOnClickListener(v->choose(b));
            entry.setOnLongClickListener(v->{new AlertDialog.Builder(this).setTitle("Удалить «"+name+"»?").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->delete(b)).show();return true;});
            addSpaced(entries,entry,10);
        }
    }
    private double progress(JSONObject b){return Math.max(0,Math.min(1,b.optInt("pos")/(double)Math.max(1,b.optInt("words"))));}
    private String encodeCover(byte[] bytes){
        if(bytes==null||bytes.length==0)return "";
        try{
            android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
            if(o.outWidth<=0||o.outHeight<=0||o.outWidth>16000||o.outHeight>16000)return "";
            o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>512)o.inSampleSize*=2;
            o.inJustDecodeBounds=false;android.graphics.Bitmap bm=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(bm==null)return "";
            ByteArrayOutputStream out=new ByteArrayOutputStream();bm.compress(android.graphics.Bitmap.CompressFormat.JPEG,80,out);bm.recycle();
            return java.util.Base64.getEncoder().encodeToString(out.toByteArray());
        }catch(Exception|OutOfMemoryError e){return "";}
    }
    private View bookCover(JSONObject b){
        String encoded=b.optString("cover");
        if(!encoded.isEmpty()&&encoded.length()<350000)try{
            byte[] data=java.util.Base64.getDecoder().decode(encoded);
            android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();options.inJustDecodeBounds=true;
            android.graphics.BitmapFactory.decodeByteArray(data,0,data.length,options);
            if(options.outWidth>0&&options.outHeight>0&&options.outWidth<=16000&&options.outHeight<=16000){
                options.inSampleSize=1;while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>512)options.inSampleSize*=2;
                options.inJustDecodeBounds=false;android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeByteArray(data,0,data.length,options);
                if(bitmap!=null){ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackground(surface(PANEL,6,true));image.setClipToOutline(true);return image;}
            }
        }catch(Exception|OutOfMemoryError ignored){}
        LinearLayout cover=column();cover.setGravity(Gravity.CENTER);cover.setPadding(dp(5),dp(5),dp(5),dp(5));cover.setBackground(surface(0xff33313d,6,true));
        TextView logo=text("F",25,RED);logo.setTypeface(Typeface.SERIF,Typeface.BOLD);cover.addView(logo);TextView tag=text(b.optString("format","TXT"),11,TEXT);cover.addView(tag);return cover;
    }
    private void editMetadata(JSONObject b){
        LinearLayout l=column();l.setPadding(dp(16),0,dp(16),0);
        EditText name=new EditText(this),author=new EditText(this),collection=new EditText(this);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});author.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});collection.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});
        name.setHint("Название");name.setText(b.optString("title"));author.setHint("Автор");author.setText(b.optString("author"));collection.setHint("Коллекция");collection.setText(b.optString("collection"));
        l.addView(name);l.addView(author);l.addView(collection);
        new AlertDialog.Builder(this).setTitle("Книга").setView(l).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(d,w)->{
            String n=name.getText().toString().trim();if(!n.isEmpty())put(b,"title",n);put(b,"author",author.getText().toString().trim());put(b,"collection",collection.getText().toString().trim());saveBooks();choose(b);
        }).show();
    }
    private void bookLocations(JSONObject b,String key){
        JSONArray list=b.optJSONArray(key);if(list==null||list.length()==0){notice(key.equals("chapters")?"Оглавление не найдено":"Закладок пока нет");return;}
        String[] names=new String[list.length()];
        for(int i=0;i<names.length;i++){JSONObject x=list.optJSONObject(i);names[i]=x.optString("title")+" · "+(x.optInt("pos")+1)+" слово"+(x.optString("quote").isEmpty()?"":"\n"+x.optString("quote"))+(x.optString("note").isEmpty()?"":"\n"+x.optString("note"));}
        new AlertDialog.Builder(this).setTitle(key.equals("chapters")?"Оглавление":"Закладки и цитаты").setItems(names,(d,i)->{
            if(key.equals("bookmarks"))new AlertDialog.Builder(this).setTitle(list.optJSONObject(i).optString("title")).setItems(new String[]{"Перейти","Поделиться цитатой","Удалить"},(a,k)->{
                JSONObject x=list.optJSONObject(i);
                if(k==0)jumpBook(b,x.optInt("pos"));else if(k==1)share(x.optString("quote")+"\n"+x.optString("note"));else{list.remove(i);saveBooks();bookLocations(b,key);}
            }).show();else jumpBook(b,list.optJSONObject(i).optInt("pos"));
        }).show();
    }
    private void jumpBook(JSONObject b,int target){
        if(screen.equals("reader")&&!lab&&book==b){
            stopPlayback();record();pos=Math.max(0,Math.min(engine.words.size()-1,target));startSession();reader();
        }else{put(b,"pos",Math.max(0,Math.min(b.optInt("words")-1,target)));saveBooks();String m=b.optString("mode","Immersion");open(b,m.equals("Study")?"Immersion":m);}
    }
    private void pauseForLibraryDialog(){if(playing||resting){pauses++;stopPlayback();stopClock();play.setText("▶ Продолжить");update();savePosition();}}
    private void readerBookMenu(){
        pauseForLibraryDialog();
        new AlertDialog.Builder(this).setTitle("Книга").setItems(new String[]{"Оглавление","Закладки","Добавить закладку и цитату","Поиск по тексту","Профиль чтения","Полноэкранный режим"},(d,i)->{
            if(i==0)bookLocations(book,"chapters");else if(i==1)bookLocations(book,"bookmarks");else if(i==2)addBookmark();else if(i==3)readerSearch();else if(i==4)switchReadingProfile();else toggleFullReader();
        }).show();
    }
    private void readerLocations(String key){
        pauseForLibraryDialog();
        new AlertDialog.Builder(this).setTitle("Навигация").setItems(new String[]{"Оглавление","Закладки"},(d,i)->bookLocations(book,i==0?"chapters":"bookmarks")).show();
    }
    private void addBookmark(){
        pauseForLibraryDialog();int at=Math.min(pos,engine.words.size()-1);
        String quote=engine.page(at,Math.min(engine.words.size(),at+18));
        LinearLayout l=column();l.setPadding(dp(16),0,dp(16),0);l.addView(text(quote,15,TEXT));EditText note=new EditText(this);note.setHint("Заметка (необязательно)");l.addView(note);
        new AlertDialog.Builder(this).setTitle("Закладка и цитата").setView(l).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(d,w)->{
            JSONArray marks=book.optJSONArray("bookmarks");if(marks==null){marks=new JSONArray();put(book,"bookmarks",marks);}
            JSONObject mark=new JSONObject();put(mark,"pos",at);put(mark,"title","Закладка "+(marks.length()+1));put(mark,"quote",quote);put(mark,"note",note.getText().toString());if(marks.length()>=2000){notice("Достигнут предел закладок");return;}marks.put(mark);saveBooks();notice("Закладка сохранена");
        }).show();
    }
    private void readerSearch(){pauseForLibraryDialog();searchBook(book);}
    private void searchBook(JSONObject b){
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Слово или фраза");
        new AlertDialog.Builder(this).setTitle("Поиск по книге").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Найти",(d,w)->{
            String query=input.getText().toString().trim();if(query.isEmpty())return;
            new Thread(()->{
                try{
                    ReadingEngine e;
                    try(FileInputStream in=new FileInputStream(file(b))){e=new ReadingEngine(decode(readLimited(in)));}
                    java.util.regex.Matcher matcher=java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(query),java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.UNICODE_CASE).matcher(e.source);
                    java.util.ArrayList<Integer> positions=new java.util.ArrayList<>();java.util.ArrayList<String> snippets=new java.util.ArrayList<>();
                    while(matcher.find()&&positions.size()<100){
                        int at=BookImport.wordAt(e,matcher.start());if(at>=e.words.size())continue;positions.add(at);
                        snippets.add((at+1)+": "+e.page(Math.max(0,at-4),Math.min(e.words.size(),at+12)));
                    }
                    runOnUiThread(()->{
                        if(isDestroyed()||isFinishing())return;
                        if(positions.isEmpty()){notice("Ничего не найдено");return;}
                        new AlertDialog.Builder(this).setTitle("Совпадения · "+positions.size()+(positions.size()==100?"+":"")).setItems(snippets.toArray(new String[0]),(a,i)->jumpBook(b,positions.get(i))).show();
                    });
                }catch(Exception e){runOnUiThread(()->importError("Не удалось выполнить поиск",e));}
            },"focus-book-search").start();
        }).show();
    }

    private void chooseBook(String m){
        if(books.length()==0){notice("Сначала добавь текст");return;}
        String[] names=new String[books.length()];
        for(int i=0;i<names.length;i++)names[i]=books.optJSONObject(i).optString("title");
        new AlertDialog.Builder(this).setTitle(m).setItems(names,(d,i)->open(books.optJSONObject(i),m)).show();
    }
    private void choose(JSONObject b){
        screen="bookdetail";base("Библиотека",true);
        LinearLayout heading=row();heading.addView(bookCover(b),new LinearLayout.LayoutParams(dp(88),dp(122)));
        LinearLayout words=column();TextView name=text(b.optString("title"),24,TEXT);name.setTypeface(Typeface.SERIF);words.addView(name);
        words.addView(text(b.optString("author",""),14,MUTED));words.addView(text(b.optString("format","TXT")+" · "+b.optInt("words")+" слов",13,MUTED));
        LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(0,-2,1);wp.leftMargin=dp(12);heading.addView(words,wp);addSpaced(body,heading,8);
        addSpaced(body,primary("Продолжить · "+b.optString("mode","Immersion"),()->open(b,b.optString("mode","Immersion"))),12);
        for(String m:new String[]{"Immersion","Focus","Hybrid","Study"})addSpaced(body,button(m,()->open(b,m)),6);
        addSpaced(body,button("Оглавление",()->bookLocations(b,"chapters")),8);
        addSpaced(body,button("Закладки и цитаты",()->bookLocations(b,"bookmarks")),6);
        addSpaced(body,button("Поиск по тексту",()->searchBook(b)),6);
        addSpaced(body,button("Название, автор и коллекция",()->editMetadata(b)),6);
        addSpaced(body,button("С начала",()->{put(b,"pos",0);saveBooks();open(b,"Immersion");}),6);
        addSpaced(body,button("‹ Библиотека",this::home),8);
    }
    private void saveBooks(){prefs.edit().putString("books",books.toString()).apply();}
    private File file(JSONObject b){return new File(getFilesDir(),b.optString("id")+".txt");}
    private void delete(JSONObject b){
        for(int i=0;i<books.length();i++)if(books.optJSONObject(i)==b){books.remove(i);break;}
        file(b).delete();prefs.edit().remove("notes:"+b.optString("id")).apply();saveBooks();home();
    }
    private void pick(){
        try{
            Intent in=new Intent(Intent.ACTION_OPEN_DOCUMENT);
            in.setType("*/*");in.addCategory(Intent.CATEGORY_OPENABLE);
            in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(in,PICK);
        }catch(Exception e){importError("Не удалось открыть выбор файлов",e);}
    }
    private void importError(String message,Throwable e){
        android.util.Log.e("FOCUS_IMPORT",message,e);
        FocusApplication.record(this,"import",e);
        if(isFinishing()||isDestroyed())return;
        String reason=e.getMessage();
        new AlertDialog.Builder(this).setTitle("Ошибка импорта")
            .setMessage(message+"\n\n"+e.getClass().getSimpleName()+(reason==null?"":": "+reason))
            .setPositiveButton("Закрыть",null).show();
    }
    private void paste(){
        LinearLayout l=column();l.setPadding(dp(16),0,dp(16),0);
        EditText name=new EditText(this);name.setHint("Название");l.addView(name);
        EditText value=new EditText(this);value.setHint("Текст");value.setMinLines(5);value.setGravity(Gravity.TOP);l.addView(value);
        new AlertDialog.Builder(this).setTitle("Новая книга").setView(l).setNegativeButton("Отмена",null).setPositiveButton("Добавить",(d,w)->addBook(name.getText().toString(),value.getText().toString())).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        if(request==BACKUP_OUT){exportBackup(data.getData());return;}
        if(request==BACKUP_IN){confirmRestore(data.getData());return;}
        if(request==LAB_IN){importLabPackage(data.getData());return;}
        if(request==LAB_OUT){exportPackResult(data.getData());return;}
        if(request==LAB_HISTORY_IN){importHistory(data.getData());return;}
        if(request==LAB_BACKUP_OUT){exportLabBackup(data.getData());return;}
        if(request==LAB_BACKUP_IN){restoreLabBackup(data.getData());return;}
        if(request!=PICK)return;
        Uri uri=data.getData();
        new Thread(()->{
            try{
                String name=null;
                try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                    if(c!=null&&c.moveToFirst())name=c.getString(0);
                }catch(Exception ignored){}
                String mime=getContentResolver().getType(uri);
                String filename=name==null?"Книга":name, lower=filename.toLowerCase(java.util.Locale.ROOT);
                int dot=filename.lastIndexOf('.');String fallback=dot>0?filename.substring(0,dot):filename;
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    byte[] fileBytes=BackupCodec.read(in,BookImport.INPUT_LIMIT);BookImport.Book imported;
                    if(lower.endsWith(".epub")||"application/epub+zip".equals(mime))imported=BookImport.epub(fileBytes,fallback);
                    else if(lower.endsWith(".fb2")||"application/x-fictionbook+xml".equals(mime))imported=BookImport.fb2(fileBytes,fallback);
                    else if(lower.endsWith(".docx")||"application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(mime))imported=BookImport.docx(fileBytes,fallback);
                    else if(lower.endsWith(".pdf")||"application/pdf".equals(mime))imported=PdfImport.read(this,fileBytes,fallback);
                    else if(lower.endsWith(".txt")||"text/plain".equals(mime))imported=BookImport.plain(fallback,decode(fileBytes));
                    else throw new IOException("Поддерживаются TXT, EPUB, FB2, DOCX и PDF.");
                    prepareImportedBook(imported);
                }
            }catch(Exception e){runOnUiThread(()->importError("Не удалось прочитать файл",e));}
            catch(OutOfMemoryError e){runOnUiThread(()->importError("Недостаточно памяти для файла",e));}
        },"focus-import").start();
    }
    private byte[] readLimited(InputStream in)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;
        while((n=in.read(buf))!=-1){if(out.size()+n>LIMIT)throw new IOException("Large file");out.write(buf,0,n);}return out.toByteArray();
    }
    private String decode(byte[] bytes)throws IOException{
        java.nio.charset.Charset charset=StandardCharsets.UTF_8;
        if(bytes.length>=2){
            int x=bytes[0]&255,y=bytes[1]&255;
            if(x==255&&y==254||x==254&&y==255)charset=StandardCharsets.UTF_16;
        }
        String s;
        try{
            s=charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        }catch(java.nio.charset.CharacterCodingException e){
            throw new IOException("Кодировка не поддерживается. Сохрани TXT как UTF-8 или UTF-16 с BOM.",e);
        }
        s=s.startsWith("\uFEFF")?s.substring(1):s;
        if(s.indexOf(0)>=0)throw new IOException("Файл содержит двоичные данные, а не обычный текст.");
        return s;
    }
    private void addBook(String name,String source){
        new Thread(()->{
            try{prepareBook(name,source);}
            catch(Exception e){runOnUiThread(()->importError("Не удалось добавить текст",e));}
            catch(OutOfMemoryError e){runOnUiThread(()->importError("Недостаточно памяти для текста",e));}
        },"focus-paste").start();
    }
    private void prepareBook(String name,String source)throws IOException{prepareImportedBook(BookImport.plain(name,source));}
    private void prepareImportedBook(BookImport.Book imported)throws IOException{
        String name=imported.title,source=imported.text();
        byte[] bytes=source.getBytes(StandardCharsets.UTF_8);
        if(bytes.length>LIMIT)throw new IOException("Максимум 5 МБ.");
        ReadingEngine e=new ReadingEngine(source);
        if(e.words.isEmpty())throw new IOException("В тексте нет слов.");
        JSONObject b=new JSONObject();put(b,"id",UUID.randomUUID().toString());put(b,"title",name==null||name.trim().isEmpty()?"Без названия":name.trim());put(b,"words",e.words.size());put(b,"pos",0);put(b,"mode","Immersion");
        put(b,"author",imported.author);put(b,"format",imported.format);
        try{put(b,"chapters",imported.chapters(e));}catch(JSONException ex){throw new IOException(ex);}
        String cover=encodeCover(imported.cover);if(!cover.isEmpty())put(b,"cover",cover);
        File target=file(b);
        try(FileOutputStream out=new FileOutputStream(target)){out.write(bytes);}
        catch(IOException ex){target.delete();throw ex;}
        runOnUiThread(()->{
            if(isDestroyed()||isFinishing()){target.delete();return;}
            try{
                books.put(b);saveBooks();home();notice("Текст добавлен: "+b.optInt("words")+" слов");
            }catch(Exception ex){importError("Не удалось обновить библиотеку",ex);}
        });
    }
    private void open(JSONObject b,String m){
        try(FileInputStream in=new FileInputStream(file(b))){engine=new ReadingEngine(decode(readLimited(in)));}
        catch(Exception e){FocusApplication.record(this,"open-book",e);notice("Не удалось открыть текст");return;}
        if(engine.words.isEmpty()){notice("Пустой текст");return;}
        book=b;lab=false;fullReader=false;loadProfile();timing=new ReaderProfile.Timing(engine);mode=m;pos=Math.max(0,Math.min(b.optInt("pos"),engine.words.size()));
        if(pos==engine.words.size()){pos=0;notice("Книга завершена: начинаем заново");}
        if(m.equals("Study")){study();return;}
        focus=m.equals("Focus")||(m.equals("Hybrid")&&b.optBoolean("hybridFocus",false));
        startSession();reader();
    }
    private void startSession(){
        activeMs=0;clockOn=false;wallStart=SystemClock.elapsedRealtime();sessionFrom=pos;maxPos=pos;breakAt=currentProfile().interval*1000L;
        pauses=0;replays=0;rests=0;pageStack.clear();sessionMode=mode;playing=false;resting=false;sessionOpen=true;savePosition();
    }
    private long now(){return SystemClock.elapsedRealtime();}
    private long active(){return activeMs+(clockOn?now()-clockStart:0);}
    private void startClock(){if(!clockOn){clockStart=now();clockOn=true;}getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
    private void stopClock(){if(clockOn){activeMs+=now()-clockStart;clockOn=false;}getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
    private JSONObject sessionSnapshot(){
        JSONObject x=new JSONObject();
        put(x,"date",System.currentTimeMillis());put(x,"title",lab?(activePack==null?"Reading Lab":activePack.title):book.optString("title"));
        put(x,"mode",sessionMode);put(x,"profile",lab?"classic":profileId);put(x,"rhythm",currentProfile().rhythm);put(x,"words",Math.max(0,maxPos-sessionFrom));put(x,"active",active());
        put(x,"wall",Math.max(1,now()-wallStart));put(x,"pauses",pauses);put(x,"rewinds",replays);put(x,"rests",rests);
        return x;
    }
    private void savePosition(){
        SharedPreferences.Editor ed=prefs.edit();
        if(!lab){profile=profile.live(wpm,font,autoRest);ed.putString("profile:"+profileId,profile.json().toString()).putInt("wpm",wpm).putInt("font",font).putBoolean("rest",autoRest);}
        if(!lab&&book!=null){
            put(book,"pos",pos);put(book,"mode",mode);put(book,"hybridFocus",focus);put(book,"lastRead",System.currentTimeMillis());
            ed.putString("books",books.toString());
        }
        if(sessionOpen){
            if(lab&&activePack!=null)ed.putString("lab-draft:"+packKey,readingDraft().toString());
            else ed.putString("pendingSession",sessionSnapshot().toString());
        }
        ed.apply();
    }
    private void appendSession(JSONObject x){
        if(x.optLong("active")>=1000||x.optInt("words")>0){
            history.put(x);if(history.length()>500)history.remove(0);
        }
    }
    private void recoverSession(){
        String pending=prefs.getString("pendingSession",null);
        if(pending==null)return;
        try{appendSession(new JSONObject(pending));}
        catch(JSONException e){FocusApplication.record(this,"recover-session",e);}
        prefs.edit().putString("history",history.toString()).remove("pendingSession").commit();
    }
    private void record(){
        if(!sessionOpen)return;
        stopClock();savePosition();
        if(!(lab&&activePack!=null))appendSession(sessionSnapshot());
        sessionOpen=false;
        prefs.edit().putString("history",history.toString()).remove("pendingSession").commit();
    }
    private void reader(){
        screen="reader";if(fullReader&&!lab){fullReadingLayout();return;}base(lab?"Reading Lab":mode,!focus);
        body.addView(text(lab?(activePack==null?"Пробный рассказ":activePack.title):book.optString("title"),19,TEXT));
        LinearLayout nav=row();equal(nav,button("‹ Библиотека",this::leave));
        if(mode.equals("Hybrid"))equal(nav,button(focus?"Страницы":"RSVP",()->{
            stopPlayback();stopClock();focus=!focus;savePosition();reader();
        }));
        if(!lab)equal(nav,button("Книга ⋯",this::readerBookMenu));
        body.addView(nav);
        addSpaced(body,button("Словарь · объяснить слово",()->glossaryDialog("",true)),6);
        status=text("",13,MUTED);body.addView(status);
        if(focus){
            pivot=new PivotView();addSpaced(body,pivot,6);pivot.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(200)));
            LinearLayout controls=row();back=button("↶ Предложение",this::rewind);equal(controls,back);
            play=primary("▶ Читать",this::toggle);equal(controls,play);addSpaced(body,controls,10);
            rateLabel=text(wpm+" слов/мин",16,TEXT);body.addView(rateLabel);
            SeekBar speed=new SeekBar(this);speed.setMax(14);speed.setProgress((wpm-200)/25);
            speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){savePosition();}
                public void onProgressChanged(SeekBar s,int v,boolean user){if(user&&lab&&activePack!=null&&wpm!=200+25*v)labSpeedChanged=true;wpm=200+25*v;rateLabel.setText(wpm+" слов/мин");}
            });body.addView(speed);
            Switch breaks=new Switch(this);breaks.setText("Перерыв "+currentProfile().restSeconds+" сек. каждые ~"+currentProfile().interval+" сек.");breaks.setTextColor(TEXT);breaks.setChecked(autoRest);
            breaks.setOnCheckedChangeListener((b,c)->{autoRest=c;if(c)breakAt=active()+currentProfile().interval*1000L;savePosition();});body.addView(breaks);
            label("Опорная буква неподвижна. Скорость меняется без смены размера шрифта.");update();
        }else{
            LinearLayout tools=row();equal(tools,button("А−",()->{font=Math.max(15,font-1);savePosition();reader();}));equal(tools,button("А+",()->{font=Math.min(28,font+1);savePosition();reader();}));body.addView(tools);
            pageEnd=engine.pageEnd(pos,100);pageButtons();
            TextView p=pageText();addSpaced(body,p,8);
            pageButtons();update();startClock();
        }
    }
    private void pageButtons(){
        LinearLayout controls=row();Button prev=button("‹ Назад",()->{
            if(pos==0)return;
            pos=pageStack.isEmpty()?Math.max(0,pos-100):pageStack.pop();replays++;savePosition();reader();
        });prev.setEnabled(pos>0);equal(controls,prev);
        equal(controls,primary(pageEnd>=engine.words.size()?"Завершить":"Далее ›",()->{
            pageStack.push(pos);pos=pageEnd;maxPos=Math.max(maxPos,pos);savePosition();if(pos>=engine.words.size())complete();else reader();
        }));addSpaced(body,controls,8);
    }
    private void update(){
        if(status!=null)status.setText(String.format(java.util.Locale.ROOT,"%d / %d слов · %d%%",Math.min(pos,engine.words.size()),engine.words.size(),pos*100/engine.words.size()));
        if(pivot!=null&&focus)pivot.invalidate();
    }
    private void toggle(){
        if(resting){endRest();return;}
        if(playing){pauses++;stopPlayback();stopClock();savePosition();play.setText("▶ Продолжить");update();return;}
        if(pos>=engine.words.size()){complete();return;}
        playing=true;startClock();play.setText("Ⅱ Пауза");update();schedule();
    }
    private void schedule(){h.removeCallbacks(tick);h.postDelayed(tick,Math.max(1,Math.round(lab||profile.rhythm==100?engine.duration(pos,wpm):timing.duration(pos,wpm,profile.rhythm))));}
    private void nextWord(){
        if(!playing||!focus||!screen.equals("reader"))return;
        boolean paragraph=engine.words.get(pos).paragraph;
        pos++;maxPos=Math.max(maxPos,pos);
        if(pos>=engine.words.size()){complete();return;}
        if(pos%25==0)savePosition();
        if(autoRest&&paragraph&&active()>=breakAt){beginRest();return;}
        update();schedule();
    }
    private void rewind(){
        if(resting)return;pos=engine.previousSentence(pos);replays++;savePosition();update();if(playing)schedule();
    }
    private void beginRest(){
        stopPlayback();stopClock();resting=true;rests++;restEnd=now()+currentProfile().restSeconds*1000L;breakAt=active()+currentProfile().interval*1000L;
        play.setText("Продолжить сейчас");savePosition();restUpdate();
    }
    private void restUpdate(){
        if(!resting)return;if(now()>=restEnd){endRest();return;}update();h.postDelayed(restTick,250);
    }
    private void endRest(){if(!resting)return;resting=false;h.removeCallbacks(restTick);toggle();}
    private void stopPlayback(){playing=false;resting=false;h.removeCallbacks(tick);h.removeCallbacks(restTick);}
    private void leave(){stopPlayback();record();fullReader=false;systemReaderUi(false);if(lab){lab=false;labMenu();}else home();}
    private void complete(){stopPlayback();record();fullReader=false;systemReaderUi(false);if(lab){if(activePack!=null)finishPackReading();else labQuiz();}else{home();notice("Чтение завершено");}}
    private class PivotView extends View{
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);float fitted=0;final ReaderProfile style=currentProfile();final Typeface tf=Typeface.create(style.typeface==0?Typeface.MONOSPACE:style.typeface==1?Typeface.SANS_SERIF:Typeface.SERIF,Typeface.BOLD);
        PivotView(){super(MainActivity.this);setBackgroundColor(style.background());}
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            paint.setTypeface(tf);paint.setTextSize(100);float side=1;
            for(ReadingEngine.Word word:engine.words){
                int end=word.pivot+Character.charCount(word.text.codePointAt(word.pivot));
                float a=paint.measureText(word.text.substring(word.pivot,end))/2;
                side=Math.max(side,a+Math.max(paint.measureText(word.text.substring(0,word.pivot)),paint.measureText(word.text.substring(end))));
            }
            fitted=Math.max(1,Math.min(style.wordFont*getResources().getDisplayMetrics().scaledDensity,(w/2f-dp(8))*100/side));
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float cx=getWidth()/2f,cy=getHeight()/2f;
            paint.setColor(style.highlight());paint.setStrokeWidth(dp(2));if(style.guides){c.drawLine(cx,dp(20),cx,dp(39),paint);c.drawLine(cx,getHeight()-dp(39),cx,getHeight()-dp(20),paint);}
            paint.setTypeface(tf);paint.setTextSize(fitted==0?dp(25):fitted);paint.setTextAlign(Paint.Align.LEFT);
            float baseline=cy-(paint.ascent()+paint.descent())/2;
            if(resting){paint.setColor(style.foreground());paint.setTextAlign(Paint.Align.CENTER);c.drawText("Отдых "+Math.max(0,(restEnd-now()+999)/1000),cx,baseline,paint);return;}
            if(!playing||pos>=engine.words.size()){paint.setTextAlign(Paint.Align.CENTER);c.drawText("●",cx,baseline,paint);return;}
            ReadingEngine.Word w=engine.words.get(pos);int end=w.pivot+Character.charCount(w.text.codePointAt(w.pivot));
            String l=w.text.substring(0,w.pivot),p=w.text.substring(w.pivot,end),r=w.text.substring(end);
            float half=paint.measureText(p)/2;
            paint.setColor(style.foreground());c.drawText(l,cx-half-paint.measureText(l),baseline,paint);c.drawText(r,cx+half,baseline,paint);
            paint.setColor(style.highlight());c.drawText(p,cx-half,baseline,paint);
        }
    }
    private void study(){
        screen="study";base("Study",true);title(book.optString("title"));label("Запиши основные мысли, пересказ и вопросы к тексту. Оценка свободных ответов выполняется человеком.");
        EditText notes=new EditText(this);notes.setTextColor(TEXT);notes.setHintTextColor(MUTED);notes.setHint("Что запомнилось?");notes.setMinLines(8);notes.setGravity(Gravity.TOP);notes.setText(prefs.getString("notes:"+book.optString("id"),""));body.addView(notes);
        body.addView(button("Сохранить заметки",()->{prefs.edit().putString("notes:"+book.optString("id"),notes.getText().toString()).apply();notice("Сохранено");}));
        body.addView(button("Поделиться заметками",()->share(notes.getText().toString())));
        body.addView(button("‹ Библиотека",this::home));
    }


    private String profileId="classic";
    private ReaderProfile profile;
    private ReaderProfile.Timing timing;
    private boolean fullReader=false;
    private ReaderProfile currentProfile(){return lab?ReaderProfile.defaults("classic",wpm,font,autoRest):profile;}
    private void initializeProfiles(){
        SharedPreferences.Editor ed=prefs.edit();
        for(String id:ReaderProfile.IDS)if(!prefs.contains("profile:"+id))ed.putString("profile:"+id,readProfile(id).json().toString());
        ed.apply();
    }
    private void loadProfile(){
        profileId=prefs.getString("reader-profile","classic");
        if(!ReaderProfile.validId(profileId))profileId="classic";
        profile=readProfile(profileId);
        wpm=profile.speed;font=profile.pageFont;autoRest=profile.rests;
    }
    private ReaderProfile readProfile(String id){
        String saved=prefs.getString("profile:"+id,null);
        if(saved!=null)try{return new ReaderProfile(new JSONObject(saved));}catch(JSONException ignored){}
        return ReaderProfile.defaults(id,prefs.getInt("wpm",350),prefs.getInt("font",19),prefs.getBoolean("rest",true));
    }
    private void profileMenu(){
        screen="profiles";base("FOCUS • Чтение",true);title("Профили чтения");
        label("Профили сохраняются независимо. Reading Lab использует стандартный ритм и параметры задания.");
        for(String id:ReaderProfile.IDS){
            ReaderProfile p=readProfile(id);
            LinearLayout c=card();c.addView(text(ReaderProfile.name(id)+(id.equals(profileId)?" · активен":""),19,TEXT));
            c.addView(text(p.speed+" слов/мин · ритм "+p.rhythm+"% · "+ReaderProfile.THEMES[p.theme],14,MUTED));
            LinearLayout controls=row();equal(controls,primary("Выбрать",()->{prefs.edit().putString("reader-profile",id).apply();loadProfile();profileMenu();}));
            equal(controls,button("Настроить",()->editProfile(id)));c.addView(controls);addSpaced(body,c,10);
        }
        addSpaced(body,button("‹ Сервис",this::maintenance),12);
    }
    private Spinner profileChoice(String label,String[] values,int selected){
        label(label);Spinner spinner=new Spinner(this);
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,values);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(a);spinner.setSelection(selected);body.addView(spinner);return spinner;
    }
    private SeekBar profileSlider(String label,int min,int max,int step,int value,String suffix){
        TextView t=text(label+": "+value+suffix,15,TEXT);body.addView(t);
        SeekBar s=new SeekBar(this);s.setMax((max-min)/step);s.setProgress((value-min)/step);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
            public void onProgressChanged(SeekBar s,int v,boolean user){t.setText(label+": "+(min+v*step)+suffix);}
        });body.addView(s);return s;
    }
    private Switch profileSwitch(String title,boolean value){
        Switch sw=new Switch(this);sw.setText(title);sw.setTextColor(TEXT);sw.setChecked(value);body.addView(sw);return sw;
    }
    private void editProfile(String id){
        screen="profileedit";base("Профиль",true);title(ReaderProfile.name(id));ReaderProfile p=readProfile(id);
        SeekBar speed=profileSlider("Скорость",200,550,25,p.speed," слов/мин");
        SeekBar page=profileSlider("Шрифт страниц",15,28,1,p.pageFont," sp");
        SeekBar word=profileSlider("Максимальный размер RSVP",20,60,1,p.wordFont," sp");
        label("Размер RSVP фиксируется для всей книги и автоматически ограничивается шириной экрана.");
        Spinner theme=profileChoice("Тема чтения",ReaderProfile.THEMES,p.theme);
        Spinner type=profileChoice("Шрифт RSVP",ReaderProfile.FONTS,p.typeface);
        Spinner accent=profileChoice("Опорная буква",ReaderProfile.ACCENTS,p.accent);
        Switch guides=profileSwitch("Метки центра",p.guides);
        SeekBar rhythm=profileSlider("Адаптивность ритма",0,200,25,p.rhythm,"%");
        label("0% — равномерно, 100% — исходный алгоритм, 200% — усиленные паузы. Расчётный средний темп сохраняется.");
        Switch rest=profileSwitch("Автоматический отдых",p.rests);
        SeekBar interval=profileSlider("Интервал отдыха",30,600,15,p.interval," сек");
        SeekBar seconds=profileSlider("Длительность отдыха",5,60,5,p.restSeconds," сек");
        addSpaced(body,primary("Сохранить профиль",()->{
            JSONObject o=new JSONObject();put(o,"speed",200+25*speed.getProgress());put(o,"pageFont",15+page.getProgress());put(o,"wordFont",20+word.getProgress());
            put(o,"theme",theme.getSelectedItemPosition());put(o,"typeface",type.getSelectedItemPosition());put(o,"accent",accent.getSelectedItemPosition());
            put(o,"guides",guides.isChecked());put(o,"rhythm",25*rhythm.getProgress());put(o,"rests",rest.isChecked());
            put(o,"interval",30+15*interval.getProgress());put(o,"restSeconds",5+5*seconds.getProgress());
            prefs.edit().putString("profile:"+id,new ReaderProfile(o).json().toString()).apply();loadProfile();profileMenu();
        }),12);
        addSpaced(body,button("Вернуть исходные настройки",()->{
            ReaderProfile reset=ReaderProfile.defaults(id,350,19,true);prefs.edit().putString("profile:"+id,reset.json().toString()).apply();loadProfile();editProfile(id);
        }),8);
        addSpaced(body,button("‹ Отмена",this::profileMenu),8);
    }
    private void switchReadingProfile(){
        pauseForLibraryDialog();stopClock();savePosition();
        new AlertDialog.Builder(this).setTitle("Профиль чтения").setItems(ReaderProfile.NAMES,(d,i)->{
            prefs.edit().putString("reader-profile",ReaderProfile.IDS[i]).apply();loadProfile();breakAt=active()+profile.interval*1000L;savePosition();reader();
        }).setNegativeButton("Отмена",(d,w)->{if(!focus)startClock();}).setOnCancelListener(d->{if(!focus)startClock();}).show();
    }
    private void toggleFullReader(){
        if(lab)return;stopPlayback();stopClock();savePosition();fullReader=!fullReader;reader();
    }
    private void systemReaderUi(boolean full){
        // Legacy immersive flags remain supported on the Android 8+ target range.
        getWindow().getDecorView().setSystemUiVisibility(full?(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION):0);
    }
    private void fullReadingLayout(){
        root=column();root.setBackgroundColor(BG);root.setPadding(dp(12),dp(10),dp(12),dp(10));setContentView(root);body=root;
        systemReaderUi(true);
        LinearLayout nav=row();equal(nav,button("‹ Обычный экран",this::toggleFullReader));equal(nav,button("Закрыть",this::leave));body.addView(nav);
        addSpaced(body,button("Словарь · объяснить слово",()->glossaryDialog("",true)),6);
        status=text("",13,MUTED);body.addView(status);
        if(focus){
            pivot=new PivotView();body.addView(pivot,new LinearLayout.LayoutParams(-1,0,1));
            LinearLayout controls=row();equal(controls,button("↶ Предложение",this::rewind));play=primary("▶ Читать",this::toggle);equal(controls,play);addSpaced(body,controls,8);
            label(wpm+" слов/мин · "+ReaderProfile.name(profileId));update();
        }else{
            pageEnd=engine.pageEnd(pos,100);pageButtons();
            ScrollView scroll=new ScrollView(this);TextView p=pageText();scroll.addView(p);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            pageButtons();update();startClock();
        }
    }
    private TextView pageText(){
        ReaderProfile p=currentProfile();TextView t=text(engine.page(pos,pageEnd),font,lab?TEXT:p.foreground());t.setTypeface(Typeface.SERIF);t.setLineSpacing(dp(4),1.2f);
        t.setBackground(surface(lab||p.theme==0?PANEL:p.background(),14,true));t.setPadding(dp(14),dp(14),dp(14),dp(14));
        t.setTextIsSelectable(true);
        t.setCustomSelectionActionModeCallback(new android.view.ActionMode.Callback(){
            public boolean onCreateActionMode(android.view.ActionMode m,android.view.Menu menu){
                selectionOpen=true;stopClock();savePosition();menu.add(0,8001,0,"Объяснить");return true;
            }
            public boolean onPrepareActionMode(android.view.ActionMode m,android.view.Menu menu){return false;}
            public boolean onActionItemClicked(android.view.ActionMode m,android.view.MenuItem item){
                if(item.getItemId()!=8001)return false;
                int a=t.getSelectionStart(),b=t.getSelectionEnd();
                if(a<0||b<0||a==b)return true;
                String selected=ReadingGlossary.bounded(t.getText().subSequence(Math.min(a,b),Math.max(a,b)).toString(),200);
                glossaryOpen=true;m.finish();glossaryDialog(selected,true);return true;
            }
            public void onDestroyActionMode(android.view.ActionMode m){selectionOpen=false;resumePageClock();}
        });return t;
    }

    private void resumePageClock(){
        if(foreground&&screen.equals("reader")&&!focus&&!glossaryOpen&&!selectionOpen)startClock();
    }
    private void glossaryDialog(String initial,boolean fromReader){
        if(fromReader){
            glossaryOpen=true;
            if(playing||resting){pauses++;stopPlayback();if(play!=null)play.setText("▶ Продолжить");update();}
            stopClock();savePosition();
        }
        final String page=fromReader&&engine!=null?engine.page(Math.max(0,Math.min(pos,engine.words.size()-1)),focus?Math.min(engine.words.size(),pos+1):Math.min(engine.words.size(),pageEnd)):"";
        final JSONArray supplied=fromReader&&lab&&activePack!=null?activePack.glossary:new JSONArray();
        LinearLayout l=column();l.setPadding(dp(16),dp(4),dp(16),dp(12));
        EditText query=new EditText(this);query.setSingleLine(true);query.setHint("Слово или выражение");query.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(200)});query.setText(initial);l.addView(query);
        TextView result=text("",15,MUTED);l.addView(result);
        EditText meaning=new EditText(this);meaning.setHint("Значение / моя заметка");meaning.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1000)});meaning.setMinLines(2);l.addView(meaning);
        LinearLayout list=column();l.addView(list);
        Runnable refresh=()->{
            String q=query.getText().toString().trim();
            JSONArray saved=array(prefs.getString("reading-glossary","[]"));
            java.util.ArrayList<JSONObject> matches=ReadingGlossary.search(supplied,q);
            matches.addAll(ReadingGlossary.search(saved,q));
            list.removeAllViews();
            if(q.isEmpty()){
                result.setText(fromReader?"Введи слово с текущей страницы или выдели его в тексте.":"Сохранено слов: "+saved.length());
                if(!fromReader)for(int i=0;i<Math.min(500,saved.length());i++){
                    JSONObject word=saved.optJSONObject(i);if(word!=null)list.addView(button(word.optString("term"),()->{query.setText(word.optString("term"));meaning.setText(word.optString("definition"));}));
                }
            }else{
                result.setText(matches.isEmpty()?"Нет готового объяснения. Можно сохранить слово или спросить помощника.":"Найдено: "+matches.size()+" · нажми на статью, чтобы сохранить значение.");
                for(JSONObject word:matches)list.addView(button(word.optString("label")+" — "+word.optString("definition"),()->meaning.setText(word.optString("definition"))));
            }
        };
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int c,int f){}
            public void onTextChanged(CharSequence t,int a,int b,int c){meaning.setText("");refresh.run();}
            public void afterTextChanged(android.text.Editable e){}
        });
        l.addView(button("Сохранить в мой словарь",()->{
            try{JSONArray saved=ReadingGlossary.save(array(prefs.getString("reading-glossary","[]")),query.getText().toString(),meaning.getText().toString());
                prefs.edit().putString("reading-glossary",saved.toString()).apply();notice("Слово сохранено");refresh.run();
            }catch(JSONException e){notice(e.getMessage());}
        }));
        l.addView(button("Удалить сохранённое слово",()->{
            String key=ReadingGlossary.normalize(query.getText().toString());
            if(key.isEmpty())return;
            JSONArray saved=array(prefs.getString("reading-glossary","[]")),next=new JSONArray();
            for(int i=0;i<saved.length();i++){JSONObject word=saved.optJSONObject(i);if(word!=null&&!ReadingGlossary.normalize(word.optString("term")).equals(key))next.put(word);}
            prefs.edit().putString("reading-glossary",next.toString()).apply();refresh.run();
        }));
        l.addView(button("Спросить помощника",()->{
            String q=query.getText().toString().trim();if(q.isEmpty()){notice("Введи слово");return;}
            String prompt=ReadingGlossary.prompt(q,ReadingGlossary.context(page,q));
            new AlertDialog.Builder(this).setTitle("Передать запрос внешнему приложению?").setMessage(prompt)
                .setNegativeButton("Отмена",null).setNeutralButton("Копировать",(d,w)->{
                    android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                    if(cm!=null){cm.setPrimaryClip(android.content.ClipData.newPlainText("FOCUS",prompt));notice("Запрос скопирован");}
                }).setPositiveButton("Выбрать приложение",(d,w)->{
                    try{share(prompt);}catch(Exception e){notice("Нет приложения для передачи текста. Используй копирование.");}
                }).show();
        }));
        ScrollView scroll=new ScrollView(this);scroll.addView(l);refresh.run();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(fromReader?"Словарь · чтение на паузе":"Мой словарь").setView(scroll).setPositiveButton("Закрыть",null).create();
        dialog.setOnDismissListener(d->{glossaryOpen=false;resumePageClock();});dialog.show();
    }

    private void maintenance(){
        screen="maintenance";base("FOCUS • Сервис",true);
        addSpaced(body,modeCard("⚙","Профили чтения","Ритм, цвета, шрифты и перерывы",this::profileMenu),6);
        title("Резервная копия");
        label("Копия содержит книги, заметки, позицию, настройки, историю и личный словарь. JSON не зашифрован. Храни файл в безопасном месте.");
        body.addView(button("Экспорт резервной копии",()->backupPicker(true)));
        body.addView(button("Восстановить из копии",()->backupPicker(false)));
        title("Диагностика");
        label("Журнал хранится только на устройстве. В него не включаются тексты, названия книг, заметки и сообщения исключений.");
        body.addView(button("Просмотреть журнал",this::diagnostics));
        body.addView(button("‹ Библиотека",()->{if(!maintenanceBusy)home();}));
    }
    private void diagnostics(){
        screen="diagnostics";base("Диагностика",true);
        String report=FocusApplication.report(this);
        body.addView(text(report,13,TEXT));
        body.addView(button("Поделиться журналом",()->share(report)));
        body.addView(button("Очистить журнал",()->{FocusApplication.clear(this);diagnostics();}));
        body.addView(button("‹ Назад",this::maintenance));
    }
    private void backupPicker(boolean export){
        if(maintenanceBusy)return;
        try{
            Intent i=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(export?"application/json":"*/*");
            if(export)i.putExtra(Intent.EXTRA_TITLE,"FOCUS-backup-"+new java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.ROOT).format(new java.util.Date())+".json");
            startActivityForResult(i,export?BACKUP_OUT:BACKUP_IN);
        }catch(Exception e){importError("Не удалось открыть выбор файла",e);}
    }
    private void setMaintenanceBusy(boolean busy){
        maintenanceBusy=busy;
        if(screen.equals("maintenance"))
            for(int i=0;i<body.getChildCount();i++)if(body.getChildAt(i) instanceof Button)body.getChildAt(i).setEnabled(!busy);
    }
    private void backupFailed(String operation,Throwable e){
        runOnUiThread(()->{
            setMaintenanceBusy(false);FocusApplication.record(this,operation,e);
            if(!isFinishing()&&!isDestroyed())
                new AlertDialog.Builder(this).setTitle("Операция не выполнена")
                    .setMessage("Проверь формат файла, доступное место и разрешение на запись. "+e.getClass().getSimpleName())
                    .setPositiveButton("Закрыть",null).show();
        });
    }
    private void exportBackup(Uri uri){
        if(maintenanceBusy)return;
        setMaintenanceBusy(true);
        final String snapshot=books.toString(), hist=history.toString();
        final java.util.Map<String,?> state=prefs.getAll();
        final int savedWpm=profile.speed,savedFont=profile.pageFont;final boolean savedRest=profile.rests;
        new Thread(()->{
            try{
                JSONArray list=new JSONArray(snapshot), outBooks=new JSONArray();
                long total=0;
                for(int i=0;i<list.length();i++){
                    JSONObject b=list.getJSONObject(i);
                    try(FileInputStream in=new FileInputStream(file(b))){
                        byte[] bytes=BackupCodec.read(in,BackupCodec.MAX_TEXT);total+=bytes.length;
                        if(total>BackupCodec.MAX_BYTES)throw new IOException("Слишком большая библиотека.");
                        b.put("text",decode(bytes));
                    }
                    Object notes=state.get("notes:"+b.optString("id"));
                    b.put("notes",notes instanceof String?notes:"");outBooks.put(b);
                }
                JSONObject backup=new JSONObject().put("format",BackupCodec.FORMAT).put("version",1)
                    .put("books",outBooks).put("history",new JSONArray(hist)).put("wpm",savedWpm)
                    .put("font",savedFont).put("rest",savedRest).put("lastLab",state.get("lastLab") instanceof String?state.get("lastLab"):"");
                Object glossary=state.get("reading-glossary");
                backup.put("readingGlossary",ReadingGlossary.validateSaved(new JSONArray(glossary instanceof String?(String)glossary:"[]")));
                JSONObject profiles=new JSONObject();
                for(String id:ReaderProfile.IDS){Object v=state.get("profile:"+id);if(v instanceof String)profiles.put(id,new ReaderProfile(new JSONObject((String)v)).json());}
                backup.put("readerProfiles",profiles).put("readerProfile",state.get("reader-profile") instanceof String?state.get("reader-profile"):"classic");
                byte[] bytes=backup.toString().getBytes(StandardCharsets.UTF_8);
                if(bytes.length>BackupCodec.MAX_BYTES)throw new IOException("Слишком большая копия.");
                try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException("Файл недоступен.");
                    out.write(bytes);out.flush();
                }
                runOnUiThread(()->{setMaintenanceBusy(false);if(!isDestroyed())notice("Резервная копия сохранена");});
            }catch(Exception e){backupFailed("backup-export",e);}
            catch(OutOfMemoryError e){backupFailed("backup-export-memory",e);}
        },"focus-backup").start();
    }
    private void confirmRestore(Uri uri){
        if(maintenanceBusy)return;
        new AlertDialog.Builder(this).setTitle("Восстановить библиотеку?")
            .setMessage("Книги, заметки, настройки, статистика и (если есть в копии) личный словарь будут заменены содержимым копии. Сначала сохрани текущие данные, если они нужны.")
            .setNegativeButton("Отмена",null).setPositiveButton("Восстановить",(d,w)->restoreBackup(uri)).show();
    }
    private void restoreBackup(Uri uri){
        setMaintenanceBusy(true);
        new Thread(()->{
            java.util.ArrayList<File> staged=new java.util.ArrayList<>();
            try{
                JSONObject input;
                try(InputStream in=getContentResolver().openInputStream(uri)){input=BackupCodec.parse(BackupCodec.read(in,BackupCodec.MAX_BYTES));}
                JSONArray list=input.getJSONArray("books");
                java.util.HashMap<String,String> notes=new java.util.HashMap<>();
                for(int i=0;i<list.length();i++){
                    JSONObject b=list.getJSONObject(i);
                    File target=file(b);staged.add(target);
                    try(FileOutputStream out=new FileOutputStream(target)){
                        out.write(b.getString("text").getBytes(StandardCharsets.UTF_8));out.getFD().sync();
                    }
                    notes.put("notes:"+b.getString("id"),b.getString("notes"));
                    b.remove("text");b.remove("notes");
                }
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()){for(File f:staged)f.delete();return;}
                    JSONArray old=books;
                    SharedPreferences.Editor ed=prefs.edit();
                    for(String key:prefs.getAll().keySet())if(key.startsWith("notes:"))ed.remove(key);
                    for(java.util.Map.Entry<String,String> e:notes.entrySet())ed.putString(e.getKey(),e.getValue());
                    ed.putString("books",list.toString()).putString("history",input.optJSONArray("history").toString())
                        .putInt("wpm",input.optInt("wpm",350)).putInt("font",input.optInt("font",19))
                        .putBoolean("rest",input.optBoolean("rest",true)).putString("lastLab",input.optString("lastLab",""))
                        .remove("pendingSession");
                    if(input.has("readingGlossary"))ed.putString("reading-glossary",input.optJSONArray("readingGlossary").toString());
                    JSONObject restoredProfiles=input.optJSONObject("readerProfiles");
                    if(restoredProfiles!=null){
                        for(String id:ReaderProfile.IDS){JSONObject v=restoredProfiles.optJSONObject(id);if(v!=null)ed.putString("profile:"+id,new ReaderProfile(v).json().toString());else ed.remove("profile:"+id);}
                        String id=input.optString("readerProfile","classic");ed.putString("reader-profile",ReaderProfile.validId(id)?id:"classic");
                    }else{for(String id:ReaderProfile.IDS)ed.remove("profile:"+id);ed.putString("reader-profile","classic");}
                    if(!ed.commit()){
                        setMaintenanceBusy(false);notice("Ошибка записи настроек. Старые файлы сохранены.");return;
                    }
                    books=list;history=input.optJSONArray("history");
                    wpm=input.optInt("wpm",350);font=input.optInt("font",19);autoRest=input.optBoolean("rest",true);
                    for(int i=0;i<old.length();i++){JSONObject b=old.optJSONObject(i);if(b!=null)file(b).delete();}
                    initializeProfiles();loadProfile();setMaintenanceBusy(false);home();notice("Резервная копия восстановлена");
                });
            }catch(Exception e){for(File f:staged)f.delete();backupFailed("backup-restore",e);}
            catch(OutOfMemoryError e){for(File f:staged)f.delete();backupFailed("backup-restore-memory",e);}
        },"focus-restore").start();
    }

    private void stats(){
        screen="stats";base("Статистика",true);
        long words=0,time=0,wall=0;for(int i=0;i<history.length();i++){JSONObject x=history.optJSONObject(i);words+=x.optInt("words");time+=x.optLong("active");wall+=x.optLong("wall");}
        title("Твоё чтение");
        LinearLayout metrics=row();
        equal(metrics,metricCard(String.valueOf(words),"Слов прочитано"));
        equal(metrics,metricCard(String.valueOf(time==0?0:Math.round(words*60000.0/time)),"Слов/мин · активно"));
        addSpaced(body,metrics,6);
        LinearLayout times=row();equal(times,metricCard(format(time),"Активное время"));equal(times,metricCard(String.valueOf(history.length()),"Сеансов"));
        addSpaced(body,times,8);label("Полное время: "+format(wall));
        title("История чтения");
        label("Счётчик учитывает продвижение по тексту, а не повторные показы слов.");
        for(int i=history.length()-1;i>=Math.max(0,history.length()-20);i--){
            JSONObject x=history.optJSONObject(i);body.addView(text(x.optString("title")+" · "+x.optString("mode")+"\n"+x.optInt("words")+" слов · "+format(x.optLong("active"))+" · паузы "+x.optInt("pauses")+" · отдых "+x.optInt("rests"),14,TEXT));
        }
        if(prefs.contains("lastLab")){title("Последний Reading Lab");label(prefs.getString("lastLab",""));}
        body.addView(button("Экспорт статистики JSON",()->share(history.toString())));
        body.addView(button("‹ Библиотека",this::home));
    }
    private View metricCard(String value,String caption){
        LinearLayout c=card();TextView n=text(value,24,TEXT);n.setTypeface(Typeface.DEFAULT_BOLD);c.addView(n);
        c.addView(text(caption,12,MUTED));return c;
    }
    private String format(long ms){long s=ms/1000;return String.format(java.util.Locale.ROOT,"%02d:%02d",s/60,s%60);}
    private void share(String value){
        Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,value);startActivity(Intent.createChooser(i,"Экспорт FOCUS"));
    }

    private LabPackage activePack;
    private String packKey;
    private JSONArray packAnswers;
    private JSONObject packReading;
    private int packIndex;
    private boolean labSpeedChanged;
    private String packAttemptId;
    private long packStartedAt;
    private String pendingResult="";
    private File packageDir(){
        File dir=new File(getFilesDir(),"lab-packages");dir.mkdirs();return dir;
    }
    private void pickLabPackage(){
        try{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivityForResult(i,LAB_IN);
        }catch(Exception e){importError("Не удалось открыть выбор задания",e);}
    }
    private interface LabSource { byte[] read() throws Exception; }
    private void importLabPackage(Uri uri){
        importLabSource(()->{try(InputStream in=getContentResolver().openInputStream(uri)){return BackupCodec.read(in,LabPackage.MAX_BYTES);}});
    }
    private void pasteLabPackage(){
        if(maintenanceBusy){notice("Заверши текущую операцию");return;}
        EditText input=new EditText(this);
        input.setHint("Вставь JSON задания из ATLAS");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setMinLines(4);input.setMaxLines(8);
        new AlertDialog.Builder(this).setTitle("Вставить задание JSON").setView(input)
            .setNegativeButton("Отмена",null).setPositiveButton("Импортировать",(d,w)->{
                String value=input.getText().toString();
                if(value.trim().isEmpty()){notice("Нет текста задания");return;}
                importLabSource(()->value.getBytes(StandardCharsets.UTF_8));
            }).show();
    }
    private void importLabSource(LabSource source){
        if(maintenanceBusy)return;maintenanceBusy=true;
        new Thread(()->{
            File target=null;
            try{
                byte[] bytes=source.read();
                if(bytes.length>LabPackage.MAX_BYTES)throw new IOException("Слишком большой JSON");
                LabPackage pack=new LabPackage(new JSONObject(decode(bytes)));
                String key=UUID.randomUUID().toString();
                target=new File(packageDir(),key+".json");
                try(FileOutputStream out=new FileOutputStream(target)){out.write(pack.data.toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();}
                final String savedKey=key;
                runOnUiThread(()->{
                    maintenanceBusy=false;if(isDestroyed()||isFinishing())return;
                    notice("Задание добавлено");showPack(pack,savedKey);
                });
            }catch(Exception e){
                if(target!=null)target.delete();
                runOnUiThread(()->{maintenanceBusy=false;importError("Не удалось импортировать задание Reading Lab",e);});
            }
        },"focus-lab-import").start();
    }
    private LabPackage loadPack(File file)throws Exception{
        try(FileInputStream in=new FileInputStream(file)){
            return new LabPackage(new JSONObject(decode(BackupCodec.read(in,LabPackage.MAX_BYTES))));
        }
    }
    private void listPacks(){
        File[] files=packageDir().listFiles((dir,name)->name.endsWith(".json"));
        if(files==null||files.length==0){label("Импортируй подготовленный JSON, чтобы пройти своё задание.");return;}
        java.util.Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        for(File f:files){
            try{
                LabPackage p=loadPack(f);if(p.data.has("parentResultId"))continue;String key=f.getName().substring(0,f.getName().length()-5);
                addSpaced(body,modeCard("◉",p.title,p.questions.length()+" вопросов · "+(p.text.trim().isEmpty()?"опрос":p.mode),()->showPack(p,key)),8);
            }catch(Exception e){FocusApplication.record(this,"lab-load",e);}
        }
    }
    private void showPack(LabPackage pack,String key){
        activePack=pack;packKey=key;screen="packcover";base("Reading Lab",true);
        if(pack.data.has("parentResultId")){
            JSONObject done=completedDelayed(pack.data.optString("parentResultId"));
            if(done!=null){showPackResult(done.toString());return;}
            if(!ReadingCoach.isDue(pack,System.currentTimeMillis())){
                title(pack.title);label("Доступно после "+dueLabel(pack));addSpaced(body,button("‹ Отложенные проверки",this::delayedMenu),8);return;
            }
        }
        LinearLayout c=card();TextView tag=text("READING LAB / "+pack.id,12,MUTED);tag.setLetterSpacing(.08f);c.addView(tag);
        TextView heading=text(pack.title,27,TEXT);heading.setTypeface(Typeface.SERIF);c.addView(heading);
        c.addView(text(pack.questions.length()+" вопросов · "+(pack.text.trim().isEmpty()?"без этапа чтения":new ReadingEngine(pack.text).words.size()+" слов"),14,MUTED));
        if(!pack.text.trim().isEmpty())c.addView(text(pack.mode+(pack.mode.equals("Focus")?" · "+pack.wpm+" слов/мин · "+(pack.breaks?"с перерывами":"без перерывов"):" · свободный темп"),14,MUTED));
        addSpaced(body,c,8);
        String draft=prefs.getString("lab-draft:"+key,null);
        if(draft!=null)addSpaced(body,primary("Продолжить испытание",()->resumePack(draft)),12);
        addSpaced(body,button(draft==null?"Начать задание":"Начать заново",()->{
            if(draft==null)startPack();
            else new AlertDialog.Builder(this).setTitle("Начать заново?").setMessage("Незавершённые ответы будут заменены.")
                .setNegativeButton("Отмена",null).setPositiveButton("Начать",(d,w)->startPack()).show();
        }),10);
        addSpaced(body,button("‹ Reading Lab",this::labMenu),10);
    }
    private void startPack(){
        if(!ReadingCoach.isDue(activePack,System.currentTimeMillis())){notice("Проверка ещё недоступна");return;}
        packAnswers=new JSONArray();packReading=new JSONObject();packIndex=0;labSpeedChanged=false;packAttemptId=UUID.randomUUID().toString();packStartedAt=System.currentTimeMillis();
        SharedPreferences.Editor reset=prefs.edit().remove("lab-draft:"+packKey);
        for(int i=0;i<activePack.questions.length();i++)reset.remove("lab-input:"+packKey+":"+i).remove("lab-choice:"+packKey+":"+i).remove("lab-cert:"+packKey+":"+i).remove("lab-partial:"+packKey+":"+i);
        reset.apply();
        if(activePack.text.trim().isEmpty()){savePackDraft();packQuestion();return;}
        engine=new ReadingEngine(activePack.text);
        if(engine.words.isEmpty()){notice("В тексте нет слов");return;}
        book=null;lab=true;focus=activePack.mode.equals("Focus");mode=activePack.mode;pos=0;
        wpm=activePack.wpm;font=19;autoRest=activePack.breaks;fullReader=false;startSession();reader();
    }
    private void finishPackReading(){
        packReading=sessionSnapshot();put(packReading,"initialWpm",activePack.wpm);put(packReading,"finalWpm",wpm);put(packReading,"speedChanged",labSpeedChanged);
        put(packReading,"totalWords",engine.words.size());put(packReading,"actualWpm",activeMs==0?0:Math.round(engine.words.size()*60000.0/activeMs));
        put(packReading,"withBreaksWpm",Math.round(engine.words.size()*60000.0/Math.max(1,now()-wallStart)));
        packAnswers=new JSONArray();packIndex=0;savePackDraft();packQuestion();
    }
    private void savePackDraft(){
        try{
            JSONObject draft=new JSONObject().put("phase","questions").put("attemptId",packAttemptId).put("startedAt",packStartedAt).put("answers",packAnswers).put("reading",packReading).put("index",packIndex);
            prefs.edit().putString("lab-draft:"+packKey,draft.toString()).apply();
        }catch(JSONException e){FocusApplication.record(this,"lab-draft",e);}
    }
    private void resumePack(String value){
        if(!ReadingCoach.isDue(activePack,System.currentTimeMillis())){notice("Проверка ещё недоступна");return;}
        try{
            JSONObject draft=new JSONObject(value);
            packAttemptId=draft.optString("attemptId",UUID.nameUUIDFromBytes((packKey+value).getBytes(StandardCharsets.UTF_8)).toString());
            packStartedAt=draft.optLong("startedAt",System.currentTimeMillis());
            if("reading".equals(draft.optString("phase"))){resumePackReading(draft);return;}
            packAnswers=draft.getJSONArray("answers");packReading=draft.getJSONObject("reading");
            packIndex=draft.getInt("index");
            if(packIndex<0||packIndex>activePack.questions.length()||packAnswers.length()!=packIndex)throw new JSONException("Некорректный черновик");
            if(packIndex==activePack.questions.length())finishPack();else packQuestion();
        }catch(Exception e){importError("Не удалось восстановить ответы",e);}
    }
    private void packQuestion(){
        screen="packquiz";base("Reading Lab",true);
        JSONObject q=activePack.questions.optJSONObject(packIndex);
        String type=q.optString("type"),draftKey="lab-input:"+packKey+":"+packIndex;
        label("Вопрос "+(packIndex+1)+" / "+activePack.questions.length()+" · "+(type.equals("open")?"Свободное воспоминание":type.equals("survey")?"Ощущения / проверка":"Память и понимание"));
        ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(activePack.questions.length());progress.setProgress(packIndex+1);body.addView(progress);
        title(q.optString("prompt"));
        if(type.equals("open")){
            EditText input=new EditText(this);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);input.setTextColor(TEXT);input.setHintTextColor(MUTED);
            input.setHint("Ответ своими словами…");input.setMinLines(5);input.setGravity(Gravity.TOP|Gravity.START);
            input.setPadding(dp(12),dp(12),dp(12),dp(12));input.setBackground(surface(PANEL,12,true));
            input.setText(prefs.getString(draftKey,""));body.addView(input);
            input.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int st,int count,int after){}
                public void onTextChanged(CharSequence s,int st,int before,int count){prefs.edit().putString(draftKey,s.toString()).apply();}
                public void afterTextChanged(android.text.Editable e){}
            });
            label("Для диктовки нажми микрофон на клавиатуре. Можно исправить распознанный текст перед отправкой.");
            CheckBox partial=new CheckBox(this);partial.setText("Помню частично");partial.setTextColor(TEXT);partial.setChecked(prefs.getBoolean("lab-partial:"+packKey+":"+packIndex,false));partial.setOnCheckedChangeListener((b,v)->prefs.edit().putBoolean("lab-partial:"+packKey+":"+packIndex,v).apply());body.addView(partial);
            addSpaced(body,primary("Далее",()->{
                String value=input.getText().toString().trim();if(value.isEmpty()){notice("Введи ответ или выбери «Не помню»");return;}
                JSONObject answer=new JSONObject();put(answer,"answer",value);put(answer,"recall",partial.isChecked()?"partial":"reported");
                hideKeyboard(input);submitPack(answer,draftKey);
            }),10);
            addSpaced(body,button("Не помню / не могу сформулировать",()->{
                JSONObject answer=new JSONObject();put(answer,"answer","");put(answer,"recall","unknown");hideKeyboard(input);submitPack(answer,draftKey);
            }),8);
        }else{
            JSONArray options=q.optJSONArray("options");int n=options.length();boolean scored=type.equals("choice");
            String[] labels=new String[n+(scored?1:0)];for(int i=0;i<n;i++)labels[i]=options.optString(i);
            if(scored)labels[n]="Не помню / не уловила";
            RadioGroup choicesView=radio(labels);body.addView(choicesView);
            String choiceKey="lab-choice:"+packKey+":"+packIndex,certKey="lab-cert:"+packKey+":"+packIndex;
            TextView confidenceTitle=text("Откуда ты знаешь ответ?",16,TEXT);
            RadioGroup conf=radio(new String[]{"Точно помню","Скорее помню, но сомневаюсь","Выбрала по логике","Просто угадала"});
            if(scored){
                body.addView(confidenceTitle);body.addView(conf);confidenceTitle.setVisibility(View.GONE);conf.setVisibility(View.GONE);
                choicesView.setOnCheckedChangeListener((g,id)->{
                    boolean visible=selected(choicesView)>=0&&selected(choicesView)<n;conf.clearCheck();prefs.edit().putInt(choiceKey,selected(choicesView)).remove(certKey).apply();
                    confidenceTitle.setVisibility(visible?View.VISIBLE:View.GONE);conf.setVisibility(visible?View.VISIBLE:View.GONE);
                });
            }else choicesView.setOnCheckedChangeListener((g,id)->prefs.edit().putInt(choiceKey,selected(choicesView)).apply());
            int oldChoice=prefs.getInt(choiceKey,-1),oldCert=prefs.getInt(certKey,-1);
            if(oldChoice>=0&&oldChoice<labels.length)choicesView.check(choicesView.getChildAt(oldChoice).getId());
            if(scored&&oldChoice>=0&&oldChoice<n&&oldCert>=0&&oldCert<4){conf.check(conf.getChildAt(oldCert).getId());prefs.edit().putInt(certKey,oldCert).apply();}
            conf.setOnCheckedChangeListener((g,id)->prefs.edit().putInt(certKey,selected(conf)).apply());
            addSpaced(body,primary("Далее",()->{
                int a=selected(choicesView),certainty=selected(conf);
                if(a<0||(scored&&a<n&&certainty<0)){notice("Выбери вариант"+(scored?" и уверенность или «Не помню»":""));return;}
                JSONObject answer=new JSONObject();put(answer,"selected",scored&&a==n?-1:a);if(scored)put(answer,"confidence",a==n?-1:certainty);
                submitPack(answer,draftKey);
            }),10);
        }
        addSpaced(body,button("Сохранить и выйти",this::labMenu),10);
    }
    private void hideKeyboard(View input){
        android.view.inputmethod.InputMethodManager manager=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        if(manager!=null)manager.hideSoftInputFromWindow(input.getWindowToken(),0);
    }
    private void submitPack(JSONObject answer,String draftKey){
        if(!screen.equals("packquiz")||!draftKey.equals("lab-input:"+packKey+":"+packIndex))return;
        int old=packIndex;packAnswers.put(answer);packIndex++;savePackDraft();prefs.edit().remove(draftKey).remove("lab-choice:"+packKey+":"+old).remove("lab-cert:"+packKey+":"+old).remove("lab-partial:"+packKey+":"+old).apply();
        if(packIndex==activePack.questions.length())finishPack();else packQuestion();
    }
    private void finishPack(){
        try{
            JSONObject result=activePack.summarize(packAnswers).put("reading",packReading).put("completedAt",System.currentTimeMillis()).put("startedAt",packStartedAt).put("resultId",packAttemptId).put("source","android").put("packageKey",packKey);
            result.put("genre",activePack.data.optString("genre","other"));
            if(activePack.data.has("parentResultId"))result.put("parentResultId",activePack.data.getString("parentResultId")).put("dueAt",activePack.data.getLong("dueAt"));
            result.put("confidenceLabels",new JSONArray(java.util.Arrays.asList("Точно помню","Сомневаюсь","По логике","Угадала")));
            JSONArray rows=labHistory();
            for(int i=0;i<rows.length();i++){JSONObject previous=rows.getJSONObject(i);if(packAttemptId.equals(previous.optString("resultId"))){try{scheduleDelayed(activePack,previous);}catch(Exception e){FocusApplication.record(this,"delay-create",e);notice("Отложенная проверка не создана");}prefs.edit().remove("lab-draft:"+packKey).commit();RecallReminderReceiver.refresh(this);showPackResult(previous.toString(2));return;}}
            String output=result.toString(2);
            JSONArray merged=LabArchive.merge(rows,new JSONArray().put(result));
            if(!prefs.edit().putString("lab-history",merged.toString()).putString("lastPackResult",output).remove("lab-draft:"+packKey).commit())throw new JSONException("Не удалось сохранить результат");
            try{scheduleDelayed(activePack,result);}catch(Exception e){FocusApplication.record(this,"delay-create",e);notice("Отложенная проверка не создана. Можно повторить из отчёта.");}
            RecallReminderReceiver.refresh(this);showPackResult(output);
        }catch(JSONException e){importError("Не удалось сформировать отчёт",e);}
    }
    private void showPackResult(String output){showPackResult(output,false);}
    private void showPackResult(String output,boolean reveal){
        screen="packresult";base("Reading Lab",true);pendingResult=output;
        try{
            JSONObject result=LabArchive.normalize(new JSONObject(output)),score=result.getJSONObject("score");
            title(result.getString("title"));LinearLayout summary=card();
            if(result.has("parentResultId")){
                label("Отложенная проверка · результаты отдельно от исходного чтения.");
                long due=result.optLong("dueAt",0),completed=result.optLong("completedAt",0);
                if(due>0&&completed>=due)label("После исходного испытания: "+Math.round((completed-due+ReadingCoach.DAY)/3600000.0)+" ч");
            }
            int total=score.optInt("total");summary.addView(text(total==0?"Опрос завершён":score.optInt("correct")+"/"+total,32,TEXT));
            if(total>0){
                summary.addView(text("Без заявленного угадывания: "+(score.has("withoutGuess")?score.optInt("withoutGuess")+"/"+total:"нет данных"),16,TEXT));
                summary.addView(text("Память: "+(score.has("memoryTotal")?score.optInt("memoryCorrect")+"/"+score.optInt("memoryTotal"):"—")+" · Понимание: "+(score.has("understandingTotal")?score.optInt("understandingCorrect")+"/"+score.optInt("understandingTotal"):"—"),14,MUTED));
                summary.addView(text("Не помню: "+score.optString("unknown","—")+" · Угадывание: "+score.optString("guessed","—")+" · Ошибок: "+score.optString("wrong","—"),14,MUTED));
            }
            JSONObject reading=result.optJSONObject("reading");
            if(reading!=null&&reading.has("actualWpm"))summary.addView(text("Темп: "+reading.optInt("actualWpm")+" слов/мин · с отдыхом: "+reading.optString("withBreaksWpm","—"),14,MUTED));
            if(score.has("openPoints"))summary.addView(text("Свободное воспроизведение (ручная оценка): "+score.optInt("openPoints")+"/"+score.optInt("openMax"),14,MUTED));
            addSpaced(body,summary,8);
            if(!result.has("parentResultId")){
                JSONObject rating=ReadingCoach.meta(coachMeta(),result);
                label("Жанр: "+ReadingCoach.label(ReadingCoach.genreOf(coachMeta(),result))+" · комфорт: "+rating.optString("comfort","—")+" · усталость: "+rating.optString("fatigue","—"));
                addSpaced(body,button("Указать жанр, комфорт и усталость",()->rateTrial(result)),8);
                String key=result.optString("packageKey");
                if(!key.isEmpty())addSpaced(body,button("Отложенная проверка",()->{
                    try{UUID.fromString(key);scheduleDelayed(loadPack(new File(packageDir(),key+".json")),result);RecallReminderReceiver.refresh(this);delayedMenu();}
                    catch(Exception e){importError("Не удалось создать проверку",e);}
                }),8);
            }
            if(result.has("notes"))label(result.optString("notes"));
            label("Свободные ответы не оцениваются автоматически.");
            JSONArray a=result.getJSONArray("answers");
            if(a.length()==0)label("Импортирована сводка; подробные ответы отсутствуют.");
            boolean pendingDelay=!result.has("parentResultId")&&!result.optString("packageKey").isEmpty()&&completedDelayed(result.optString("resultId"))==null
                &&new File(packageDir(),ReadingCoach.delayedKey(result.getString("resultId"))+".json").isFile();
            if(a.length()>0&&pendingDelay&&!reveal){
                label("Подробные ответы скрыты до повторной проверки памяти. Экспорт JSON также содержит ключи; не просматривай его до теста.");
                addSpaced(body,button("Показать ответы сейчас",()->new AlertDialog.Builder(this).setTitle("Открыть ответы?")
                    .setMessage("Это может изменить результат отложенной проверки.").setNegativeButton("Отмена",null)
                    .setPositiveButton("Показать",(d,w)->showPackResult(output,true)).show()),8);
            }
            if(!pendingDelay||reveal)for(int i=0;i<a.length();i++){
                JSONObject q=a.getJSONObject(i);LinearLayout item=card();item.addView(text(q.optString("prompt"),15,TEXT));
                item.addView(text(q.optString("recall").equals("unknown")?"Не помню":q.optString("answer",""),14,MUTED));
                if(q.optString("type").equals("choice"))item.addView(text("Правильный ответ: "+q.optString("correctAnswer"),13,MUTED));
                addSpaced(body,item,8);
            }
        }catch(JSONException e){label("Отчёт сохранён. Можно экспортировать JSON.");}
        addSpaced(body,primary("Сохранить отчёт JSON",this::pickResult),12);
        addSpaced(body,button("Поделиться отчётом",()->share(output)),8);
        addSpaced(body,button("Копировать отчёт",()->{
            android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(cb!=null){cb.setPrimaryClip(android.content.ClipData.newPlainText("FOCUS result",output));notice("Отчёт скопирован");}
        }),8);
        addSpaced(body,button("‹ Reading Lab",this::labMenu),8);
    }
    private void pickResult(){
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");i.putExtra(Intent.EXTRA_TITLE,"FOCUS-result.json");startActivityForResult(i,LAB_OUT);
    }
    private void exportPackResult(Uri uri){
        String value=pendingResult.isEmpty()?prefs.getString("lastPackResult",""):pendingResult;
        try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
            if(out==null||value.isEmpty())throw new IOException("Отчёт недоступен");
            out.write(value.getBytes(StandardCharsets.UTF_8));notice("Отчёт сохранён");
        }catch(Exception e){importError("Не удалось сохранить отчёт",e);}
    }


    private JSONObject readingDraft(){
        JSONObject d=sessionSnapshot();
        put(d,"phase","reading");put(d,"attemptId",packAttemptId);put(d,"startedAt",packStartedAt);
        put(d,"position",pos);put(d,"maxPosition",maxPos);put(d,"wpm",wpm);put(d,"font",font);put(d,"speedChanged",labSpeedChanged);put(d,"autoRest",autoRest);put(d,"breakAt",breakAt);
        return d;
    }
    private void resumePackReading(JSONObject d)throws JSONException{
        engine=new ReadingEngine(activePack.text);
        if(engine.words.isEmpty())throw new JSONException("Нет текста");
        int size=engine.words.size();
        pos=Math.max(0,Math.min(size,d.optInt("position")));
        book=null;lab=true;fullReader=false;font=ReaderProfile.clamp(d.optInt("font",19),15,28);focus=activePack.mode.equals("Focus");mode=activePack.mode;
        labSpeedChanged=d.optBoolean("speedChanged",false);wpm=Math.max(200,Math.min(550,d.optInt("wpm",activePack.wpm)));autoRest=d.optBoolean("autoRest",activePack.breaks);
        activeMs=Math.max(0,d.optLong("active"));clockOn=false;wallStart=now()-Math.max(activeMs,d.optLong("wall"));
        sessionFrom=0;maxPos=Math.max(pos,Math.min(size,d.optInt("maxPosition",pos)));
        breakAt=Math.max(0,d.optLong("breakAt",activeMs+120000));pauses=Math.max(0,d.optInt("pauses"));
        replays=Math.max(0,d.optInt("rewinds"));rests=Math.max(0,d.optInt("rests"));
        sessionMode=mode;pageStack.clear();playing=false;resting=false;sessionOpen=true;
        if(pos>=size){complete();return;}savePosition();reader();
    }
    private JSONArray labHistory(){return array(prefs.getString("lab-history","[]"));}
    private void migrateLabHistory(){
        if(prefs.getBoolean("lab-history-migrated",false))return;
        String old=prefs.getString("lastPackResult","");
        try{
            JSONArray rows=labHistory();
            if(!old.isEmpty())rows=LabArchive.merge(rows,new JSONArray().put(new JSONObject(old)));
            prefs.edit().putString("lab-history",rows.toString()).putBoolean("lab-history-migrated",true).commit();
        }catch(Exception e){FocusApplication.record(this,"lab-migration",e);}
    }
    private void labHistoryScreen(){
        screen="labhistory";base("Reading Lab",true);title("История исследований");
        JSONArray rows=labHistory();
        if(rows.length()==0)label("Пока нет сохранённых результатов. Импортируй предыдущие тесты или пройди новое задание.");
        try{
            JSONObject all=LabArchive.aggregate(rows,"all");
            LinearLayout a=row();equal(a,metricCard(""+all.optInt("runs"),"Испытаний"));equal(a,metricCard(""+all.optInt("actualWpm"),"Слов/мин · активно"));addSpaced(body,a,8);
            LinearLayout b=row();equal(b,metricCard(""+all.optLong("words"),"Слов с замером"));equal(b,metricCard(format(all.optLong("active")),"Активное время"));addSpaced(body,b,8);
            title("Сравнение режимов");
            for(String m:new String[]{"Immersion","Focus","RSVP"}){
                JSONObject x=LabArchive.aggregate(rows,m);if(x.optInt("runs")==0)continue;
                LinearLayout c=card();c.addView(text(m+" · "+x.optInt("runs")+" испыт.",18,TEXT));
                c.addView(text("Темп с отдыхом: "+(x.optInt("withBreaksWpm")==0?"—":x.optInt("withBreaksWpm")+" слов/мин"),14,MUTED));
                scoreBar(c,"Закрытые вопросы",x.optInt("correct"),x.optInt("total"));
                scoreBar(c,"Без заявленного угадывания",x.optInt("knownCorrect"),x.optInt("knownTotal"));
                scoreBar(c,"Память",x.optInt("memoryCorrect"),x.optInt("memoryTotal"));
                scoreBar(c,"Понимание",x.optInt("understandingCorrect"),x.optInt("understandingTotal"));addSpaced(body,c,10);
            }
            label("Разные тексты и методики не являются контролируемым сравнением. Отсутствующие показатели не считаются нулями. Средний темп взвешен по времени, ответы — по числу вопросов.");
            title("Все результаты");
            java.util.ArrayList<JSONObject> sorted=new java.util.ArrayList<>();
            for(int i=0;i<rows.length();i++)sorted.add(rows.getJSONObject(i));
            sorted.sort((a1,b1)->Long.compare(b1.optLong("completedAt"),a1.optLong("completedAt")));
            for(JSONObject r:sorted){
                JSONObject score=r.getJSONObject("score"),read=r.getJSONObject("reading");
                String desc=(r.has("parentResultId")?"Отложенная память":read.optString("mode","Опрос"))+" · "+(score.optInt("total")==0?"Без оценки":score.optInt("correct")+"/"+score.optInt("total"))+" · "+r.optString("taskId");
                addSpaced(body,modeCard("◉",r.optString("title"),desc,()->showPackResult(r.toString())),8);
            }
        }catch(Exception e){FocusApplication.record(this,"lab-history",e);label("Не удалось построить аналитику.");}
        addSpaced(body,primary("Импорт истории JSON",()->labFilePicker(LAB_HISTORY_IN)),12);
        addSpaced(body,button("‹ Reading Lab",this::labMenu),8);
    }
    private void scoreBar(LinearLayout c,String name,int right,int total){
        c.addView(text(name+" · "+(total==0?"—":right+"/"+total+" ("+Math.round(100.0*right/total)+"%)"),13,MUTED));
        if(total>0){
            ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);p.setMax(total);p.setProgress(right);
            p.setProgressTintList(android.content.res.ColorStateList.valueOf(RED));c.addView(p,new LinearLayout.LayoutParams(-1,dp(5)));
        }
    }
    private void labFilePicker(int request){
        try{
            boolean out=request==LAB_BACKUP_OUT;
            Intent i=new Intent(out?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(out?"application/json":"*/*");
            if(out)i.putExtra(Intent.EXTRA_TITLE,"FOCUS-Lab-backup.json");startActivityForResult(i,request);
        }catch(Exception e){importError("Не удалось открыть файл",e);}
    }
    private JSONObject readLabJson(Uri uri)throws Exception{
        try(InputStream in=getContentResolver().openInputStream(uri)){return new JSONObject(decode(BackupCodec.read(in,LabArchive.LIMIT)));}
    }
    private void importHistory(Uri uri){
        try{
            JSONArray rows=LabArchive.merge(labHistory(),LabArchive.incoming(readLabJson(uri)));
            if(!prefs.edit().putString("lab-history",rows.toString()).commit())throw new IOException("Не удалось сохранить");
            RecallReminderReceiver.refresh(this);labHistoryScreen();notice("История импортирована без повторного добавления одинаковых ID");
        }catch(Exception e){importError("Не удалось импортировать историю",e);}
    }
    private void labBackupScreen(){
        screen="labbackup";base("Reading Lab",true);title("Резервная копия исследований");
        label("Задания, черновики чтения и ответов, архив результатов. JSON содержит личные ответы и не зашифрован. Храни его приватно.");
        label("Восстановление объединяет результаты и задания. При конфликте черновиков импорт отменяется.");
        addSpaced(body,primary("Сохранить копию JSON",()->labFilePicker(LAB_BACKUP_OUT)),10);
        addSpaced(body,button("Восстановить из копии",()->labFilePicker(LAB_BACKUP_IN)),8);
        addSpaced(body,button("‹ Reading Lab",this::labMenu),8);
    }
    private boolean labStateKey(String key){
        return key.startsWith("lab-draft:")||key.startsWith("lab-input:")||key.startsWith("lab-choice:")||key.startsWith("lab-cert:")||key.startsWith("lab-partial:");
    }
    private void exportLabBackup(Uri uri){
        try{
            JSONObject packs=new JSONObject(),state=new JSONObject();
            File[] files=packageDir().listFiles((dir,n)->n.endsWith(".json"));
            if(files!=null)for(File f:files){
                String key=f.getName().substring(0,f.getName().length()-5);UUID.fromString(key);
                packs.put(key,loadPack(f).data);
                if(packs.toString().length()>LabArchive.LIMIT)throw new IOException("Копия слишком большая");
            }
            for(java.util.Map.Entry<String,?> entry:prefs.getAll().entrySet())if(labStateKey(entry.getKey()))state.put(entry.getKey(),entry.getValue());
            JSONObject backup=new JSONObject().put("format","focus-lab-backup").put("version",1).put("packages",packs).put("state",state).put("results",labHistory()).put("coachMeta",ReadingCoach.cleanMeta(coachMeta()));
            byte[] bytes=backup.toString().getBytes(StandardCharsets.UTF_8);
            if(bytes.length>LabArchive.LIMIT)throw new IOException("Копия слишком большая");
            try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Нет файла");out.write(bytes);}
            notice("Копия исследований сохранена");
        }catch(Exception e){importError("Не удалось сохранить копию исследований",e);}
    }
    private void restoreLabBackup(Uri uri){
        java.util.ArrayList<File> created=new java.util.ArrayList<>();
        boolean committed=false;
        try{
            JSONObject in=readLabJson(uri);
            if(!"focus-lab-backup".equals(in.optString("format"))||in.optInt("version")!=1)throw new JSONException("Неверный формат");
            JSONObject packs=in.getJSONObject("packages"),state=in.getJSONObject("state");
            if(packs.length()>500||state.length()>50000)throw new JSONException("Слишком большая копия");
            JSONArray merged=LabArchive.merge(labHistory(),in.getJSONArray("results"));
            java.util.Map<String,?> local=prefs.getAll();SharedPreferences.Editor ed=prefs.edit();
            for(java.util.Iterator<String> it=packs.keys();it.hasNext();){
                String key=it.next();UUID.fromString(key);LabPackage p=new LabPackage(packs.getJSONObject(key));
                File f=new File(packageDir(),key+".json");
                if(f.exists()&&!loadPack(f).data.toString().equals(p.data.toString()))throw new JSONException("Конфликт задания");
            }
            for(java.util.Iterator<String> it=state.keys();it.hasNext();){
                String key=it.next();if(!labStateKey(key))throw new JSONException("Неизвестное поле");
                String[] parts=key.split(":");if(parts.length<2||!packs.has(parts[1]))throw new JSONException("Черновик без задания");
                Object value=state.get(key);
                LabPackage pack=new LabPackage(packs.getJSONObject(parts[1]));
                LabArchive.validateState(key,value,pack);
                if(local.containsKey(key)&&!local.get(key).equals(value))throw new JSONException("Конфликт черновика");
                if(value instanceof String)ed.putString(key,(String)value);
                else if(value instanceof Integer)ed.putInt(key,(Integer)value);
                else if(value instanceof Boolean)ed.putBoolean(key,(Boolean)value);else throw new JSONException("Неверный тип черновика");
            }
            for(java.util.Iterator<String> it=packs.keys();it.hasNext();){
                String key=it.next();File f=new File(packageDir(),key+".json");if(f.exists())continue;
                created.add(f);try(FileOutputStream out=new FileOutputStream(f)){out.write(packs.getJSONObject(key).toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();}
            }
            JSONObject tags=coachMeta(),incoming=in.optJSONObject("coachMeta");
            if(incoming!=null){incoming=ReadingCoach.cleanMeta(incoming);for(java.util.Iterator<String> it=incoming.keys();it.hasNext();){String k=it.next();JSONObject v=incoming.getJSONObject(k);if(tags.has(k)&&!tags.getJSONObject(k).toString().equals(v.toString()))throw new JSONException("Конфликт оценки");tags.put(k,v);}}
            ed.putString("coach-meta",ReadingCoach.cleanMeta(tags).toString());
            ed.putString("lab-history",merged.toString());
            // Do not remove staged packages on a failed commit: preferences may already reference them.
            committed=true;if(!ed.commit())throw new IOException("Ошибка записи данных");
            RecallReminderReceiver.refresh(this);labMenu();notice("Архив исследований восстановлен");
        }catch(Exception e){if(!committed)for(File f:created)f.delete();importError("Не удалось восстановить архив исследований",e);}
    }



    private JSONObject coachMeta(){
        try{return new JSONObject(prefs.getString("coach-meta","{}"));}catch(JSONException e){return new JSONObject();}
    }
    private Spinner dialogChoice(LinearLayout layout,String title,String[] names,int selected){
        layout.addView(text(title,14,MUTED));Spinner s=new Spinner(this);
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);s.setSelection(selected);layout.addView(s);return s;
    }
    private void rateTrial(JSONObject r){
        String id=r.optString("resultId");
        if(id.isEmpty()){notice("Импортируй отчёт в историю для оценки.");return;}
        JSONObject all=coachMeta(),old=ReadingCoach.meta(all,r);
        LinearLayout l=column();l.setPadding(dp(16),dp(10),dp(16),dp(10));
        String[] genres={"Художественная","Учебная","Другая / не указана"};
        int selected=2;String g=ReadingCoach.genreOf(all,r);
        for(int i=0;i<3;i++)if(ReadingCoach.GENRES[i].equals(g))selected=i;
        Spinner genre=dialogChoice(l,"Жанр текста",genres,selected);
        Spinner comfort=dialogChoice(l,"Комфорт чтения",new String[]{"Не оценён","1 — очень трудно","2 — трудно","3 — умеренно","4 — комфортно","5 — естественно"},old.optInt("comfort",0));
        Spinner fatigue=dialogChoice(l,"Усталость",new String[]{"Не оценена","0 — нет","1 — слабая","2 — умеренная","3 — сильная","4 — хотелось остановиться"},old.optInt("fatigue",-1)+1);
        new AlertDialog.Builder(this).setTitle("Оценка испытания").setView(l).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(d,w)->{
            try{
                JSONObject x=new JSONObject().put("genre",ReadingCoach.GENRES[genre.getSelectedItemPosition()]);
                if(comfort.getSelectedItemPosition()>0)x.put("comfort",comfort.getSelectedItemPosition());
                if(fatigue.getSelectedItemPosition()>0)x.put("fatigue",fatigue.getSelectedItemPosition()-1);
                all.put(id,x);if(!prefs.edit().putString("coach-meta",ReadingCoach.cleanMeta(all).toString()).commit())throw new IOException("Не удалось сохранить оценку");
                showPackResult(r.toString());notice("Оценка сохранена");
            }catch(Exception e){importError("Не удалось сохранить оценку",e);}
        }).show();
    }
    private void coachScreen(){
        screen="coach";base("FOCUS • Coach",true);title("Персональная программа");
        label("Рекомендации локальные, по прозрачным правилам. Они не оценивают способности и не доказывают оптимальный темп. Скорость меняется только по твоему решению.");
        for(String g:new String[]{"fiction","study"}){
            try{
                ReaderProfile p=readProfile(g);JSONObject a=ReadingCoach.advise(labHistory(),coachMeta(),g,p.speed);
                LinearLayout c=card();c.addView(text(ReadingCoach.label(g).toUpperCase(java.util.Locale.ROOT),13,MUTED));
                String state=a.getString("state");int speed=a.getInt("speed");
                c.addView(text(speed+" слов/мин",30,TEXT));
                c.addView(text(state.equals("collect")?"Стартовый темп / недостаточно данных":state.equals("trial")?"Пробное повышение":state.equals("reduce")?"Пробное снижение":"Сохранить темп",15,TEXT));
                c.addView(text(a.optString("reason"),14,MUTED));
                c.addView(text("Сопоставимых испытаний: "+a.optInt("runs")+" / минимум 3",14,MUTED));
                scoreBar(c,"Без заявленного угадывания",a.optInt("right"),a.optInt("total"));
                scoreBar(c,"Память",a.optInt("memory"),a.optInt("memoryTotal"));scoreBar(c,"Понимание",a.optInt("meaning"),a.optInt("meaningTotal"));
                scoreBar(c,"Отложенные закрытые вопросы",a.optInt("delayedRight"),a.optInt("delayedTotal"));
                c.addView(text("Комфорт: "+a.optInt("comfortCount")+" оценок · усталость: "+a.optInt("fatigueCount"),13,MUTED));
                if(!state.equals("collect"))addSpaced(c,button("Применить к профилю "+ReadingCoach.label(g),()->{
                    ReaderProfile old=readProfile(g);
                    prefs.edit().putString("profile:"+g,old.live(speed,old.pageFont,old.rests).json().toString()).apply();
                    loadProfile();notice("Темп профиля сохранён. Активный профиль не изменён.");coachScreen();
                }),8);
                addSpaced(body,c,10);
                LinearLayout plan=card();plan.addView(text("Следующий цикл · "+ReadingCoach.label(g),18,TEXT));
                plan.addView(text(state.equals("collect")?"1. Три разных текста на "+a.optInt("baseline")+" слов/мин, 8+ вопросов каждый.":"1. Проверь "+speed+" слов/мин на трёх новых текстах.",14,TEXT));
                plan.addView(text("2. После каждого текста — память, понимание, комфорт и усталость. Прекрати сеанс, если некомфортно.",14,TEXT));
                plan.addView(text("3. Через 24 часа — отложенное воспроизведение без перечитывания. Затем сравни с обычным чтением на другом сопоставимом тексте.",14,TEXT));
                plan.addView(text(g.equals("study")?"Приоритет: смысл и точность. Не повышай скорость ради цифры.":"Приоритет: понимание, образы и удовольствие от текста.",13,MUTED));
                addSpaced(body,plan,8);
            }catch(Exception e){FocusApplication.record(this,"coach",e);label("Не удалось вычислить рекомендацию.");}
        }
        label("Для повышения нужны минимум 3 разных задания при одном стабильном заданном темпе, не менее 8 закрытых вопросов на текст, оценки комфорта и усталости, баллы не ниже 80% (художественная) или 85% (учебная). Это выбранные эвристики, а не научно валидированные пороги. Отсутствующие оценки не считаются нулями.");
        addSpaced(body,primary("История · указать жанр и комфорт",this::labHistoryScreen),10);
        addSpaced(body,button("Отложенная память",this::delayedMenu),8);
        addSpaced(body,button("‹ Reading Lab",this::labMenu),8);
    }
    private JSONObject completedDelayed(String parent){
        JSONArray rows=labHistory();for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);if(r!=null&&parent.equals(r.optString("parentResultId")))return r;
        }return null;
    }
    private void scheduleDelayed(LabPackage original,JSONObject r)throws Exception{
        if(!original.shouldScheduleRecall())return;
        String key=ReadingCoach.delayedKey(r.getString("resultId"));File target=new File(packageDir(),key+".json");
        if(target.exists()||completedDelayed(r.getString("resultId"))!=null)return;
        JSONObject data=ReadingCoach.delayedPackage(original,r);
        File tmp=File.createTempFile("delay-",".tmp",packageDir());
        try{
            try(FileOutputStream out=new FileOutputStream(tmp)){out.write(data.toString().getBytes(StandardCharsets.UTF_8));out.getFD().sync();}
            if(!tmp.renameTo(target))throw new IOException("Не удалось создать отложенное задание");
        }finally{if(tmp.exists())tmp.delete();}
    }
    private String dueLabel(LabPackage p){
        long due=p.data.optLong("dueAt",0);
        return new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",java.util.Locale.getDefault()).format(new java.util.Date(due));
    }
    private void delayedMenu(){
        screen="delayed";base("FOCUS • Память",true);title("Отложенные проверки");
        label("Через 24 часа после завершения исходного испытания. Не перечитывай исходный текст и не просматривай ответы. Проверка после обратной связи не является чистым измерением забывания.");
        File[] files=packageDir().listFiles((dir,n)->n.endsWith(".json"));int pending=0;
        if(files!=null)for(File f:files)try{
            LabPackage p=loadPack(f);String parent=p.data.optString("parentResultId");if(parent.isEmpty())continue;
            String key=f.getName().substring(0,f.getName().length()-5);JSONObject done=completedDelayed(parent);
            if(done!=null){addSpaced(body,modeCard("◉",p.title,"Завершено",()->showPackResult(done.toString())),8);continue;}
            pending++;boolean due=ReadingCoach.isDue(p,System.currentTimeMillis());
            addSpaced(body,modeCard("◉",p.title,due?"Готово к прохождению":"Доступно "+dueLabel(p),()->showPack(p,key)),8);
        }catch(Exception e){FocusApplication.record(this,"delayed-list",e);}
        if(pending==0)label("Нет ожидающих проверок. Они создаются после новых испытаний с чтением.");
        title("Напоминания");
        Switch reminders=new Switch(this);reminders.setText("Уведомлять о доступных проверках");reminders.setTextColor(TEXT);reminders.setChecked(prefs.getBoolean(RecallReminderReceiver.ENABLED,false));body.addView(reminders);
        label("Уведомления локальные, без названий книг и ответов. Android может доставить их позже; точное время доступности задания не меняется.");
        if(reminders.isChecked()&&!RecallReminderReceiver.allowed(this)){
            label("Разрешение Android отключено.");
            addSpaced(body,button("Настройки уведомлений Android",()->startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()))),6);
        }
        reminders.setOnCheckedChangeListener((v,checked)->{
            prefs.edit().putBoolean(RecallReminderReceiver.ENABLED,checked).apply();
            if(checked&&android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1103);
            else {RecallReminderReceiver.refresh(this);delayedMenu();}
        });
        addSpaced(body,button("‹ Reading Lab",this::labMenu),8);
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==1103){RecallReminderReceiver.refresh(this);if(screen.equals("delayed"))delayedMenu();}
    }
    private void labMenu(){
        activePack=null;lab=false;fullReader=false;loadProfile();screen="labmenu";base("Reading Lab",true);
        addSpaced(body,primary("+ Импорт задания JSON",this::pickLabPackage),4);
        addSpaced(body,button("+ Вставить задание JSON",this::pasteLabPackage),8);
        JSONArray rows=labHistory();JSONObject latest=null;
        for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null&&(latest==null||r.optLong("completedAt")>=latest.optLong("completedAt")))latest=r;}
        if(latest!=null){String report=latest.toString();addSpaced(body,button("Последний отчёт",()->showPackResult(report)),8);}
        addSpaced(body,modeCard("▥","История и аналитика","Все результаты и сравнение режимов",this::labHistoryScreen),8);
        addSpaced(body,modeCard("◉","Персональная программа","Рекомендации темпа и тренировки",this::coachScreen),8);
        addSpaced(body,modeCard("◉","Отложенная память","Повторная проверка через 24 часа",this::delayedMenu),8);
        addSpaced(body,button("Импорт предыдущих результатов",()->labFilePicker(LAB_HISTORY_IN)),8);
        addSpaced(body,button("Резервная копия Reading Lab",this::labBackupScreen),8);
        title("Мои задания");listPacks();title("Встроенный тест");
        LinearLayout cover=card();TextView eyebrow=text("READING LAB / DEMO",12,MUTED);eyebrow.setLetterSpacing(.10f);cover.addView(eyebrow);
        TextView name=text("Письмо из мастерской",27,TEXT);name.setTypeface(Typeface.SERIF);cover.addView(name);
        cover.addView(text("Новый короткий рассказ · свободный пересказ · 4 вопроса",14,MUTED));
        cover.addView(text(new ReadingEngine(DEMO).words.size()+" слов · два режима",13,MUTED));addSpaced(body,cover,6);
        addSpaced(body,modeCard("▤","Immersion","Чтение в свободном темпе",()->beginLab(false)),14);
        addSpaced(body,modeCard("⊡","Focus","Адаптивный RSVP",()->beginLab(true)),10);
        label("Демонстрационная проверка памяти и понимания. Не стандартизированный тест.");
        addSpaced(body,button("‹ Библиотека",this::home),10);
    }
    private void beginLab(boolean f){
        try{
            String id=f?"demo-focus":"demo-immersion",key=UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)).toString();
            File target=new File(packageDir(),key+".json");
            if(target.exists()){showPack(loadPack(target),key);return;}
            JSONArray qs=new JSONArray().put(new JSONObject().put("id","o1").put("type","open").put("prompt","Перескажи рассказ своими словами."));
            for(int i=0;i<questions.length;i++)qs.put(new JSONObject().put("id","q"+i).put("type","choice")
                .put("category",i%2==0?"memory":"understanding").put("prompt",questions[i])
                .put("options",new JSONArray(java.util.Arrays.asList(choices[i]))).put("correctIndex",keys[i]));
            String[] prompts={"Погружение","Комфорт","Усталость глаз","Концентрация к концу"};
            String[][] opts={{"Яркие образы","Отдельные образы","Смысл без образов","Трудно следить"},
                {"5 — естественно","4 — комфортно","3 — усилие","2 — сложно","1 — очень сложно"},
                {"0 — нет","1 — едва заметная","2 — умеренная","3 — выраженная","4 — хотелось остановиться"},
                {"Такая же","Немного снизилась","Заметно снизилась","Теряла нить","Стала лучше"}};
            for(int i=0;i<prompts.length;i++)qs.put(new JSONObject().put("id","s"+i).put("type","survey").put("prompt",prompts[i]).put("options",new JSONArray(java.util.Arrays.asList(opts[i]))));
            LabPackage pack=new LabPackage(new JSONObject().put("format","focus-lab").put("version",1).put("id",id)
                .put("title","Письмо из мастерской").put("text",DEMO)
                .put("reading",new JSONObject().put("mode",f?"Focus":"Immersion").put("wpm",wpm).put("autoBreaks",autoRest)).put("questions",qs));
            try(FileOutputStream out=new FileOutputStream(target)){out.write(pack.data.toString().getBytes(StandardCharsets.UTF_8));}
            showPack(pack,key);
        }catch(Exception e){importError("Не удалось открыть встроенный тест",e);}
    }
    private final String[] questions={"Что Лена нашла на столе рядом с письмами?","Почему она связалась с учителем?","Что она решила не продавать?","Почему она всё же собиралась продать мастерскую?"};
    private final String[][] choices={{"Часы","Компас","Ключ","Карту"},{"Чтобы исполнить просьбу деда","Чтобы купить мастерскую","Чтобы найти письмо","Чтобы уехать"},{"Мастерскую","Компас","Лодку","Фотографию"},{"Она хотела сохранить всё имущество","Учитель запретил продажу","Она потеряла письма","Ей было важно исполнить просьбу, а не хранить все вещи"}};
    private final int[] keys={1,0,2,3};
    private final String[] confidence={"Точно помню","Сомневаюсь","Выбрала по логике","Угадала"};
    private void labQuiz(){
        screen="quiz";base("Reading Lab",true);title("Свободный пересказ");label("Напиши то, что помнишь, без вариантов ответа.");
        EditText recall=new EditText(this);recall.setTextColor(TEXT);recall.setHint("Пересказ или «Не помню»");recall.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);recall.setMinLines(4);body.addView(recall);label("Можно диктовать через микрофон клавиатуры.");
        body.addView(button("Зафиксировать и перейти к вопросам",()->{
            String value=recall.getText().toString().trim();if(value.isEmpty()){notice("Введи ответ или «Не помню»");return;}labQuestion(0,value,new int[4],new int[4]);
        }));
    }
    private RadioGroup radio(String[] strings){
        RadioGroup group=new RadioGroup(this);for(String s:strings){RadioButton r=new RadioButton(this);r.setId(View.generateViewId());r.setText(s);r.setTextColor(TEXT);group.addView(r);}return group;
    }
    private int selected(RadioGroup group){int id=group.getCheckedRadioButtonId();return id==-1?-1:group.indexOfChild(group.findViewById(id));}
    private void labQuestion(int idx,String recall,int[] responses,int[] cert){
        screen="quiz";base("Reading Lab",true);label("Вопрос "+(idx+1)+" / 4");title(questions[idx]);
        String[] opts=java.util.Arrays.copyOf(choices[idx],5);opts[4]="Не помню / не уловила";
        RadioGroup rg=radio(opts);body.addView(rg);TextView confTitle=text("Откуда ты знаешь ответ?",16,TEXT);body.addView(confTitle);
        RadioGroup cg=radio(confidence);body.addView(cg);cg.setVisibility(View.GONE);confTitle.setVisibility(View.GONE);
        rg.setOnCheckedChangeListener((g,id)->{boolean show=selected(rg)!=4;cg.clearCheck();cg.setVisibility(show?View.VISIBLE:View.GONE);confTitle.setVisibility(show?View.VISIBLE:View.GONE);});
        body.addView(button("Далее",()->{
            int a=selected(rg),c=selected(cg);if(a<0||(a!=4&&c<0)){notice("Выбери ответ и уверенность либо «Не помню»");return;}
            responses[idx]=a;cert[idx]=c;if(idx<3)labQuestion(idx+1,recall,responses,cert);else labSurvey(recall,responses,cert);
        }));
    }
    private void labSurvey(String recall,int[] a,int[] c){
        screen="quiz";base("Reading Lab",true);title("Ощущения");
        String[][] options={{"Яркие образы","Отдельные образы","Смысл без образов","Трудно следить"},{"5 — естественно","4 — комфортно","3 — усилие","2 — сложно","1 — очень сложно"},{"0 — нет","1 — едва заметная","2 — умеренная","3 — выраженная","4 — хотелось остановиться"},{"Такая же","Немного снизилась","Заметно снизилась","Теряла нить","Стала лучше"}};
        String[] titles={"Погружение","Комфорт","Усталость глаз","Концентрация к концу"};
        RadioGroup[] groups=new RadioGroup[4];for(int i=0;i<4;i++){label(titles[i]);groups[i]=radio(options[i]);body.addView(groups[i]);}
        body.addView(button("Результат",()->{
            StringBuilder sb=new StringBuilder();for(int i=0;i<4;i++){int j=selected(groups[i]);if(j<0){notice("Заполни все ощущения");return;}sb.append(titles[i]).append(": ").append(options[i][j]).append('\n');}
            labResult(recall,a,c,sb.toString());
        }));
    }
    private void labResult(String recall,int[] a,int[] c,String feelings){
        screen="labresult";base("Reading Lab",true);int score=0,guess=0,guessRight=0,unknown=0,remember=0,logic=0,wrong=0,detail=0,meaning=0;
        StringBuilder log=new StringBuilder();
        for(int i=0;i<4;i++){
            boolean ok=a[i]==keys[i];if(ok){score++;if(i==0||i==2)detail++;else meaning++;}
            if(a[i]==4)unknown++;else{if(!ok)wrong++;if(c[i]==3){guess++;if(ok)guessRight++;}if(ok&&c[i]<=1)remember++;if(ok&&c[i]==2)logic++;}
            log.append(questions[i]).append("\n").append(a[i]==4?"Не помню":choices[i][a[i]]+" — "+confidence[c[i]]).append(" | Правильный: ").append(choices[i][keys[i]]).append('\n');
        }
        String report="FOCUS Reading Lab\n"+mode+"\nЗакрытые: "+score+"/4\nБез угадывания: "+(score-guessRight)+"/4\nПамять: "+detail+"/2\nПонимание: "+meaning+"/2\nПравильные по памяти: "+remember+"\nВерная логика: "+logic+"\nУгадывание: "+guess+" (верных "+guessRight+")\nНе помню: "+unknown+"\nОшибок: "+wrong+"\n\nПересказ (не оценён): "+recall+"\n\n"+feelings+"\n"+log;
        prefs.edit().putString("lastLab",report).apply();title(score+"/4");body.addView(text(report,15,TEXT));body.addView(button("Экспорт отчёта",()->share(report)));body.addView(button("‹ Библиотека",()->{lab=false;home();}));
    }
    @Override protected void onPause(){
        super.onPause();foreground=false;if(screen.equals("reader")){stopPlayback();stopClock();savePosition();if(focus&&play!=null){play.setText("▶ Продолжить");update();}
            // Flush preceding asynchronous checkpoints before leaving foreground.
            prefs.edit().putLong("lastCheckpoint",System.currentTimeMillis()).commit();}else if(screen.equals("packquiz"))prefs.edit().putLong("lastCheckpoint",System.currentTimeMillis()).commit();
    }
    @Override protected void onResume(){super.onResume();foreground=true;resumePageClock();if(screen.equals("delayed"))RecallReminderReceiver.refresh(this);}
    @Override protected void onDestroy(){h.removeCallbacksAndMessages(null);stopClock();if(screen.equals("reader")&&engine!=null){record();}super.onDestroy();}
    @Override public void onBackPressed(){if(maintenanceBusy)return;if(screen.equals("coach")||screen.equals("delayed")){labMenu();return;}if(screen.equals("profileedit")){profileMenu();return;}if(screen.equals("profiles")){maintenance();return;}if(screen.equals("packquiz")||screen.equals("packcover")||screen.equals("packresult")){labMenu();return;}if(screen.equals("reader")&&fullReader){toggleFullReader();return;}if(screen.equals("reader"))leave();else if(!screen.equals("home")){lab=false;home();}else super.onBackPressed();}
}

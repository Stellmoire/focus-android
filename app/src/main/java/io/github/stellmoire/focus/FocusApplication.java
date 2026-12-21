package io.github.stellmoire.focus;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Private, bounded diagnostic log. No exception messages, book text, names or notes. */
public class FocusApplication extends Application {
    private static final int CAP=64*1024;
    @Override public void onCreate(){
        super.onCreate();
        Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
            try{record(this,"uncaught",error);}catch(Throwable ignored){}
            if(previous!=null)previous.uncaughtException(thread,error);
            else {android.os.Process.killProcess(android.os.Process.myPid());System.exit(10);}
        });
    }
    static synchronized void record(Context c,String event,Throwable error){
        File f=new File(c.getFilesDir(),"diagnostics.log");
        StringBuilder s=new StringBuilder().append(System.currentTimeMillis()).append(" | ").append(event)
            .append(" | Android API ").append(Build.VERSION.SDK_INT).append('\n');
        Throwable t=error;
        for(int depth=0;t!=null&&depth<3;depth++,t=t.getCause()){
            s.append(t.getClass().getName()).append('\n');
            StackTraceElement[] frames=t.getStackTrace();
            for(int i=0;i<Math.min(24,frames.length);i++){
                StackTraceElement frame=frames[i];s.append(frame.getClassName()).append('.').append(frame.getMethodName()).append(':').append(frame.getLineNumber()).append('\n');
            }
        }
        byte[] bytes=s.toString().getBytes(StandardCharsets.UTF_8);
        try(FileOutputStream out=new FileOutputStream(f,f.length()+bytes.length<=CAP)){
            out.write(bytes);out.getFD().sync();
        }catch(IOException ignored){}
    }
    static synchronized String report(Context c){
        File f=new File(c.getFilesDir(),"diagnostics.log");
        String head="FOCUS Alpha 08 | Android API "+Build.VERSION.SDK_INT+"\n";
        if(!f.isFile())return head+"Ошибки не зарегистрированы.";
        try(FileInputStream in=new FileInputStream(f)){return head+new String(BackupCodec.read(in,CAP),StandardCharsets.UTF_8);}
        catch(IOException e){return head+"Журнал недоступен.";}
    }
    static synchronized void clear(Context c){new File(c.getFilesDir(),"diagnostics.log").delete();}
}

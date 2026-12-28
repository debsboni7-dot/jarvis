package com.jarvis.app;
import android.app.*;
import android.content.*;
import android.os.*;
import android.speech.*;
import java.util.*;

public class WakeService extends Service {
    public static final String WAKE="com.jarvis.app.WAKE";
    private SpeechRecognizer rec;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean running, waiting;
    private final Runnable restart=()->listen();
    private NotificationManager nm;
    public void onCreate(){ super.onCreate(); nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(new NotificationChannel("wake","Écoute JARVIS",NotificationManager.IMPORTANCE_LOW));
    }
    private Notification notification(boolean detected){
        Intent open=new Intent(this,MainActivity.class).setAction(detected?WAKE:"com.jarvis.app.OPEN").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi=PendingIntent.getActivity(this,1,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"wake"):new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(detected?"JARVIS activé":"JARVIS en veille").setContentText(detected?"Touchez pour ouvrir JARVIS":"Microphone actif • touchez pour ouvrir").setContentIntent(pi).setOngoing(!detected).build();
    }
    public int onStartCommand(Intent i,int flags,int id){
        if(i!=null && "stop".equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        startForeground(42,notification(false)); waiting=false; nm.cancel(43); running=true; handler.removeCallbacks(restart); listen(); return START_NOT_STICKY;
    }
    private void clear(){ if(rec!=null){ SpeechRecognizer old=rec; rec=null; old.cancel(); old.destroy(); } }
    private void again(){ if(running && !waiting){ handler.removeCallbacks(restart); handler.postDelayed(restart,1800); } }
    private void listen(){
        if(!running || waiting || rec!=null) return;
        if(!SpeechRecognizer.isRecognitionAvailable(this)){ stopSelf(); return; }
        try {
            rec=SpeechRecognizer.createSpeechRecognizer(this);
            rec.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float v){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){}
                public void onPartialResults(Bundle b){}
                public void onEvent(int t,Bundle b){}
                public void onError(int e){ clear(); again(); }
                public void onResults(Bundle b){
                    ArrayList<String> words=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    clear();
                    if(words!=null) for(String word:words){
                        java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\bjarvis\\b",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(word);
                        if(m.find()){
                            waiting=true;
                            String cmd=word.substring(m.end()).replaceFirst("^[\\s,.:;!?-]+","").trim();
                            Intent event=new Intent(WAKE).setPackage(getPackageName()).putExtra("command",cmd);
                            sendBroadcast(event);
                            Intent open=new Intent(WakeService.this,MainActivity.class).setAction(WAKE).putExtra("command",cmd).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
                            PendingIntent pi=PendingIntent.getActivity(WakeService.this,1,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                            Notification.Builder nb=Build.VERSION.SDK_INT>=26?new Notification.Builder(WakeService.this,"wake"):new Notification.Builder(WakeService.this);
                            nm.notify(43,nb.setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("JARVIS activé").setContentText("Touchez pour ouvrir").setContentIntent(pi).setAutoCancel(true).build());
                            return;
                        }
                    }
                    again();
                }
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"fr-FR");
            rec.startListening(i);
        } catch(Exception e){ clear(); again(); }
    }
    public void onDestroy(){running=false; handler.removeCallbacks(restart); clear(); nm.cancel(43); stopForeground(true); super.onDestroy();}
    public IBinder onBind(Intent i){return null;}
}
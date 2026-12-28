package com.jarvis.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.widget.*;
import java.util.ArrayList;
import java.util.Locale;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.*;
import org.json.*;

public class MainActivity extends Activity {
    private EditText key, question;
    private boolean wakeEnabled=false, foreground=false, busy=false, speakingNow=false;
    private Button wakeButton;
    private final android.os.Handler wakeHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable resumeWake=()->startWakeService();
    private final android.content.BroadcastReceiver receiver=new android.content.BroadcastReceiver(){
        public void onReceive(android.content.Context c,Intent i){ handleWake(i.getStringExtra("command")); }
    };
    private void startWakeService(){
        if(!wakeEnabled || !foreground || busy || speakingNow || report!=null) return;
        Intent i=new Intent(this,WakeService.class);
        try { if(android.os.Build.VERSION.SDK_INT>=26) startForegroundService(i); else startService(i); }
        catch(Exception e){ wakeEnabled=false; wakeButton.setText("Écoute indisponible"); }
        HudView hud=findViewById(R.id.hud); if(hud!=null) hud.setStandby(true);
    }
    private void stopWake(){ wakeHandler.removeCallbacks(resumeWake); }
    private void scheduleWake(){
        wakeHandler.removeCallbacks(resumeWake);
        if(wakeEnabled && foreground && !busy && !speakingNow && report==null)
            wakeHandler.postDelayed(resumeWake,1000);
    }
    private void handleWake(String command){
        stopService(new Intent(this,WakeService.class));
        if(!wakeEnabled || busy || speakingNow) return;
        ((HudView)findViewById(R.id.hud)).setStandby(false);
        if(command==null || command.trim().isEmpty()) {
            answer.setText("JARVIS activé. Dites votre question.");
            listen();
        } else { question.setText(command); ask(command); }
    }
    private void enableWake(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},7); return;
        }
        wakeEnabled=true; wakeButton.setText("Désactiver « JARVIS »"); startWakeService();
    }
    @Override protected void onResume(){ super.onResume(); foreground=true;
        if(WakeService.WAKE.equals(getIntent().getAction())) { wakeEnabled=true; wakeButton.setText("Désactiver « JARVIS »"); String cmd=getIntent().getStringExtra("command"); getIntent().setAction(null); handleWake(cmd); }
        if(android.os.Build.VERSION.SDK_INT>=33) registerReceiver(receiver,new android.content.IntentFilter(WakeService.WAKE),android.content.Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(receiver,new android.content.IntentFilter(WakeService.WAKE));
        scheduleWake();
    }
    @Override protected void onPause(){ foreground=false; stopWake(); unregisterReceiver(receiver); super.onPause(); }
    @Override protected void onNewIntent(Intent i){ super.onNewIntent(i); setIntent(i);
        if(WakeService.WAKE.equals(i.getAction())) { wakeEnabled=true; wakeButton.setText("Désactiver « JARVIS »"); handleWake(i.getStringExtra("command")); i.setAction(null); }
    }
    private TextView answer;
    private TextToSpeech voice;
    private boolean voiceReady = false;
    private Button send;
    private JSONArray report;
    private int reportIndex;
    private String reportId;
    private void showSources(JSONObject candidate) {
        JSONObject meta = candidate.optJSONObject("groundingMetadata");
        JSONArray chunks = meta == null ? null : meta.optJSONArray("groundingChunks");
        StringBuilder links = new StringBuilder();
        java.util.ArrayList<String> urls = new java.util.ArrayList<>();
        if (chunks != null) for (int i=0;i<chunks.length();i++) {
            JSONObject chunk=chunks.optJSONObject(i);
            JSONObject web=chunk==null?null:chunk.optJSONObject("web");
            if(web==null) continue;
            String uri=web.optString("uri","");
            if(!uri.startsWith("https://") && !uri.startsWith("http://")) continue;
            if(urls.contains(uri)) continue;
            urls.add(uri);
            links.append("\n").append(web.optString("title","Source")).append(" : ").append(uri);
        }
        if (urls.isEmpty()) {
            answer.append("\nAucune source web vérifiable fournie par Gemini.");
        } else {
            answer.append("\n\nSources web :"); answer.append(links.toString());
            android.text.util.Linkify.addLinks(answer, android.text.util.Linkify.WEB_URLS);
            answer.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        key = findViewById(R.id.apiKey);
        question = findViewById(R.id.question);
        answer = findViewById(R.id.answer);
        send = findViewById(R.id.send);
        voice = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                voice.setLanguage(Locale.FRENCH);
                voiceReady = true;
                voice.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    public void onStart(String id) { runOnUiThread(() -> setSpeaking(true)); }
                    @Override public void onAudioAvailable(String id, byte[] audio) {
                        // Android TTS commonly returns signed 16-bit PCM.
                        if (audio == null || audio.length < 2) return;
                        double sum = 0; int count = 0;
                        for (int i=0; i+1<audio.length; i+=2) {
                            short sample = (short)((audio[i]&255) | (audio[i+1]<<8));
                            double v = sample / 32768.0; sum += v*v; count++;
                        }
                        float level = (float)Math.min(1.0, Math.sqrt(sum / Math.max(1,count))*5);
                        runOnUiThread(() -> { HudView hud=findViewById(R.id.hud); if(hud!=null) hud.setVoiceLevel(level); });
                    }
                    public void onDone(String id) { runOnUiThread(() -> finishSpeech(id)); }
                    public void onError(String id) { runOnUiThread(() -> { report = null; setSpeaking(false); }); }
                });
            }
        });
        wakeButton=new Button(this);
        wakeButton.setText("Activer « JARVIS »");
        android.view.ViewGroup parent=(android.view.ViewGroup)send.getParent().getParent();
        parent.addView(wakeButton, 1);
        wakeButton.setOnClickListener(v -> {
            if(wakeEnabled) { wakeEnabled=false; stopWake(); stopService(new Intent(this,WakeService.class)); ((HudView)findViewById(R.id.hud)).setStandby(false); wakeButton.setText("Activer « JARVIS »"); }
            else enableWake();
        });
        send.setOnClickListener(v -> ask(question.getText().toString().trim()));
        findViewById(R.id.mic).setOnClickListener(v -> {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            else listen();
        });
    }
    private void setSpeaking(boolean value) {
        speakingNow=value; if(value) stopWake(); else scheduleWake();
        HudView hud = findViewById(R.id.hud);
        if (hud != null) hud.setSpeaking(value);
    }
    private void finishSpeech(String id) {
        if (report == null || !id.equals(reportId)) { setSpeaking(false); return; }
        reportIndex++;
        if (reportIndex < report.length()) { speakStep(); }
        else { report = null; setSpeaking(false); }
    }
    private void speakStep() {
        if (report == null || reportIndex >= report.length()) return;
        JSONObject step = report.optJSONObject(reportIndex);
        if (step == null) { report = null; setSpeaking(false); return; }
        String spoken = step.optString("voice", step.optString("display"));
        String display = step.optString("display", spoken);
        HudView hud = findViewById(R.id.hud);
        hud.setReport(display, reportIndex, report.length());
        reportId = "report-" + reportIndex;
        voice.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, reportId);
    }
    private void present(String raw) {
        try {
            String json = raw.trim().replaceFirst("^\u0060\u0060\u0060(?:json)?\\s*", "").replaceFirst("\\s*\u0060\u0060\u0060$", "");
            JSONObject obj = new JSONObject(json);
            JSONArray steps = obj.optJSONArray("steps");
            JSONObject visual = obj.optJSONObject("visual");
            HudView hud = findViewById(R.id.hud);
            if (visual != null) hud.setVisual(visual.optString("type","flow"), visual.optString("title","Rapport"), visual.optJSONArray("nodes"));
            else hud.setVisual("flow","Rapport",null);
            if (steps != null && steps.length() > 0) {
                StringBuilder text = new StringBuilder();
                for (int i=0; i<steps.length(); i++) {
                    JSONObject step = steps.optJSONObject(i);
                    if (step != null) text.append(step.optString("display")).append("\n");
                }
                answer.setText(text.toString().trim());
                if (voiceReady && voice != null) { report = steps; reportIndex = 0; speakStep(); }
                else if (steps.length()>0) ((HudView)findViewById(R.id.hud)).setReport(steps.optJSONObject(steps.length()-1).optString("display"), steps.length()-1, steps.length());
                return;
            }
        } catch (Exception ignored) {}
        answer.setText(raw);
        if (voiceReady && voice != null) voice.speak(raw,TextToSpeech.QUEUE_FLUSH,null,"jarvis");
    }
    private void listen() {
        stopWake(); stopService(new Intent(this,WakeService.class));
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR");
        try { startActivityForResult(i, 2); }
        catch (Exception e) { answer.setText("Reconnaissance vocale indisponible."); }
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
        super.onRequestPermissionsResult(code,p,g);
        if (code == 1 && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) listen();
        if (code == 7 && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) enableWake();
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code,result,data);
        if (code == 2) scheduleWake();
        if (code == 2 && result == RESULT_OK && data != null) {
            ArrayList<String> words = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (words != null && !words.isEmpty()) { question.setText(words.get(0)); ask(words.get(0)); }
        }
    }
    private String findModel(String api) throws Exception {
        String best = null, token = "";
        int bestScore = -1;
        do {
            String url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000";
            if (!token.isEmpty()) url += "&pageToken=" + java.net.URLEncoder.encode(token, "UTF-8");
            HttpURLConnection c = (HttpURLConnection)new URL(url).openConnection();
            try {
                c.setConnectTimeout(15000); c.setReadTimeout(20000);
                c.setRequestProperty("x-goog-api-key", api);
                int status = c.getResponseCode();
                if (status != 200) throw new IOException("Erreur Gemini HTTP " + status);
                StringBuilder s = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line; while ((line = br.readLine()) != null) s.append(line);
                }
                JSONObject data = new JSONObject(s.toString());
                JSONArray models = data.optJSONArray("models");
                if (models != null) for (int i = 0; i < models.length(); i++) {
                    JSONObject m = models.getJSONObject(i);
                    JSONArray methods = m.optJSONArray("supportedGenerationMethods");
                    boolean supported = false;
                    if (methods != null) for (int j = 0; j < methods.length(); j++)
                        if ("generateContent".equals(methods.optString(j))) supported = true;
                    String name = m.optString("name");
                    if (!supported || !name.startsWith("models/gemini-") || name.contains("embedding") || name.contains("image") || name.contains("audio") || name.contains("tts") || name.contains("live")) continue;
                    int score = name.contains("flash") ? 10 : 0;
                    if (!name.contains("preview") && !name.contains("experimental") && !name.contains("exp")) score += 20;
                    if (name.contains("2.5")) score += 1;
                    if (score > bestScore) { best = name; bestScore = score; }
                }
                token = data.optString("nextPageToken", "");
            } finally { c.disconnect(); }
        } while (!token.isEmpty());
        if (best == null) throw new IOException("Erreur Gemini : aucun modèle texte disponible.");
        return best;
    }
    private String generate(String api, String model, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection)new URL("https://generativelanguage.googleapis.com/v1beta/" + model + ":generateContent").openConnection();
        try {
            c.setRequestMethod("POST"); c.setConnectTimeout(15000); c.setReadTimeout(60000);
            c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("x-goog-api-key",api); c.setDoOutput(true);
            try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes("UTF-8")); }
            int status = c.getResponseCode();
            InputStream stream = status == 200 ? c.getInputStream() : c.getErrorStream();
            StringBuilder s = new StringBuilder();
            if (stream != null) try (BufferedReader br = new BufferedReader(new InputStreamReader(stream,"UTF-8"))) {
                String line; while ((line=br.readLine()) != null) s.append(line);
            }
            if (status != 200) {
                String detail = "";
                try { detail = new JSONObject(s.toString()).getJSONObject("error").optString("message",""); } catch (Exception ignored) {}
                throw new IOException("Erreur Gemini HTTP " + status + " (" + model + ") " + detail);
            }
            return s.toString();
        } finally { c.disconnect(); }
    }
    private void ask(String prompt) {
        stopWake(); stopService(new Intent(this,WakeService.class));
        ((HudView)findViewById(R.id.hud)).setStandby(false);
        String api = key.getText().toString().trim();
        if (api.isEmpty() || prompt.isEmpty()) { answer.setText("Ajoute une clé API et une question."); scheduleWake(); return; }
        busy=true; send.setEnabled(false); answer.setText("Réflexion...");
        ((HudView)findViewById(R.id.hud)).setThinking(true);
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                String model = findModel(api);
                String instruction = "Ajoute au JSON un objet visual avec type, title et nodes (tableau de 1 a 5 libelles courts). Types : cell (biologie), molecule (chimie), orbit (astronomie), wave (ondes), geometry (geometrie), timeline (histoire), flow (processus general). Schema pedagogique simplifie adapte au sujet. Inclus obligatoirement dans le meme objet JSON le champ visual, par exemple \"visual\":{\"type\":\"wave\",\"title\":\"Onde\",\"nodes\":[\"Emission\",\"Propagation\"]}. Les nodes sont des etapes courtes liees au sujet. Pour les calculs utilise flow et les operations comme nodes. Reponds en français sous forme JSON uniquement : {\"steps\":[{\"display\":\"texte court à afficher\",\"voice\":\"phrase à prononcer\"}]}. Pour un calcul, présente les opérations successives puis le résultat final, avec les expressions et nombres dans display. Pour les autres demandes, fais des étapes courtes et pertinentes. Ne fournis pas de raisonnement interne privé ; seulement les étapes de calcul ou les faits utiles. Utilise la recherche Google pour les informations récentes ou demandant des sources. N’invente pas de liens. Demande : ";
                JSONObject part = new JSONObject().put("text",instruction + prompt);
                JSONObject content = new JSONObject().put("parts",new JSONArray().put(part));
                JSONObject body = new JSONObject().put("contents",new JSONArray().put(content))
                    .put("tools",new JSONArray().put(new JSONObject().put("google_search",new JSONObject())));
                String response;
                try {
                    response = generate(api, model, body);
                } catch (IOException first) {
                    // Some models do not support Google Search grounding.
                    body.remove("tools");
                    response = generate(api, model, body);
                }
                JSONObject candidate = new JSONObject(response).getJSONArray("candidates").getJSONObject(0);
                JSONArray parts = candidate.getJSONObject("content").getJSONArray("parts");
                StringBuilder reply = new StringBuilder();
                for (int n=0;n<parts.length();n++) reply.append(parts.getJSONObject(n).optString("text",""));
                String result = reply.toString();
                runOnUiThread(() -> { ((HudView)findViewById(R.id.hud)).setThinking(false); busy=false; send.setEnabled(true); present(result); showSources(candidate); scheduleWake(); });
            } catch (Exception e) {
                String error = e instanceof IOException && e.getMessage()!=null && e.getMessage().startsWith("Erreur Gemini") ? e.getMessage() : "Erreur de connexion ou de réponse Gemini.";
                runOnUiThread(() -> { ((HudView)findViewById(R.id.hud)).setThinking(false); busy=false; send.setEnabled(true); answer.setText(error); scheduleWake(); });
            } finally { if (c != null) c.disconnect(); }
        }).start();
    }
    @Override protected void onDestroy() { stopWake(); if (voice != null) { voice.stop(); voice.shutdown(); voice = null; } super.onDestroy(); }
}

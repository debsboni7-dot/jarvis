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
    private android.speech.SpeechRecognizer wake;
    private final android.os.Handler wakeHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean wakeEnabled=false, foreground=false, busy=false;
    private boolean awaitingCommand=false;
    private long commandDeadline=0;
    private Button wakeButton;
    private final Runnable restartWake = () -> startWake();
    private void stopWake() {
        wakeHandler.removeCallbacks(restartWake);
        if(wake!=null) { wake.cancel(); wake.destroy(); wake=null; }
    }
    private void scheduleWake() {
        wakeHandler.removeCallbacks(restartWake);
        if(wakeEnabled && foreground && !busy && report==null && !speakingNow)
            wakeHandler.postDelayed(restartWake, 1200);
    }
    private boolean speakingNow=false;
    private void startWake() {
        if(!wakeEnabled || !foreground || busy || report!=null || speakingNow || wake!=null) return;
        if(!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            wakeEnabled=false; wakeButton.setText("Écoute indisponible"); return;
        }
        wake=android.speech.SpeechRecognizer.createSpeechRecognizer(this);
        wake.setRecognitionListener(new android.speech.RecognitionListener() {
            public void onReadyForSpeech(Bundle b) {}
            public void onBeginningOfSpeech() {}
            public void onRmsChanged(float v) {}
            public void onBufferReceived(byte[] b) {}
            public void onEndOfSpeech() {}
            public void onPartialResults(Bundle b) {}
            public void onEvent(int t,Bundle b) {}
            public void onError(int e) { stopWake(); scheduleWake(); }
            public void onResults(Bundle b) {
                java.util.ArrayList<String> words=b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                stopWake();
                if(words!=null) for(String word:words) {
                    if(awaitingCommand && android.os.SystemClock.elapsedRealtime()<commandDeadline && !word.trim().isEmpty()) {
                        awaitingCommand=false; question.setText(word); ask(word); break;
                    }
                    java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\bjarvis\\b",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(word);
                    if(m.find()) {
                        String command=word.substring(m.end()).replaceFirst("^[\\s,.:;!?-]+","").trim();
                        if(command.isEmpty()) { awaitingCommand=true; commandDeadline=android.os.SystemClock.elapsedRealtime()+15000; answer.setText("JARVIS activé. Je vous écoute pendant 15 secondes."); }
                        else { question.setText(command); ask(command); }
                        break;
                    }
                }
                scheduleWake();
            }
        });
        Intent i=new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,"fr-FR");
        try { wake.startListening(i); } catch(Exception e) { stopWake(); scheduleWake(); }
    }
    private void enableWake() {
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7); return;
        }
        wakeEnabled=true; wakeButton.setText("Désactiver « JARVIS »"); startWake();
    }
    @Override protected void onResume() { super.onResume(); foreground=true; scheduleWake(); }
    @Override protected void onPause() { foreground=false; stopWake(); super.onPause(); }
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
            answer.append("\n\nSources web :").append(links.toString());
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
            if(wakeEnabled) { wakeEnabled=false; awaitingCommand=false; stopWake(); wakeButton.setText("Activer « JARVIS »"); }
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
        stopWake();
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
    private void ask(String prompt) {
        stopWake();
        String api = key.getText().toString().trim();
        if (api.isEmpty() || prompt.isEmpty()) { answer.setText("Ajoute une clé API et une question."); return; }
        busy=true; send.setEnabled(false); answer.setText("Réflexion...");
        ((HudView)findViewById(R.id.hud)).setThinking(true);
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection)new URL("https://generativelanguage.googleapis.com/v1beta/" + findModel(api) + ":generateContent").openConnection();
                c.setRequestMethod("POST"); c.setConnectTimeout(15000); c.setReadTimeout(60000);
                c.setRequestProperty("Content-Type","application/json");
                c.setRequestProperty("x-goog-api-key",api); c.setDoOutput(true);
                String instruction = "Ajoute au JSON un objet visual avec type, title et nodes (tableau de 1 a 5 libelles courts). Types : cell (biologie), molecule (chimie), orbit (astronomie), wave (ondes), geometry (geometrie), timeline (histoire), flow (processus general). Schema pedagogique simplifie adapte au sujet. Reponds en français sous forme JSON uniquement : {\"steps\":[{\"display\":\"texte court à afficher\",\"voice\":\"phrase à prononcer\"}]}. Pour un calcul, présente les opérations successives puis le résultat final, avec les expressions et nombres dans display. Pour les autres demandes, fais des étapes courtes et pertinentes. Ne fournis pas de raisonnement interne privé ; seulement les étapes de calcul ou les faits utiles. Utilise la recherche Google pour les informations récentes ou demandant des sources. N’invente pas de liens. Demande : ";
                JSONObject part = new JSONObject().put("text",instruction + prompt);
                JSONObject content = new JSONObject().put("parts",new JSONArray().put(part));
                JSONObject body = new JSONObject().put("contents",new JSONArray().put(content))
                    .put("tools",new JSONArray().put(new JSONObject().put("google_search",new JSONObject())));
                try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes("UTF-8")); }
                int status = c.getResponseCode();
                if (status != 200) throw new IOException("Erreur Gemini HTTP " + status);
                StringBuilder s = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"))) {
                    String line; while ((line=br.readLine()) != null) s.append(line);
                }
                JSONObject candidate = new JSONObject(s.toString()).getJSONArray("candidates").getJSONObject(0);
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
    @Override protected void onDestroy() { wakeEnabled=false; stopWake(); if (voice != null) { voice.stop(); voice.shutdown(); voice = null; } super.onDestroy(); }
}

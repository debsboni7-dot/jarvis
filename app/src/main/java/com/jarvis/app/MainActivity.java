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
    private TextView answer;
    private TextToSpeech voice;
    private boolean voiceReady = false;
    private Button send;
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
            }
        });
        send.setOnClickListener(v -> ask(question.getText().toString().trim()));
        findViewById(R.id.mic).setOnClickListener(v -> {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            else listen();
        });
    }
    private void listen() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR");
        try { startActivityForResult(i, 2); }
        catch (Exception e) { answer.setText("Reconnaissance vocale indisponible."); }
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
        super.onRequestPermissionsResult(code,p,g);
        if (code == 1 && g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) listen();
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code,result,data);
        if (code == 2 && result == RESULT_OK && data != null) {
            ArrayList<String> words = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (words != null && !words.isEmpty()) { question.setText(words.get(0)); ask(words.get(0)); }
        }
    }
    private void ask(String prompt) {
        String api = key.getText().toString().trim();
        if (api.isEmpty() || prompt.isEmpty()) { answer.setText("Ajoute une clé API et une question."); return; }
        send.setEnabled(false); answer.setText("Réflexion...");
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection)new URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent").openConnection();
                c.setRequestMethod("POST"); c.setConnectTimeout(15000); c.setReadTimeout(60000);
                c.setRequestProperty("Content-Type","application/json");
                c.setRequestProperty("x-goog-api-key",api); c.setDoOutput(true);
                JSONObject part = new JSONObject().put("text",prompt);
                JSONObject content = new JSONObject().put("parts",new JSONArray().put(part));
                JSONObject body = new JSONObject().put("contents",new JSONArray().put(content));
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
                runOnUiThread(() -> { send.setEnabled(true); answer.setText(result); if (voiceReady && voice != null) voice.speak(result,TextToSpeech.QUEUE_FLUSH,null,"jarvis"); });
            } catch (Exception e) {
                String error = e instanceof IOException && e.getMessage()!=null && e.getMessage().startsWith("Erreur Gemini") ? e.getMessage() : "Erreur de connexion ou de réponse Gemini.";
                runOnUiThread(() -> { send.setEnabled(true); answer.setText(error); });
            } finally { if (c != null) c.disconnect(); }
        }).start();
    }
    @Override protected void onDestroy() { if (voice != null) { voice.stop(); voice.shutdown(); voice = null; } super.onDestroy(); }
}

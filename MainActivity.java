package az.niko;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.hardware.camera2.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.speech.*;
import android.speech.tts.*;
import android.webkit.*;
import android.widget.EditText;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    WebView web;
    TextToSpeech tts;
    SpeechRecognizer sr;
    String home = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setBackgroundColor(0xff000000);
        setContentView(web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(new Bridge(), "Niko");
        web.setWebViewClient(new WebViewClient() {
            // Yalnız öz saytımız tətbiqin içində açılır
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                return !"https".equals(u.getScheme()) || !Uri.parse(home).getHost().equals(u.getHost());
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) askUrl();
            }
        });
        tts = new TextToSpeech(this, s -> {});
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            public void onStart(String id) {}
            public void onDone(String id) { js("onSpeakEnd()"); }
            public void onError(String id) { js("onSpeakEnd()"); }
        });
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS}, 1);
        home = getPreferences(0).getString("url", "");
        if (home.isEmpty()) askUrl(); else web.loadUrl(home);
    }

    void askUrl() {
        EditText input = new EditText(this);
        input.setHint("niko.onrender.com");
        input.setText(home);
        new AlertDialog.Builder(this).setTitle("Server ünvanı").setView(input).setCancelable(false)
            .setPositiveButton("Qoşul", (d, w) -> {
                home = "https://" + input.getText().toString().trim().replaceFirst("^https?://", "");
                getPreferences(0).edit().putString("url", home).apply();
                web.loadUrl(home);
            }).show();
    }

    void js(String code) { runOnUiThread(() -> web.evaluateJavascript(code, null)); }

    @Override protected void onPause() { super.onPause(); js("setWake(false)"); }

    @Override protected void onDestroy() {
        tts.shutdown();
        if (sr != null) sr.destroy();
        super.onDestroy();
    }

    String number(String q) {
        if (q.matches("[+\\d][\\d ()-]{2,}")) return q;
        if (q.isEmpty() || checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null;
        String num = ContactsContract.CommonDataKinds.Phone.NUMBER;
        try (Cursor c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{num}, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                new String[]{"%" + q + "%"}, null)) {
            return c != null && c.moveToFirst() ? c.getString(0) : null;
        }
    }

    void view(String action, String uri) { startActivity(new Intent(action, Uri.parse(uri))); }

    class Bridge {
        @JavascriptInterface public int battery() {
            return ((BatteryManager) getSystemService(BATTERY_SERVICE)).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        }

        @JavascriptInterface public void speak(String text, String lang, float rate) {
            if (tts.setLanguage(Locale.forLanguageTag(lang)) < 0) tts.setLanguage(Locale.forLanguageTag("tr-TR"));
            tts.setSpeechRate(rate);
            if (text.length() > 3900) text = text.substring(0, 3900);
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "niko") != TextToSpeech.SUCCESS) js("onSpeakEnd()");
        }

        @JavascriptInterface public void stopSpeak() { tts.stop(); }

        @JavascriptInterface public void stopListen() {
            runOnUiThread(() -> { if (sr != null) sr.cancel(); js("onSpeechEnd('')"); });
        }

        @JavascriptInterface public void listen(String lang) {
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    js("onSpeechEnd('not-allowed')");
                    return;
                }
                if (sr != null) sr.destroy();
                sr = SpeechRecognizer.createSpeechRecognizer(MainActivity.this);
                sr.setRecognitionListener(new RecognitionListener() {
                    public void onReadyForSpeech(Bundle p) {}
                    public void onBeginningOfSpeech() {}
                    public void onRmsChanged(float v) { js("window.level=" + v); }
                    public void onBufferReceived(byte[] x) {}
                    public void onEndOfSpeech() {}
                    public void onPartialResults(Bundle p) {}
                    public void onEvent(int t, Bundle p) {}
                    public void onError(int e) { js("onSpeechEnd('')"); }
                    public void onResults(Bundle r) {
                        ArrayList<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (l != null && !l.isEmpty()) js("onSpeech(" + JSONObject.quote(l.get(0)) + ")");
                        js("onSpeechEnd('')");
                    }
                });
                sr.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang));
            });
        }

        @JavascriptInterface public String run(String json) {
            try {
                JSONObject c = new JSONObject(json);
                String q = c.optString("q").trim();
                switch (c.getString("a")) {
                    case "flash":
                        CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
                        for (String id : cm.getCameraIdList())
                            if (Boolean.TRUE.equals(cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                                cm.setTorchMode(id, c.getBoolean("on"));
                                return "Hazırdır.";
                            }
                        return "Fənər tapılmadı.";
                    case "app":
                        PackageManager pm = getPackageManager();
                        Locale az = new Locale("az");
                        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                        for (ResolveInfo r : pm.queryIntentActivities(launcher, 0))
                            if (!q.isEmpty() && r.loadLabel(pm).toString().toLowerCase(az).contains(q.toLowerCase(az))) {
                                startActivity(pm.getLaunchIntentForPackage(r.activityInfo.packageName));
                                return "Açıldı.";
                            }
                        return "Tətbiq tapılmadı: " + q;
                    case "call": {
                        String n = number(q);
                        if (n == null) return "Kontakt tapılmadı: " + q;
                        view(Intent.ACTION_DIAL, "tel:" + Uri.encode(n));
                        return "Zəng düyməsini basın.";
                    }
                    case "whatsapp": {
                        String n = number(q);
                        if (n == null && !q.isEmpty()) return "Kontakt tapılmadı: " + q;
                        String d = n == null ? "" : n.replaceAll("\\D", "");
                        if (d.length() == 10 && d.startsWith("0")) d = "994" + d.substring(1);
                        view(Intent.ACTION_VIEW, "https://wa.me/" + d + "?text=" + Uri.encode(c.optString("text")));
                        return "Mesaj hazırdır, göndərməyi siz təsdiqləyin.";
                    }
                    case "alarm":
                        startActivity(new Intent(AlarmClock.ACTION_SET_ALARM)
                            .putExtra(AlarmClock.EXTRA_HOUR, c.getInt("h"))
                            .putExtra(AlarmClock.EXTRA_MINUTES, c.getInt("m"))
                            .putExtra(AlarmClock.EXTRA_MESSAGE, c.optString("text")));
                        return "Zəngli saat açıldı.";
                    case "timer":
                        startActivity(new Intent(AlarmClock.ACTION_SET_TIMER)
                            .putExtra(AlarmClock.EXTRA_LENGTH, c.getInt("s"))
                            .putExtra(AlarmClock.EXTRA_MESSAGE, c.optString("text")));
                        return "Taymer açıldı.";
                    case "event":
                        startActivity(new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                            .putExtra(CalendarContract.Events.TITLE, c.getString("title"))
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,
                                new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).parse(c.getString("start")).getTime()));
                        return "Təqvimdə yadda saxlayın.";
                    case "map":
                        view(Intent.ACTION_VIEW, "geo:0,0?q=" + Uri.encode(q));
                        return "Xəritə açıldı.";
                    case "search":
                        view(Intent.ACTION_VIEW, "https://www.google.com/search?q=" + Uri.encode(q));
                        return "Axtarış açıldı.";
                    default:
                        return "Bu əmri hələ bacarmıram.";
                }
            } catch (Exception e) {
                return "Əmr alınmadı.";
            }
        }
    }
}

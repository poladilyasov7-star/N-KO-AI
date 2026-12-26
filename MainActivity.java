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
    boolean pendingWake;
    float peak;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setBackgroundColor(0xff000000);
        setContentView(web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        pendingWake = getIntent().getBooleanExtra("wake", false);
        web.addJavascriptInterface(new Bridge(), "Niko");
        web.setWebChromeClient(new WebChromeClient() {
            // Mikrofon yalnız öz saytımıza verilir
            @Override public void onPermissionRequest(PermissionRequest r) {
                runOnUiThread(() -> {
                    if (mic() && Uri.parse(home).getHost().equals(r.getOrigin().getHost()))
                        r.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                    else {
                        r.deny();
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
                    }
                });
            }
        });
        web.setWebViewClient(new WebViewClient() {
            // Yalnız öz saytımız tətbiqin içində açılır
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                return !"https".equals(u.getScheme()) || !Uri.parse(home).getHost().equals(u.getHost());
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (pendingWake) { pendingWake = false; js("awake()"); }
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

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra("wake", false)) js("awake()");
    }

    @Override protected void onStart() {
        super.onStart();
        WakeService.paused = true;
        if (getSharedPreferences("bg", 0).getBoolean("on", false) && mic()) startForegroundService(new Intent(this, WakeService.class));
    }

    @Override protected void onStop() {
        super.onStop();
        js("setWake(false)");
        WakeService.paused = false;
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (result == RESULT_OK && data != null) {
            ArrayList<String> l = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (l != null && !l.isEmpty()) js("onSpeech(" + JSONObject.quote(l.get(0)) + ")");
        }
    }

    boolean mic() { return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }

    static SpeechRecognizer recognizer(Context c) {
        for (ResolveInfo r : c.getPackageManager().queryIntentServices(new Intent("android.speech.RecognitionService"), 0))
            if (r.serviceInfo.packageName.startsWith("com.google."))
                return SpeechRecognizer.createSpeechRecognizer(c, new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name));
        return SpeechRecognizer.createSpeechRecognizer(c);
    }

    static Intent speech(String lang) {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
    }

    @Override protected void onDestroy() {
        tts.shutdown();
        if (sr != null) sr.destroy();
        super.onDestroy();
    }

    static String norm(String s) {
        return s.toLowerCase(new Locale("az")).replace('ə', 'e').replace('ı', 'i').replace('ö', 'o').replace('ü', 'u')
            .replace('ş', 's').replace('ç', 'c').replace('ğ', 'g').replaceAll("[^\\p{L}\\p{N}]", "");
    }

    static int score(String name, String query) {
        String a = norm(name), b = norm(query);
        if (a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 100;
        if (a.startsWith(b)) return 90;
        if (a.contains(b)) return 80;
        if (a.length() >= 3 && b.startsWith(a)) return 75; // şəkilçi: Anama -> Ana
        int[] row = new int[b.length() + 1];
        for (int j = 0; j < row.length; j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diag = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int up = row[j];
                row[j] = Math.min(Math.min(up, row[j - 1]) + 1, diag + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                diag = up;
            }
        }
        return 100 - 100 * row[b.length()] / Math.max(a.length(), b.length());
    }

    // items: {görünən ad, dəyər}. Bir neçə oxşar varsa istifadəçi seçir.
    String choose(List<String[]> items, String query, java.util.function.Consumer<String> act) {
        items.removeIf(x -> score(x[0], query) < 60);
        if (items.isEmpty()) return "Tapılmadı: " + query;
        items.sort((x, y) -> score(y[0], query) - score(x[0], query));
        int best = score(items.get(0)[0], query);
        items.removeIf(x -> score(x[0], query) < best - 15);
        if (items.size() == 1) { act.accept(items.get(0)[1]); return "Hazırdır: " + items.get(0)[0]; }
        String[] labels = new String[Math.min(items.size(), 8)];
        for (int i = 0; i < labels.length; i++) labels[i] = items.get(i)[0] + (items.get(i)[1].matches("[+\\d ()-]+") ? "  " + items.get(i)[1] : "");
        runOnUiThread(() -> new AlertDialog.Builder(this).setTitle("Hansını?")
            .setItems(labels, (d, i) -> act.accept(items.get(i)[1])).show());
        return "Ekrandan seçin.";
    }

    String contact(String q, java.util.function.Consumer<String> act) {
        if (q.matches("[+\\d][\\d ()-]{2,}")) { act.accept(q); return "Hazırdır."; }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 2);
            return "Kontakt icazəsi verin və yenidən deyin.";
        }
        List<String[]> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (Cursor c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String name = c.getString(0), num = c.getString(1);
                if (name != null && num != null && seen.add(name + intl(num))) all.add(new String[]{name, num});
            }
        }
        return choose(all, q, act);
    }

    static String intl(String n) {
        String d = n.replaceAll("\\D", "");
        if (d.startsWith("00")) return d.substring(2);
        if (d.length() == 10 && d.startsWith("0")) return "994" + d.substring(1);
        return d.length() == 9 ? "994" + d : d;
    }

    void whatsapp(String number, String text) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + intl(number) + "?text=" + Uri.encode(text)));
        try { startActivity(new Intent(i).setPackage("com.whatsapp")); } catch (Exception e) { startActivity(i); }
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

        @JavascriptInterface public void background(boolean on, String lang) {
            getSharedPreferences("bg", 0).edit().putBoolean("on", on).putString("lang", lang).apply();
            runOnUiThread(() -> {
                Intent service = new Intent(MainActivity.this, WakeService.class);
                if (!on) { stopService(service); return; }
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 3);
                if (mic()) startForegroundService(service);
                if (!Settings.canDrawOverlays(MainActivity.this))
                    view(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:" + getPackageName());
            });
        }

        @JavascriptInterface public void listen(String lang, boolean tap) {
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
                    js("onSpeechEnd('not-allowed')");
                    return;
                }
                if (sr != null) sr.destroy();
                peak = 0;
                sr = recognizer(MainActivity.this);
                sr.setRecognitionListener(new RecognitionListener() {
                    public void onReadyForSpeech(Bundle p) {}
                    public void onBeginningOfSpeech() {}
                    public void onRmsChanged(float v) { peak = Math.max(peak, v); js("window.level=" + v); }
                    public void onBufferReceived(byte[] x) {}
                    public void onEndOfSpeech() {}
                    public void onPartialResults(Bundle p) {}
                    public void onEvent(int t, Bundle p) {}
                    public void onError(int e) {
                        boolean silent = e == 6 || e == 7;
                        js("onSpeechEnd('" + (silent ? "" : "kod " + e) + "')");
                        // Tanıyıcı işləməsə, sistemin səs pəncərəsi açılır
                        if (!silent && tap) try { startActivityForResult(speech(lang), 5); } catch (Exception x) {}
                    }
                    public void onResults(Bundle r) {
                        ArrayList<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        js("window.loud=" + (peak > 9.5f));
                        if (l != null && !l.isEmpty()) js("onSpeech(" + JSONObject.quote(l.get(0)) + ")");
                        js("onSpeechEnd('')");
                    }
                });
                sr.startListening(speech(lang));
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
                    case "app": {
                        PackageManager pm = getPackageManager();
                        List<String[]> apps = new ArrayList<>();
                        String want = q;
                        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
                            apps.add(new String[]{r.loadLabel(pm).toString(), r.activityInfo.packageName});
                        String k = norm(q);
                        if (k.startsWith("vatsap") || k.startsWith("votsap")) want = "WhatsApp";
                        if (k.startsWith("yutub")) want = "YouTube";
                        if (k.startsWith("insta")) want = "Instagram";
                        if (k.startsWith("teleqram")) want = "Telegram";
                        return choose(apps, want, p -> startActivity(pm.getLaunchIntentForPackage(p)));
                    }
                    case "call":
                        return contact(q, n -> view(Intent.ACTION_DIAL, "tel:" + Uri.encode(n)));
                    case "whatsapp": {
                        String text = c.optString("text");
                        if (q.isEmpty()) { whatsapp("", text); return "WhatsApp açıldı."; }
                        return contact(q, n -> whatsapp(n, text));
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

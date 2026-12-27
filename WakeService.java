package az.niko;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.os.*;
import android.speech.tts.TextToSpeech;
import java.util.ArrayDeque;
import org.json.JSONArray;
import android.view.animation.*;
import android.view.*;
import android.provider.Settings;
import android.graphics.drawable.GradientDrawable;
import android.graphics.PixelFormat;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.Scanner;
import java.util.regex.*;
import org.json.JSONObject;

// Öz oyatma sistemimiz: mikrofon açıq qalır (açılıb-bağlanmır), yalnız danışıq olan hissə serverə göndərilir
public class WakeService extends Service {
    static volatile boolean paused = true;
    private volatile boolean running = true;
    private PowerManager.WakeLock lock;
    private AudioRecord mic;
    private View orb;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final JSONArray history = new JSONArray();
    private volatile boolean active; // oyandıqdan sonra "Niko" demədən danışmaq olur
    private long last, ping;
    private TextToSpeech phone;

    @Override public void onCreate() {
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("wake", "Hey Niko", NotificationManager.IMPORTANCE_LOW));
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(1, note("Hey Niko deyin"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(1, note("Hey Niko deyin"));
        } catch (Exception e) { stopSelf(); return; }
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "niko:wake");
        lock.acquire();
        phone = new TextToSpeech(this, status -> {});
        new Thread(this::listen).start();
    }

    private Notification note(String text) {
        return new Notification.Builder(this, "wake").setSmallIcon(R.drawable.icon).setContentTitle("NİKO dinləyir")
            .setContentText(text).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
            .build();
    }

    private void listen() {
        short[] chunk = new short[1600]; // 0.1 saniyə
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        ArrayDeque<byte[]> previous = new ArrayDeque<>();
        double noise = 300;
        int length = 0, quiet = 0;
        while (running) {
            // Pulsuz server yatmasın deyə hər 10 dəqiqədən bir oyaq saxlanır
            if (System.currentTimeMillis() - ping > 600000) {
                ping = System.currentTimeMillis();
                new Thread(() -> {
                    try { new URL(prefs().getString("url", "")).openStream().close(); } catch (Exception ignored) {}
                }).start();
            }
            try {
                if (paused) {
                    if (mic != null) { mic.release(); mic = null; }
                    pcm.reset(); length = 0;
                    if (active) stopTalk();
                    Thread.sleep(500);
                    continue;
                }
                if (mic == null) {
                    mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 64000);
                    mic.startRecording();
                }
                int n = mic.read(chunk, 0, chunk.length);
                if (n <= 0) { mic.release(); mic = null; Thread.sleep(2000); continue; }
                ByteBuffer b = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN);
                double sum = 0;
                for (int i = 0; i < n; i++) { b.putShort(chunk[i]); sum += (double) chunk[i] * chunk[i]; }
                double rms = Math.sqrt(sum / n);
                boolean loud = rms > Math.max(700, noise * 3);
                if (length == 0) {
                    if (!loud) {
                        noise = noise * 0.95 + rms * 0.05;
                        previous.add(b.array());
                        if (previous.size() > 4) previous.poll(); // ilk söz kəsilməsin
                        if (active && System.currentTimeMillis() - last > 10000) stopTalk();
                        continue;
                    }
                    for (byte[] old : previous) pcm.write(old);
                    previous.clear();
                    quiet = 0;
                }
                pcm.write(b.array());
                length++;
                quiet = loud ? 0 : quiet + 1;
                if (quiet >= 8 || length >= 120) {
                    if (length - quiet >= 3) check(pcm.toByteArray());
                    pcm.reset(); length = 0;
                }
            } catch (Exception e) {
                pcm.reset(); length = 0;
                getSystemService(NotificationManager.class).notify(1, note("Xəta: " + e.getMessage()));
            }
        }
        if (mic != null) mic.release();
    }

    private void field(ByteArrayOutputStream out, String name, String value) throws IOException {
        out.write(("------niko\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n").getBytes("UTF-8"));
    }

    private SharedPreferences prefs() { return getSharedPreferences("bg", 0); }

    private byte[] post(String path, String type, byte[] body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(prefs().getString("url", "") + path).openConnection();
        c.setDoOutput(true);
        c.setConnectTimeout(10000);
        c.setReadTimeout(40000);
        c.setRequestProperty("Content-Type", type);
        try (OutputStream o = c.getOutputStream()) { o.write(body); }
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }

    private void check(byte[] pcm) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        field(out, "password", prefs().getString("password", ""));
        if (!active) field(out, "fast", "1");
        field(out, "lang", prefs().getString("lang", "az-AZ"));
        out.write("------niko\r\nContent-Disposition: form-data; name=\"audio\"; filename=\"a.wav\"\r\nContent-Type: audio/wav\r\n\r\n".getBytes("UTF-8"));
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVEfmt ".getBytes()).putInt(16)
            .putShort((short) 1).putShort((short) 1).putInt(16000).putInt(32000)
            .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(pcm.length);
        out.write(h.array());
        out.write(pcm);
        out.write("\r\n------niko--\r\n".getBytes("UTF-8"));
        String text = new JSONObject(new String(post("/api/stt", "multipart/form-data; boundary=----niko", out.toByteArray()), "UTF-8")).optString("text");
        if (text.isEmpty() || paused) return;
        getSystemService(NotificationManager.class).notify(1, note("Eşitdim: " + text));
        if (!active) {
            Matcher m = Pattern.compile("(ni[ckq]+o|нико)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text);
            if (!m.find()) return;
            text = text.substring(m.end()).replaceFirst("^[^\\p{L}\\p{N}]+", "");
            active = true;
            showBubble(true);
            if (text.isEmpty()) { // serveri gözləmədən dərhal siqnal
                ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 90);
                tone.startTone(ToneGenerator.TONE_PROP_ACK, 200);
                ui.postDelayed(tone::release, 500);
                last = System.currentTimeMillis();
                return;
            }
        }
        converse(text);
    }

    private void converse(String command) throws Exception {
        last = System.currentTimeMillis();
        JSONObject extra = new JSONObject(prefs().getString("extra", "{}"));
        history.put(new JSONObject().put("role", "user").put("content", command));
        while (history.length() > 10) history.remove(0);
        JSONObject body = new JSONObject().put("password", prefs().getString("password", "")).put("phone", true)
            .put("character", true).put("name", extra.optString("name")).put("memory", extra.optString("memory"))
            .put("messages", history);
        String reply = new JSONObject(new String(post("/api/chat", "application/json", body.toString().getBytes("UTF-8")), "UTF-8")).getString("reply");
        history.put(new JSONObject().put("role", "assistant").put("content", reply));
        String say = reply.replaceAll("(?m)^(CMD|MEM|MOOD) .*$", "").trim();
        Matcher mood = Pattern.compile("(?m)^MOOD (.+)$").matcher(reply);
        Matcher cmd = Pattern.compile("(?m)^CMD (\\{.*\\})\\s*$").matcher(reply);
        if (reply.contains("```")) { open(command); return; }
        if (cmd.find()) {
            JSONObject o = new JSONObject(cmd.group(1)).put("auto", extra.optBoolean("auto"));
            // Android kilidli ekranda başqa tətbiq açmağa icazə vermir
            if (getSystemService(KeyguardManager.class).isKeyguardLocked()
                    && o.optString("a").matches("app|whatsapp|share|map|search|music|photo|tap")) {
                speak("Bunun üçün əvvəlcə ekranın kilidini açın.", "");
                return;
            }
            MainActivity app = MainActivity.self;
            if (app == null || o.optString("a").equals("photo")) { open(command); return; }
            String result = app.bridge.run(o.toString());
            if (result.startsWith("Ekrandan")) open("");
            say = (say + " " + result).trim();
        }
        speak(say, mood.find() ? mood.group(1) : "");
    }

    private void open(String command) {
        stopTalk();
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("wake", true).putExtra("cmd", command));
    }

    // Server səsi alınmasa (və ya seçilibsə) telefonun öz səsi ilə danışır
    private void speakPhone(String text) throws InterruptedException {
        if (phone.setLanguage(java.util.Locale.forLanguageTag(prefs().getString("lang", "az-AZ"))) < 0
                && phone.setLanguage(java.util.Locale.forLanguageTag("tr-TR")) < 0)
            phone.setLanguage(java.util.Locale.getDefault());
        phone.speak(text, TextToSpeech.QUEUE_FLUSH, null, "wake");
        Thread.sleep(600);
        while (phone.isSpeaking() && active && !paused) Thread.sleep(100);
        if (!active || paused) phone.stop();
        last = System.currentTimeMillis();
    }

    private void speak(String text, String mood) throws Exception {
        if (text.isEmpty()) return;
        if (mic != null) { mic.release(); mic = null; } // öz səsini eşitməsin
        JSONObject body = new JSONObject().put("password", prefs().getString("password", ""))
            .put("lang", prefs().getString("lang", "az-AZ")).put("mood", mood).put("text", text)
            .put("gender", new JSONObject(prefs().getString("extra", "{}")).optString("gender", "male"));
        File file = new File(getCacheDir(), "say");
        if (body.getString("gender").equals("phone")) { speakPhone(text); return; }
        try (FileOutputStream o = new FileOutputStream(file)) {
            o.write(post("/api/tts", "application/json", body.toString().getBytes("UTF-8")));
        } catch (IOException e) { speakPhone(text); return; }
        MediaPlayer player = new MediaPlayer();
        try {
            player.setDataSource(file.getPath());
            player.prepare();
            player.start();
            pulse(220);
            while (player.isPlaying() && active && !paused) Thread.sleep(100);
        } finally {
            player.release();
            pulse(800);
            last = System.currentTimeMillis();
        }
    }

    private void stopTalk() { active = false; showBubble(false); }

    // Başqa tətbiqlərin üstündə üzən kiçik balon; toxunanda bağlanır
    private void showBubble(boolean show) {
        ui.post(() -> {
            WindowManager wm = getSystemService(WindowManager.class);
            if (show && orb == null && Settings.canDrawOverlays(this)) {
                float d = getResources().getDisplayMetrics().density;
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
                g.setGradientRadius(45 * d);
                g.setGradientCenter(0.35f, 0.3f);
                g.setColors(new int[]{0xffffffff, 0xff1e6bff, 0xff06183d});
                orb = new View(this);
                orb.setBackground(g);
                orb.setOnClickListener(v -> stopTalk());
                WindowManager.LayoutParams p = new WindowManager.LayoutParams((int) (72 * d), (int) (72 * d),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
                p.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
                wm.addView(orb, p);
                pulse(800);
            } else if (!show && orb != null) {
                orb.clearAnimation();
                wm.removeView(orb);
                orb = null;
            }
        });
    }

    private void pulse(int ms) {
        ui.post(() -> {
            if (orb == null) return;
            ScaleAnimation a = new ScaleAnimation(0.85f, 1.05f, 0.85f, 1.05f, Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
            a.setDuration(ms);
            a.setRepeatMode(Animation.REVERSE);
            a.setRepeatCount(Animation.INFINITE);
            orb.startAnimation(a);
        });
    }

    @Override public void onDestroy() {
        running = false;
        stopTalk();
        if (phone != null) phone.shutdown();
        if (lock != null && lock.isHeld()) lock.release();
    }

    @Override public int onStartCommand(Intent i, int f, int id) { return START_NOT_STICKY; }
    @Override public IBinder onBind(Intent i) { return null; }
}

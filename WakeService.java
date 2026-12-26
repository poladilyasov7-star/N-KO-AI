package az.niko;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.os.*;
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

    @Override public void onCreate() {
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("wake", "Hey Niko", NotificationManager.IMPORTANCE_LOW));
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(1, note("Hey Niko deyin"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(1, note("Hey Niko deyin"));
        } catch (Exception e) { stopSelf(); return; }
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "niko:wake");
        lock.acquire();
        new Thread(this::listen).start();
    }

    private Notification note(String text) {
        return new Notification.Builder(this, "wake").setSmallIcon(R.drawable.icon).setContentTitle("NİKO dinləyir")
            .setContentText(text).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
            .build();
    }

    private void listen() {
        AudioRecord mic = null;
        short[] chunk = new short[1600]; // 0.1 saniyə
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        byte[] previous = new byte[0];
        double noise = 300;
        int length = 0, quiet = 0;
        while (running) {
            try {
                if (paused) {
                    if (mic != null) { mic.release(); mic = null; }
                    pcm.reset(); length = 0;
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
                    if (!loud) { noise = noise * 0.95 + rms * 0.05; previous = b.array(); continue; }
                    pcm.write(previous);
                    quiet = 0;
                }
                pcm.write(b.array());
                length++;
                quiet = loud ? 0 : quiet + 1;
                if (quiet >= 12 || length >= 120) {
                    if (length - quiet >= 3) check(pcm.toByteArray());
                    pcm.reset(); length = 0;
                }
            } catch (Exception e) {
                pcm.reset(); length = 0;
            }
        }
        if (mic != null) mic.release();
    }

    private void field(DataOutputStream out, String name, String value) throws IOException {
        out.write(("------niko\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n").getBytes("UTF-8"));
    }

    private void check(byte[] pcm) throws Exception {
        SharedPreferences p = getSharedPreferences("bg", 0);
        HttpURLConnection c = (HttpURLConnection) new URL(p.getString("url", "") + "/api/stt").openConnection();
        c.setDoOutput(true);
        c.setConnectTimeout(10000);
        c.setReadTimeout(25000);
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=----niko");
        try (DataOutputStream out = new DataOutputStream(c.getOutputStream())) {
            field(out, "password", p.getString("password", ""));
            field(out, "lang", p.getString("lang", "az-AZ"));
            out.write("------niko\r\nContent-Disposition: form-data; name=\"audio\"; filename=\"a.wav\"\r\nContent-Type: audio/wav\r\n\r\n".getBytes("UTF-8"));
            ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            h.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVEfmt ".getBytes()).putInt(16)
                .putShort((short) 1).putShort((short) 1).putInt(16000).putInt(32000)
                .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(pcm.length);
            out.write(h.array());
            out.write(pcm);
            out.write("\r\n------niko--\r\n".getBytes("UTF-8"));
        }
        try (Scanner s = new Scanner(c.getInputStream(), "UTF-8")) {
            String text = new JSONObject(s.useDelimiter("\\A").next()).optString("text");
            if (text.isEmpty() || paused) return;
            getSystemService(NotificationManager.class).notify(1, note("Eşitdim: " + text));
            Matcher m = Pattern.compile("(ni[ckq]+o|нико)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text);
            if (m.find()) {
                String command = text.substring(m.end()).replaceFirst("^[^\\p{L}\\p{N}]+", "");
                startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("wake", true).putExtra("cmd", command));
            }
        }
    }

    @Override public void onDestroy() {
        running = false;
        if (lock != null && lock.isHeld()) lock.release();
    }

    @Override public int onStartCommand(Intent i, int f, int id) { return START_NOT_STICKY; }
    @Override public IBinder onBind(Intent i) { return null; }
}

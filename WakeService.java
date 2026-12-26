package az.niko;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.speech.*;
import java.util.ArrayList;

public class WakeService extends Service implements RecognitionListener {
    static volatile boolean paused = true;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SpeechRecognizer sr;
    private PowerManager.WakeLock lock;
    private boolean busy;

    private final Runnable tick = new Runnable() {
        public void run() {
            if (paused) {
                if (busy) { sr.cancel(); busy = false; }
            } else if (!busy) {
                busy = true;
                sr.startListening(MainActivity.speech(getSharedPreferences("bg", 0).getString("lang", "az-AZ")));
            }
            handler.postDelayed(this, 800);
        }
    };

    @Override public void onCreate() {
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("wake", "Hey Niko", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "wake").setSmallIcon(R.drawable.icon)
            .setContentTitle("NİKO dinləyir").setContentText("Hey Niko deyin")
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
            .build();
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(1, n);
        } catch (Exception e) { stopSelf(); return; }
        lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "niko:wake");
        lock.acquire();
        sr = MainActivity.recognizer(this);
        sr.setRecognitionListener(this);
        handler.post(tick);
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        if (sr != null) sr.destroy();
        if (lock != null) lock.release();
    }

    @Override public int onStartCommand(Intent i, int f, int id) { return START_NOT_STICKY; }
    @Override public IBinder onBind(Intent i) { return null; }

    public void onResults(Bundle r) {
        busy = false;
        ArrayList<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (paused || l == null) return;
        for (String t : l)
            if (t.toLowerCase().matches("(?s).*(ni[ck]+o|нико).*")) {
                paused = true;
                startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("wake", true));
                return;
            }
    }
    public void onError(int e) { busy = false; }
    public void onReadyForSpeech(Bundle p) {}
    public void onBeginningOfSpeech() {}
    public void onRmsChanged(float v) {}
    public void onBufferReceived(byte[] x) {}
    public void onEndOfSpeech() {}
    public void onPartialResults(Bundle p) {}
    public void onEvent(int t, Bundle p) {}
}

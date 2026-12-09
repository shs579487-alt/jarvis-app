package com.jarvis.assistant;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import org.json.JSONObject;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class JarvisService extends Service {
    static volatile boolean running = false;
    static final StringBuilder LOG = new StringBuilder();

    static void log(String m) {
        synchronized (LOG) {
            LOG.append(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()))
               .append(' ').append(m).append('\n');
            if (LOG.length() > 3000) LOG.delete(0, LOG.length() - 3000);
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private SpeechRecognizer rec;
    private Speaker speaker;
    private volatile boolean busy = false;
    private PowerManager.WakeLock wl;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        return START_STICKY;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(
            new NotificationChannel("jarvis", "Jarvis", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "jarvis")
            .setContentTitle("Jarvis চালু আছে")
            .setContentText("\"Jarvis\" বলে ডাকুন")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(1, n);
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:wl");
        wl.acquire();
        speaker = new Speaker(this);
        log("সার্ভিস চালু");
        main.postDelayed(new Runnable() {
            @Override public void run() { listen(); }
        }, 2000);
    }

    @Override
    public void onDestroy() {
        running = false;
        main.removeCallbacksAndMessages(null);
        try { if (rec != null) rec.destroy(); } catch (Exception e) { }
        if (speaker != null) speaker.shutdown();
        if (wl != null && wl.isHeld()) wl.release();
        pool.shutdownNow();
        super.onDestroy();
    }

    private void later(long ms) {
        main.postDelayed(new Runnable() {
            @Override public void run() { listen(); }
        }, ms);
    }

    private void listen() {
        if (!running || busy) return;
        try {
            if (rec != null) {
                rec.destroy();
                rec = null;
            }
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                later(5000);
                return;
            }
            rec = SpeechRecognizer.createSpeechRecognizer(this);
            rec.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle p) { }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onEvent(int t, Bundle p) { }
                @Override public void onError(int e) {
                    log("শোনার এরর " + e);
                    later(e == 8 || e == 5 ? 2000 : 600);
                }
                @Override public void onPartialResults(Bundle p) {
                    if (hit(p)) wake();
                }
                @Override public void onResults(Bundle r) {
                    if (hit(r)) wake(); else later(300);
                }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            rec.startListening(i);
            log("শোনা শুরু");
        } catch (Exception e) {
            log("listen এরর: " + e);
            later(2000);
        }
    }

    private boolean hit(Bundle b) {
        ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (l == null) return false;
        for (String s : l) {
            String t = s.toLowerCase(Locale.ROOT);
            log("শুনলাম: " + t);
            if (t.contains("jarvis") || t.contains("jarves") || t.contains("javis")
                || t.contains("জার্ভিস") || t.contains("জারভিস")) {
                return true;
            }
        }
        return false;
    }

    private void wake() {
        if (busy) return;
        busy = true;
        try {
            if (rec != null) {
                rec.cancel();
                rec.destroy();
                rec = null;
            }
        } catch (Exception e) { }
        pool.submit(new Runnable() {
            @Override public void run() { command(); }
        });
    }

    private void command() {
        try {
            speaker.say("জি, বলুন।");
            File f = new File(getCacheDir(), "cmd.m4a");
            record(f, 6000);
            JSONObject r = Gemini.call(this, systemPrompt(), null, f);
            act(r);
        } catch (Exception e) {
            log("কমান্ড এরর: " + e);
            speaker.say("দুঃখিত, একটা সমস্যা হয়েছে।");
        }
        busy = false;
        later(500);
    }

    private void record(File f, int ms) throws Exception {
        if (f.exists()) f.delete();
        MediaRecorder mr = (Build.VERSION.SDK_INT >= 31) ? new MediaRecorder(this) : new MediaRecorder();
        mr.setAudioSource(MediaRecorder.AudioSource.MIC);
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        mr.setAudioSamplingRate(16000);
        mr.setAudioEncodingBitRate(64000);
        mr.setOutputFile(f.getAbsolutePath());
        mr.prepare();
        mr.start();
        Thread.sleep(ms);
        mr.stop();
        mr.release();
    }

    private String systemPrompt() {
        String now = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date());
        StringBuilder t = new StringBuilder();
        synchronized (JarvisNotificationListener.MSGS) {
            for (JarvisNotificationListener.Msg m : JarvisNotificationListener.MSGS) {
                if (m.reply != null) t.append(m.title).append(" | ");
            }
        }
        return "You are Jarvis, a voice assistant for a Bangladeshi user who speaks Bengali or English. "
            + "Current local time: " + now + ". "
            + "Conversations that can be replied to: [" + t + "]. "
            + "Listen to the audio and reply ONLY with JSON: "
            + "{\"heard\":\"...\",\"action\":\"read_messages|reply|remind|answer|none\","
            + "\"to\":\"exact title from the list above, only for reply\","
            + "\"text\":\"the message to send or the reminder text\","
            + "\"when\":\"yyyy-MM-dd HH:mm local time, only for remind\","
            + "\"answer\":\"short answer in 2-3 sentences, only for answer\"}. "
            + "Use the same language the user spoke; Bengali in Bengali script. "
            + "Use read_messages when asked to read messages or notifications. "
            + "If the audio is silent or unclear, use action none.";
    }

    private void act(JSONObject r) throws Exception {
        String a = r.optString("action", "none");
        if (a.equals("read_messages")) {
            readMessages();
        } else if (a.equals("reply")) {
            reply(r.optString("to"), r.optString("text"));
        } else if (a.equals("remind")) {
            remind(r.optString("when"), r.optString("text"));
        } else if (a.equals("answer")) {
            speaker.say(r.optString("answer"));
        } else {
            speaker.say("বুঝতে পারিনি, আবার বলুন।");
        }
    }

    private void readMessages() {
        List<JarvisNotificationListener.Msg> copy;
        synchronized (JarvisNotificationListener.MSGS) {
            copy = new ArrayList<>(JarvisNotificationListener.MSGS);
        }
        if (copy.isEmpty()) {
            speaker.say("কোনো নতুন মেসেজ নেই।");
            return;
        }
        for (JarvisNotificationListener.Msg m : copy) {
            boolean bn = Speaker.isBn(m.title + m.text);
            speaker.say(m.title + (bn ? " বলেছেন " : " says ") + m.text);
        }
    }

    private void reply(String to, String text) throws Exception {
        JarvisNotificationListener.Msg target = null;
        synchronized (JarvisNotificationListener.MSGS) {
            for (int i = JarvisNotificationListener.MSGS.size() - 1; i >= 0; i--) {
                JarvisNotificationListener.Msg m = JarvisNotificationListener.MSGS.get(i);
                if (m.reply != null && m.title.equalsIgnoreCase(to)) {
                    target = m;
                    break;
                }
            }
        }
        if (target == null || text.isEmpty()) {
            speaker.say("কাকে উত্তর দেব, বুঝতে পারিনি।");
            return;
        }
        speaker.say(to + " কে লিখব: " + text + "। পাঠাব?");
        File f = new File(getCacheDir(), "yes.m4a");
        record(f, 4000);
        JSONObject r = Gemini.call(this,
            "The user was asked whether to send a message. Reply ONLY with JSON {\"yes\":true} "
                + "if the user clearly agreed (yes, হ্যাঁ, পাঠাও, ঠিক আছে), otherwise {\"yes\":false}.",
            null, f);
        if (r.optBoolean("yes", false)) {
            boolean ok = JarvisNotificationListener.sendReply(this, target, text);
            speaker.say(ok ? "পাঠিয়ে দিয়েছি।" : "পাঠাতে পারিনি।");
        } else {
            speaker.say("ঠিক আছে, পাঠাইনি।");
        }
    }

    private void remind(String when, String text) {
        try {
            long t = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(when).getTime();
            if (t <= System.currentTimeMillis()) {
                speaker.say("ওই সময় তো পার হয়ে গেছে।");
                return;
            }
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            Intent i = new Intent(this, ReminderReceiver.class);
            i.putExtra("text", text);
            PendingIntent pi = PendingIntent.getBroadcast(this, (int) (t / 1000), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
            }
            speaker.say("ঠিক আছে, " + when.substring(when.length() - 5) + " এ মনে করিয়ে দেব।");
        } catch (Exception e) {
            speaker.say("সময়টা বুঝতে পারিনি।");
        }
    }
}

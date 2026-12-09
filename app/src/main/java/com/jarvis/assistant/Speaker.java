package com.jarvis.assistant;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class Speaker implements TextToSpeech.OnInitListener {
    private final TextToSpeech tts;
    private volatile boolean ready = false;

    public Speaker(Context c) {
        tts = new TextToSpeech(c, this);
    }

    @Override
    public void onInit(int status) {
        ready = (status == TextToSpeech.SUCCESS);
    }

    static boolean isBn(String t) {
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (ch >= '\u0980' && ch <= '\u09FF') return true;
        }
        return false;
    }

    /** Blocks until finished. Never call on the main thread. */
    public void say(String text) {
        if (text == null || text.trim().isEmpty()) return;
        try {
            for (int i = 0; i < 50 && !ready; i++) Thread.sleep(100);
            if (!ready) return;
            tts.setLanguage(isBn(text) ? new Locale("bn", "BD") : Locale.US);
            final CountDownLatch latch = new CountDownLatch(1);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { latch.countDown(); }
                @Override public void onError(String id) { latch.countDown(); }
            });
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime());
            latch.await(90, TimeUnit.SECONDS);
        } catch (Exception e) {
            // ignore
        }
    }

    public void shutdown() {
        try { tts.shutdown(); } catch (Exception e) { }
    }
}

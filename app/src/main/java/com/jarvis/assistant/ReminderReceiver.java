package com.jarvis.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context ctx, Intent i) {
        String got = i.getStringExtra("text");
        final String text = (got == null || got.isEmpty()) ? "রিমাইন্ডার" : got;

        NotificationManager nm =
            (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(
            new NotificationChannel("rem", "Reminders", NotificationManager.IMPORTANCE_HIGH));
        Notification n = new Notification.Builder(ctx, "rem")
            .setContentTitle("রিমাইন্ডার")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build();
        nm.notify((int) (System.currentTimeMillis() % 100000), n);

        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Speaker s = new Speaker(ctx.getApplicationContext());
                s.say(text);
                s.say(text);
                s.shutdown();
                pr.finish();
            }
        }).start();
    }
}

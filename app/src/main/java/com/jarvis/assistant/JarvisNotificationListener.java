package com.jarvis.assistant;

import android.app.Notification;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

public class JarvisNotificationListener extends NotificationListenerService {

    static final Set<String> APPS = new HashSet<>(Arrays.asList(
        "com.whatsapp", "com.whatsapp.w4b", "com.facebook.orca",
        "com.facebook.mlite", "org.telegram.messenger"));

    static final List<Msg> MSGS = Collections.synchronizedList(new ArrayList<Msg>());

    static class Msg {
        String key;
        String title;
        String text;
        long time;
        Notification.Action reply;
    }

    @Override
    public void onListenerConnected() {
        try {
            for (StatusBarNotification s : getActiveNotifications()) add(s);
        } catch (Exception e) {
            // ignore
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification s) {
        add(s);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification s) {
        synchronized (MSGS) {
            Iterator<Msg> it = MSGS.iterator();
            while (it.hasNext()) {
                if (it.next().key.equals(s.getKey())) it.remove();
            }
        }
    }

    static void add(StatusBarNotification s) {
        try {
            if (!APPS.contains(s.getPackageName())) return;
            Notification n = s.getNotification();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            Bundle e = n.extras;
            CharSequence t = e.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence x = e.getCharSequence(Notification.EXTRA_TEXT);
            if (t == null || x == null) return;
            Msg m = new Msg();
            m.key = s.getKey();
            m.title = t.toString();
            m.text = x.toString();
            m.time = s.getPostTime();
            if (n.actions != null) {
                for (Notification.Action a : n.actions) {
                    RemoteInput[] ri = a.getRemoteInputs();
                    if (ri != null && ri.length > 0) {
                        m.reply = a;
                        break;
                    }
                }
            }
            synchronized (MSGS) {
                Iterator<Msg> it = MSGS.iterator();
                while (it.hasNext()) {
                    if (it.next().key.equals(m.key)) it.remove();
                }
                MSGS.add(m);
                while (MSGS.size() > 30) MSGS.remove(0);
            }
        } catch (Exception ex) {
            // ignore
        }
    }

    static boolean sendReply(Context c, Msg m, String text) {
        try {
            RemoteInput[] ris = m.reply.getRemoteInputs();
            Intent i = new Intent();
            Bundle b = new Bundle();
            for (RemoteInput ri : ris) {
                b.putCharSequence(ri.getResultKey(), text);
            }
            RemoteInput.addResultsToIntent(ris, i, b);
            m.reply.actionIntent.send(c, 0, i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}

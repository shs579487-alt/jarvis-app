package com.jarvis.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    TextView status;
    TextView logView;
    EditText keyBox;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(40, 80, 40, 40);

        TextView title = new TextView(this);
        title.setText("Jarvis");
        title.setTextSize(30);
        l.addView(title);

        status = new TextView(this);
        status.setTextSize(15);
        status.setPadding(0, 20, 0, 20);
        l.addView(status);

        keyBox = new EditText(this);
        keyBox.setHint("Gemini API key");
        keyBox.setSingleLine(true);
        keyBox.setTransformationMethod(PasswordTransformationMethod.getInstance());
        keyBox.setText(Gemini.key(this));
        l.addView(keyBox);

        addButton(l, "১. কী সেভ করুন", new View.OnClickListener() {
            @Override public void onClick(View v) {
                getSharedPreferences("jarvis", MODE_PRIVATE).edit()
                    .putString("key", keyBox.getText().toString().trim()).apply();
                Toast.makeText(MainActivity.this, "সেভ হয়েছে", Toast.LENGTH_SHORT).show();
                updateStatus();
            }
        });
        addButton(l, "২. মাইক্রোফোন ও নোটিফিকেশনের অনুমতি", new View.OnClickListener() {
            @Override public void onClick(View v) {
                requestPermissions(new String[]{
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
        });
        addButton(l, "৩. নোটিফিকেশন অ্যাক্সেস চালু করুন", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            }
        });
        addButton(l, "৪. ব্যাটারি সীমা বন্ধ করুন", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            }
        });
        addButton(l, "৫. Jarvis চালু করুন", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(MainActivity.this, "আগে ২ নম্বর ধাপ করুন", Toast.LENGTH_LONG).show();
                    return;
                }
                startForegroundService(new Intent(MainActivity.this, JarvisService.class));
                v.postDelayed(new Runnable() {
                    @Override public void run() { updateStatus(); }
                }, 1000);
            }
        });
        addButton(l, "Jarvis বন্ধ করুন", new View.OnClickListener() {
            @Override public void onClick(View v) {
                stopService(new Intent(MainActivity.this, JarvisService.class));
                v.postDelayed(new Runnable() {
                    @Override public void run() { updateStatus(); }
                }, 500);
            }
        });

        addButton(l, "লগ রিফ্রেশ করুন", new View.OnClickListener() {
            @Override public void onClick(View v) { updateStatus(); }
        });
        logView = new TextView(this);
        logView.setTextSize(12);
        logView.setTextIsSelectable(true);
        logView.setPadding(0, 20, 0, 0);
        l.addView(logView);

        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        setContentView(sv);
    }

    private void addButton(LinearLayout l, String label, View.OnClickListener c) {
        Button bt = new Button(this);
        bt.setText(label);
        bt.setAllCaps(false);
        bt.setOnClickListener(c);
        l.addView(bt);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void updateStatus() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        boolean nl = s != null && s.contains(getPackageName());
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED;
        boolean key = !Gemini.key(this).isEmpty();
        status.setText("কী: " + (key ? "আছে" : "নেই")
            + "\nমাইক্রোফোন: " + (mic ? "আছে" : "নেই")
            + "\nনোটিফিকেশন অ্যাক্সেস: " + (nl ? "চালু" : "বন্ধ")
            + "\nJarvis: " + (JarvisService.running ? "চালু" : "বন্ধ"));
        synchronized (JarvisService.LOG) {
            logView.setText(JarvisService.LOG.toString());
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        updateStatus();
    }
}

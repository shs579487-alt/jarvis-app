package com.jarvis.assistant;

import android.content.Context;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class Gemini {
    static final String ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent";

    static String key(Context c) {
        return c.getSharedPreferences("jarvis", Context.MODE_PRIVATE).getString("key", "");
    }

    static JSONObject call(Context c, String system, String text, File audio) throws Exception {
        JSONArray parts = new JSONArray();
        if (text != null) {
            parts.put(new JSONObject().put("text", text));
        }
        if (audio != null) {
            String b64 = Base64.encodeToString(readAll(audio), Base64.NO_WRAP);
            JSONObject inline = new JSONObject().put("mime_type", "audio/mp4").put("data", b64);
            parts.put(new JSONObject().put("inline_data", inline));
        }
        JSONObject body = new JSONObject();
        body.put("system_instruction", new JSONObject().put("parts",
            new JSONArray().put(new JSONObject().put("text", system))));
        body.put("contents", new JSONArray().put(new JSONObject().put("parts", parts)));
        body.put("generationConfig", new JSONObject().put("responseMimeType", "application/json"));

        String out = null;
        Exception last = null;
        for (int i = 0; i < 4; i++) {
            try {
                out = post(c, body.toString());
                break;
            } catch (Exception e) {
                last = e;
                Thread.sleep(2000L * (i + 1));
            }
        }
        if (out == null) throw last;
        JSONObject r = new JSONObject(out);
        String t = r.getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
        return new JSONObject(t.trim());
    }

    static String post(Context c, String json) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        h.setRequestMethod("POST");
        h.setConnectTimeout(15000);
        h.setReadTimeout(40000);
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/json");
        h.setRequestProperty("x-goog-api-key", key(c));
        try (OutputStream o = h.getOutputStream()) {
            o.write(json.getBytes("UTF-8"));
        }
        int code = h.getResponseCode();
        InputStream in = code < 400 ? h.getInputStream() : h.getErrorStream();
        String s = new String(readAll(in), "UTF-8");
        if (code >= 400) throw new Exception("HTTP " + code + ": " + s);
        return s;
    }

    static byte[] readAll(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            return readAll(in);
        }
    }

    static byte[] readAll(InputStream in) throws Exception {
        if (in == null) return new byte[0];
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            b.write(buf, 0, n);
        }
        return b.toByteArray();
    }
}

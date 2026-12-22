package com.getjobs.mobile;

import android.content.Context;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class WeChatNotifier {
    private WeChatNotifier() {
    }

    static void sendAsync(Context context, String title, String content) {
        Context appContext = context.getApplicationContext();
        new Thread(() -> send(appContext, title, content), "wechat-notifier").start();
    }

    private static void send(Context context, String title, String content) {
        AppSettings settings = new AppSettings(context);
        if (!settings.notifyEnabled() || settings.webhookUrl().isBlank()) return;
        HttpURLConnection connection = null;
        try {
            URL url = new URL(settings.webhookUrl());
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");

            JSONObject body = new JSONObject()
                    .put("msgtype", "markdown")
                    .put("markdown", new JSONObject()
                            .put("content", "### " + title + "\n" + content));
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            connection.getResponseCode();
        } catch (Exception ignored) {
            // Notification failure must never interrupt a job task.
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}

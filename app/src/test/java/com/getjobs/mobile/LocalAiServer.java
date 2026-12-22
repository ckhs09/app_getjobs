package com.getjobs.mobile;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Test-only localhost mock; no Android API and no remote connection. */
final class LocalAiServer implements AutoCloseable {
    private final ServerSocket socket;
    private volatile boolean closed;
    final AtomicInteger calls = new AtomicInteger();
    final AtomicInteger status = new AtomicInteger(200);
    final AtomicReference<String> response = new AtomicReference<>("{\"data\":[{\"id\":\"model-z\"},{\"id\":\"model-a\"}]}");
    final java.util.concurrent.ConcurrentLinkedQueue<String> queuedResponses = new java.util.concurrent.ConcurrentLinkedQueue<>();
    volatile String path = "", body = "", authorization = "";
    final String base;
    LocalAiServer() throws IOException {
        socket = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
        base = "http://127.0.0.1:" + socket.getLocalPort();
        Thread worker = new Thread(() -> {
            while (!closed) {
                try { Socket client = socket.accept(); serve(client); }
                catch (IOException ignored) { if (closed) return; }
            }
        }, "localhost-ai-test");
        worker.setDaemon(true); worker.start();
    }
    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); int ch;
        while ((ch = in.read()) != -1 && ch != '\n') if (ch != '\r') out.write(ch);
        return out.toString("UTF-8");
    }
    private void serve(Socket client) {
        try (Socket ignored = client) {
            client.setSoTimeout(3000); InputStream in = client.getInputStream();
            String request = line(in); if (request.isEmpty()) return;
            path = request.split(" ")[1]; int length = 0;
            for (String h; !(h = line(in)).isEmpty();) {
                int colon = h.indexOf(':'); if (colon < 0) continue;
                String k = h.substring(0, colon), v = h.substring(colon + 1).trim();
                if (k.equalsIgnoreCase("Content-Length")) length = Integer.parseInt(v);
                if (k.equalsIgnoreCase("Authorization")) authorization = v;
            }
            byte[] requestBody = new byte[length]; int offset = 0;
            while (offset < length) { int read = in.read(requestBody,offset,length-offset); if (read < 0) break; offset += read; }
            body = new String(requestBody,StandardCharsets.UTF_8); calls.incrementAndGet();
            if (path.contains("slow")) try { Thread.sleep(300); } catch (InterruptedException ignored2) {}
            String queued = queuedResponses.poll();
            byte[] data = (queued == null ? response.get() : queued).getBytes(StandardCharsets.UTF_8);
            String headers = "HTTP/1.1 " + status.get() + " Mock\r\nContent-Type: application/json\r\nContent-Length: " + data.length
                    + "\r\nConnection: close\r\n" + (status.get() == 302 ? "Location: " + base + "/other\r\n" : "") + "\r\n";
            OutputStream out = client.getOutputStream(); out.write(headers.getBytes(StandardCharsets.US_ASCII)); out.write(data); out.flush();
        } catch (IOException ignored) {}
    }
    @Override public void close() throws IOException { closed = true; socket.close(); }
}
package dev.deepak.webhook;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Local webhook inspector. Point any webhook sender at http://localhost:8080/hook/anything.
 * GET /requests lists what arrived, POST /replay/{id}?target=URL re-sends one to your local app.
 */
public class WebhookInspector {
    static final class Captured {
        final int id; final String time, method, path, body; final Map<String, String> headers;
        Captured(int id, String time, String method, String path, Map<String, String> headers, String body) {
            this.id = id; this.time = time; this.method = method; this.path = path; this.headers = headers; this.body = body;
        }
        int id() { return id; } String time() { return time; } String method() { return method; }
        String path() { return path; } Map<String, String> headers() { return headers; } String body() { return body; }
    }

    static final List<Captured> store = new CopyOnWriteArrayList<>();

    static final AtomicInteger nextId = new AtomicInteger(1);

    static String esc(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t"); }

    static String json(Captured c) {
        StringBuilder h = new StringBuilder("{");
        for (Map.Entry<String, String> e : c.headers().entrySet()) {
            if (h.length() > 1) h.append(',');
            h.append('"').append(esc(e.getKey())).append("\":\"").append(esc(e.getValue())).append('"');
        }
        h.append('}');
        return "{\"id\":" + c.id() + ",\"time\":\"" + c.time() + "\",\"method\":\"" + c.method() + "\",\"path\":\"" + esc(c.path())
                + "\",\"headers\":" + h + ",\"body\":\"" + esc(c.body()) + "\"}";
    }

    static void send(HttpExchange ex, int code, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream o = ex.getResponseBody()) { o.write(b); }
    }

    static String query(HttpExchange ex, String key) {
        String q = ex.getRequestURI().getRawQuery();
        if (q == null) return null;
        for (String p : q.split("&")) {
            String[] kv = p.split("=", 2);
            if (kv[0].equals(key) && kv.length == 2) return URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
        }
        return null;
    }

    public static HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/hook/", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, String> headers = new LinkedHashMap<>();
            ex.getRequestHeaders().forEach((k, v) -> headers.put(k, String.join(",", v)));
            Captured c = new Captured(nextId.getAndIncrement(), Instant.now().toString(), ex.getRequestMethod(), ex.getRequestURI().getPath(), headers, body);
            store.add(c);
            send(ex, 200, "{\"received\":" + c.id() + "}");
        });
        server.createContext("/requests", ex -> {
            if ("DELETE".equals(ex.getRequestMethod())) {
                // HttpServer contexts match prefixes. Only the collection can be cleared.
                if (!"/requests".equals(ex.getRequestURI().getRawPath())) {
                    send(ex, 404, "{\"error\":\"not found\"}");
                    return;
                }
                store.clear();
                ex.sendResponseHeaders(204, -1);
                ex.close();
                return;
            }
            StringBuilder b = new StringBuilder("[");
            for (Captured c : store) { if (b.length() > 1) b.append(','); b.append(json(c)); }
            send(ex, 200, b.append(']').toString());
        });
        server.createContext("/replay/", ex -> {
            try {
                int id = Integer.parseInt(ex.getRequestURI().getPath().substring("/replay/".length()));
                String target = query(ex, "target");
                Captured c = store.stream().filter(item -> item.id() == id).findFirst().orElse(null);
                if (target == null || c == null) { send(ex, 400, "{\"error\":\"need valid id and ?target=URL\"}"); return; }
                HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(target)).method(c.method(), HttpRequest.BodyPublishers.ofString(c.body()));
                String ct = c.headers().getOrDefault("Content-type", c.headers().get("Content-Type"));
                if (ct != null) rb.header("Content-Type", ct);
                HttpResponse<String> r = HttpClient.newHttpClient().send(rb.build(), HttpResponse.BodyHandlers.ofString());
                send(ex, 200, "{\"replayedTo\":\"" + esc(target) + "\",\"status\":" + r.statusCode() + "}");
            } catch (Exception e) {
                send(ex, 500, "{\"error\":\"" + esc(String.valueOf(e.getMessage())) + "\"}");
            }
        });
        server.start();
        return server;
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        start(port);
        System.out.println("Webhook inspector on http://localhost:" + port + "  (send to /hook/<anything>, list at /requests)");
    }
}

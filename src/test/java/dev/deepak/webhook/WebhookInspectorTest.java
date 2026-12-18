package dev.deepak.webhook;

import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.http.*;

public class WebhookInspectorTest {
    private static final HttpClient client = HttpClient.newHttpClient();

    private static String request(String method, String url, int status) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .method(method, HttpRequest.BodyPublishers.noBody()).build();
        HttpResponse<String> response = client.send(req, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != status) throw new AssertionError(method + " " + url + ": " + response);
        return response.body();
    }

    public static void main(String[] args) throws Exception {
        HttpServer server = WebhookInspector.start(0);
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        try {
            request("POST", base + "/hook/first", 200);
            request("POST", base + "/hook/second", 200);
            request("DELETE", base + "/requests/1", 404);
            String history = request("GET", base + "/requests", 200);
            if (!history.contains("/first") || !history.contains("/second")) throw new AssertionError(history);
            for (int i = 0; i < 2; i++) {
                if (!request("DELETE", base + "/requests", 204).isEmpty()) throw new AssertionError();
                if (!request("GET", base + "/requests", 200).equals("[]")) throw new AssertionError();
            }
            request("POST", base + "/hook/third", 200);
            request("POST", base + "/replay/1?target=http://127.0.0.1:1", 400);
            if (!request("GET", base + "/requests", 200).contains("/third")) throw new AssertionError();
        } finally {
            server.stop(0);
        }
    }
}

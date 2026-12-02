package org.example.proxy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.example.ui.RequestLog;
import org.example.ui.RequestLogManager;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ConfigProxyServer implements HttpHandler, AutoCloseable {

    private static final String LOG = "[ConfigProxy]";

    private final int port;
    private final Map<String, Integer> hostToPortMap = new HashMap<>();
    private final HttpClient httpClient;
    private HttpServer server;
    private ExecutorService executor;

    public ConfigProxyServer(int port, Map<Integer, String> portToHostMap) {
        this.port = port;
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        // Reverse the map for easy lookup: Host -> Port
        portToHostMap.forEach((localPort, host) -> {
            hostToPortMap.put(host.toLowerCase(), localPort);
            if (host.startsWith("feapp.")) {
                hostToPortMap.put(host.substring(6).toLowerCase(), localPort);
            }
        });
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this);
        // One virtual thread per request, so a slow upstream call doesn't block every other request.
        executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        server.start();
        System.out.println(LOG + " Started ClientConfig proxy on port " + port);
    }

    @Override
    public void close() {
        if (server != null) {
            server.stop(0);
            server = null;
            System.out.println(LOG + " Stopped ClientConfig proxy");
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    @Override
    public void handle(HttpExchange exchange) {
        RequestLog logEntry = null;
        try {
            String method = exchange.getRequestMethod();
            URI requestUri = exchange.getRequestURI();
            String pathAndQuery = requestUri.getRawPath();
            if (requestUri.getRawQuery() != null) {
                pathAndQuery += "?" + requestUri.getRawQuery();
            }

            String targetUrl = "https://clientconfig.rpg.riotgames.com" + pathAndQuery;
            System.out.println("\n" + LOG + " Intercepted request: " + method + " " + requestUri.getPath());

            byte[] requestBodyBytes = exchange.getRequestBody().readAllBytes();

            // Log to visualizer
            logEntry = new RequestLog("OUT", method, targetUrl);
            logEntry.setRequestHeaders(exchange.getRequestHeaders());
            if (requestBodyBytes.length > 0) {
                logEntry.setRequestBody(new String(requestBodyBytes, StandardCharsets.UTF_8));
            }
            RequestLogManager.getInstance().addLog(logEntry);

            // Send request to Riot ClientConfig API
            HttpResponse<byte[]> response = httpClient.send(
                    HttpProxySupport.buildUpstreamRequest(exchange, targetUrl, requestBodyBytes),
                    HttpResponse.BodyHandlers.ofByteArray());
            int statusCode = response.statusCode();
            byte[] responseBody = HttpProxySupport.decodeBody(response, LOG);

            System.out.println(LOG + " Riot Server responded with status code: " + statusCode);

            // If JSON response, modify config hosts and ports
            String contentType = response.headers().firstValue("Content-Type").orElse("");
            if (contentType.contains("json") && responseBody.length > 0) {
                try {
                    String jsonStr = new String(responseBody, StandardCharsets.UTF_8);

                    // 1. Modify specific JSON keys recursively (like lcds_host/lcds_port)
                    JSONObject json = new JSONObject(jsonStr);
                    modifyConfigJson(json);
                    String modifiedJsonStr = json.toString();

                    // 2. Scan for and proxy all HTTP/HTTPS API endpoints dynamically
                    modifiedJsonStr = UrlRewriter.rewriteUrls(modifiedJsonStr, LOG);

                    responseBody = modifiedJsonStr.getBytes(StandardCharsets.UTF_8);
                    System.out.println(LOG + " Modified JSON config response successfully.");
                } catch (Exception e) {
                    System.err.println(LOG + " Failed to parse/modify response JSON: " + e.getMessage());
                }
            }

            // Update log entry with response details (including modified JSON configs)
            logEntry.setStatusCode(statusCode);
            logEntry.setResponseHeaders(response.headers().map());
            if (responseBody.length > 0) {
                logEntry.setResponseBody(new String(responseBody, StandardCharsets.UTF_8));
            }
            RequestLogManager.getInstance().updateLog(logEntry);

            // Copy response headers to client, omitting headers that will be recalculated or no longer apply
            response.headers().map().forEach((key, values) -> {
                if (HttpProxySupport.isSkippedResponseHeader(key)) {
                    return;
                }
                for (String val : values) {
                    exchange.getResponseHeaders().add(key, val);
                }
            });

            HttpProxySupport.sendResponse(exchange, statusCode, responseBody);

        } catch (Exception e) {
            System.err.println(LOG + " Proxy error: " + e.getMessage());
            e.printStackTrace();
            if (logEntry != null) {
                logEntry.setStatusCode(502);
                logEntry.setResponseBody("Proxy error: " + e.getMessage());
                RequestLogManager.getInstance().updateLog(logEntry);
            }
            HttpProxySupport.sendBadGateway(exchange);
        }
    }

    /**
     * Recursively traverses and modifies JSON configurations, replacing known LCDS hosts and ports.
     */
    private void modifyConfigJson(JSONObject json) {
        Map<String, Object> replacements = new HashMap<>();

        for (String key : json.keySet()) {
            Object val = json.get(key);

            if (val instanceof JSONObject obj) {
                modifyConfigJson(obj);
            } else if (val instanceof JSONArray array) {
                modifyConfigJson(array);
            } else if (val instanceof String strVal) {
                // Identify if this key is a host setting for lcds
                if (key.endsWith("lcds_host")) {
                    String hostKey = strVal.toLowerCase();
                    Integer localPort = hostToPortMap.get(hostKey);
                    if (localPort != null) {
                        replacements.put(key, "127.0.0.1");

                        // Find matching port key and update it
                        String portKey = key.replace("lcds_host", "lcds_port");
                        if (json.has(portKey)) {
                            replacements.put(portKey, localPort);
                            System.out.println(LOG + " Remapped config: " + hostKey + " -> 127.0.0.1:" + localPort);
                        }
                    }
                }
            }
        }

        // Apply modifications
        replacements.forEach(json::put);
    }

    private void modifyConfigJson(JSONArray array) {
        for (int i = 0; i < array.length(); i++) {
            Object item = array.get(i);
            if (item instanceof JSONObject obj) {
                modifyConfigJson(obj);
            } else if (item instanceof JSONArray nested) {
                modifyConfigJson(nested);
            }
        }
    }
}

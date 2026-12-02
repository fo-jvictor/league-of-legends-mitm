package org.example.proxy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.example.ui.RequestLog;
import org.example.ui.RequestLogManager;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HttpReverseProxyServer implements HttpHandler, AutoCloseable {

    private final String targetHost;
    private final String logPrefix;
    private int port;
    private HttpServer server;
    private ExecutorService executor;
    private final HttpClient httpClient;
    private volatile boolean running = false;

    /**
     * @param port local port to listen on; 0 lets the OS pick a free one (read it back with {@link #getPort()}).
     */
    public HttpReverseProxyServer(String targetHost, int port) {
        this.targetHost = targetHost.endsWith("/") ? targetHost.substring(0, targetHost.length() - 1) : targetHost;
        this.logPrefix = "[HTTPProxy: " + this.targetHost + "]";
        this.port = port;
        // Force HTTP/1.1 to match Riot Client's version and prevent HTTP/2 framing mismatches
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public synchronized void start() throws IOException {
        if (running) return;

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        port = server.getAddress().getPort();
        server.createContext("/", this);
        // One virtual thread per request, so a slow upstream call doesn't block every other request.
        executor = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(executor);
        server.start();
        running = true;
        System.out.println("[HTTPProxy] Listening on http://127.0.0.1:" + port + " -> " + targetHost);
    }

    @Override
    public synchronized void close() {
        if (!running) return;

        running = false;
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        System.out.println("[HTTPProxy] Stopped proxy for " + targetHost);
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

            String targetUrl = targetHost + pathAndQuery;
            System.out.println("\n" + logPrefix + " Intercepted request: " + method + " " + pathAndQuery);

            byte[] requestBodyBytes = exchange.getRequestBody().readAllBytes();

            // Match & Replace: rewrite URL, headers (mutated in place) and body before forwarding.
            MatchReplaceEngine.Request mrRequest =
                    new MatchReplaceEngine.Request(targetUrl, exchange.getRequestHeaders(), requestBodyBytes);
            MatchReplaceEngine.getInstance().applyRequest(mrRequest, targetHost);
            targetUrl = mrRequest.url;
            requestBodyBytes = mrRequest.body;

            // Log to visualizer (reflects the request as actually sent, after Match & Replace)
            logEntry = new RequestLog("OUT", method, targetUrl);
            logEntry.setRequestHeaders(exchange.getRequestHeaders());
            if (requestBodyBytes.length > 0) {
                logEntry.setRequestBody(new String(requestBodyBytes, StandardCharsets.UTF_8));
            }
            if (mrRequest.modified) {
                logEntry.setMatchReplaceApplied(true);
            }
            RequestLogManager.getInstance().addLog(logEntry);

            // Log incoming headers for debugging
            if (targetHost.contains("authenticate")) {
                System.out.println("[HTTPProxy: Debug] Incoming Client Headers:");
                exchange.getRequestHeaders().forEach((k, v) -> System.out.println("  " + k + ": " + v));
            }

            // Log outgoing headers for debugging
            if (targetHost.contains("authenticate")) {
                System.out.println("[HTTPProxy: Debug] Outgoing Proxy Headers:");
                exchange.getRequestHeaders().forEach((key, values) -> {
                    if (HttpProxySupport.isSkippedRequestHeader(key)) {
                        return;
                    }
                    for (String val : values) {
                        System.out.println("  " + key + ": " + val);
                    }
                });
                System.out.println("  Accept-Encoding: gzip");
                if (requestBodyBytes.length > 0) {
                    System.out.println("[HTTPProxy: Debug] Outgoing Body: " + new String(requestBodyBytes, StandardCharsets.UTF_8));
                }
            }

            // Send request to target server
            HttpResponse<byte[]> response = httpClient.send(
                    HttpProxySupport.buildUpstreamRequest(exchange, targetUrl, requestBodyBytes),
                    HttpResponse.BodyHandlers.ofByteArray());
            int statusCode = response.statusCode();
            byte[] responseBody = HttpProxySupport.decodeBody(response, logPrefix);

            System.out.println(logPrefix + " Target server responded: " + statusCode);

            // Match & Replace on the response (headers copied into a mutable, case-insensitive map).
            Map<String, List<String>> responseHeaders = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            response.headers().map().forEach((key, values) -> responseHeaders.put(key, new ArrayList<>(values)));
            MatchReplaceEngine.Response mrResponse = new MatchReplaceEngine.Response(responseHeaders, responseBody);
            MatchReplaceEngine.getInstance().applyResponse(mrResponse, targetHost);
            responseBody = mrResponse.body;
            if (mrResponse.modified) {
                logEntry.setMatchReplaceApplied(true);
            }

            // Update log entry with response details (reflects Match & Replace)
            logEntry.setStatusCode(statusCode);
            logEntry.setResponseHeaders(responseHeaders);
            if (responseBody.length > 0) {
                logEntry.setResponseBody(new String(responseBody, StandardCharsets.UTF_8));
            }
            RequestLogManager.getInstance().updateLog(logEntry);

            // Print body log preview for JSON responses
            String contentType = response.headers().firstValue("Content-Type").orElse("");
            if (contentType.contains("json") && responseBody.length > 0) {
                String preview = new String(responseBody, 0, Math.min(responseBody.length, 500), StandardCharsets.UTF_8);
                System.out.println(logPrefix + " JSON Response Preview:\n" + preview);
            }

            // Copy response headers back to client (post Match & Replace)
            responseHeaders.forEach((key, values) -> {
                if (HttpProxySupport.isSkippedResponseHeader(key)) {
                    return;
                }
                for (String val : values) {
                    if (key.equalsIgnoreCase("Set-Cookie") || key.equalsIgnoreCase("Set-Cookie2")) {
                        exchange.getResponseHeaders().add(key, cleanSetCookieHeader(val));
                    } else {
                        exchange.getResponseHeaders().add(key, val);
                    }
                }
            });

            HttpProxySupport.sendResponse(exchange, statusCode, responseBody);

        } catch (Exception e) {
            System.err.println(logPrefix + " Error processing proxy request: " + e.getMessage());
            if (logEntry != null) {
                logEntry.setStatusCode(502);
                logEntry.setResponseBody("Error processing proxy request: " + e.getMessage());
                RequestLogManager.getInstance().updateLog(logEntry);
            }
            HttpProxySupport.sendBadGateway(exchange);
        }
    }

    /**
     * Cleans Set-Cookie headers by removing "Domain" and "Secure" directives.
     * This forces the local Riot Client to store cookies for 127.0.0.1 and send them back.
     */
    static String cleanSetCookieHeader(String val) {
        String[] parts = val.split(";");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            String trimmed = part.trim();
            String lower = trimmed.toLowerCase();
            if (lower.startsWith("domain=") || lower.equals("secure")) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(trimmed);
        }
        return sb.toString();
    }

    public int getPort() {
        return this.port;
    }
}

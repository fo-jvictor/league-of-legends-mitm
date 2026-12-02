package org.example.lifecycle;

import org.example.proxy.ConfigProxyServer;
import org.example.proxy.HttpReverseProxyServer;
import org.example.proxy.TunnelProxyServer;
import org.example.yaml.SystemYamlManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class ProxyLifecycleManager implements AutoCloseable {

    private static ProxyLifecycleManager instance;
    
    private final SystemYamlManager yamlManager;
    private ConfigProxyServer configProxyServer;
    private final List<TunnelProxyServer> tunnelProxies = new ArrayList<>();
    private final Map<String, HttpReverseProxyServer> dynamicHttpProxies = new ConcurrentHashMap<>();
    private final AtomicBoolean isCleanedUp = new AtomicBoolean(false);

    private ProxyLifecycleManager(SystemYamlManager yamlManager) {
        this.yamlManager = yamlManager;
    }


    public static synchronized ProxyLifecycleManager initialize(SystemYamlManager yamlManager) {
        if (instance != null) {
            instance.close();
        }
        instance = new ProxyLifecycleManager(yamlManager);
        return instance;
    }

    public static synchronized ProxyLifecycleManager getInstance() {
        return instance;
    }


    public synchronized void startConfigProxy(int port) throws Exception {
        if (configProxyServer != null) {
            throw new IllegalStateException("ConfigProxyServer is already running.");
        }
        try {
            configProxyServer = new ConfigProxyServer(port, yamlManager.getPortToHostMap());
            configProxyServer.start();
        } catch (Exception e) {
            configProxyServer = null;
            throw new IOException("Failed to start HTTP Config Proxy Server on port " + port 
                    + ". Check if the port is already in use by another process.", e);
        }
    }

    /**
     * Starts all TCP tunnel proxies.
     */
    public synchronized void startTunnelProxies() throws Exception {
        for (Map.Entry<Integer, String> entry : yamlManager.getPortToHostMap().entrySet()) {
            int port = entry.getKey();
            String host = entry.getValue();
            int remotePort = yamlManager.getRemotePort(port);

            TunnelProxyServer proxy = new TunnelProxyServer(port, host, remotePort);
            try {
                proxy.start();
                tunnelProxies.add(proxy);
            } catch (Exception e) {
                close();
                throw new IOException("Failed to start TCP Tunnel Proxy on port " + port 
                        + " mapped to " + host + ". Check if this port is already occupied.", e);
            }
        }
    }

    /**
     * Gets an existing HTTP reverse proxy port for the given target host,
     * or starts a new one dynamically if it doesn't exist yet.
     */
    public int getOrCreateProxyPort(String targetHostUrl) throws IOException {
        // Normalize host string (remove trailing slash and lowercase)
        String normalizedHost = targetHostUrl.trim();
        if (normalizedHost.endsWith("/")) {
            normalizedHost = normalizedHost.substring(0, normalizedHost.length() - 1);
        }

        // Check if proxy already exists
        HttpReverseProxyServer existing = dynamicHttpProxies.get(normalizedHost.toLowerCase());
        if (existing != null) {
            return existing.getPort();
        }

        // Lock to prevent duplicate proxy creation for the same host
        synchronized (dynamicHttpProxies) {
            existing = dynamicHttpProxies.get(normalizedHost.toLowerCase());
            if (existing != null) {
                return existing.getPort();
            }

            // Port 0: the OS assigns a free port atomically while binding (no check-then-bind race).
            HttpReverseProxyServer proxy = new HttpReverseProxyServer(normalizedHost, 0);
            try {
                proxy.start();
                dynamicHttpProxies.put(normalizedHost.toLowerCase(), proxy);
                return proxy.getPort();
            } catch (IOException e) {
                System.err.println("[LifecycleManager] Failed to start dynamic HTTP proxy for " + normalizedHost + ": " + e.getMessage());
                proxy.close();
                throw e;
            }
        }
    }


    /**
     * Shuts down all servers, sockets, thread pools, and restores config files.
     * This method is thread-safe and guaranteed to execute at most once.
     */
    @Override
    public void close() {
        if (!isCleanedUp.compareAndSet(false, true)) {
            // Already cleaned up, skip
            return;
        }

        System.out.println("[LifecycleManager] Initiating clean resource shutdown...");

        // 1. Close Config Proxy
        if (configProxyServer != null) {
            try {
                configProxyServer.close();
            } catch (Exception e) {
                System.err.println("[LifecycleManager] Error closing ConfigProxyServer: " + e.getMessage());
            }
            configProxyServer = null;
        }

        // 2. Close all dynamic HTTP proxies
        synchronized (dynamicHttpProxies) {
            for (Map.Entry<String, HttpReverseProxyServer> entry : dynamicHttpProxies.entrySet()) {
                try {
                    entry.getValue().close();
                } catch (Exception e) {
                    System.err.println("[LifecycleManager] Error closing dynamic proxy for " + entry.getKey() + ": " + e.getMessage());
                }
            }
            dynamicHttpProxies.clear();
        }

        // 3. Close all TCP Tunnel Proxies
        for (TunnelProxyServer proxy : tunnelProxies) {
            try {
                proxy.close();
            } catch (Exception e) {
                System.err.println("[LifecycleManager] Error closing TunnelProxyServer on port " 
                        + proxy.getLocalPort() + ": " + e.getMessage());
            }
        }
        tunnelProxies.clear();

        // 4. Restore League configuration
        if (yamlManager != null) {
            try {
                yamlManager.restore();
            } catch (Exception e) {
                System.err.println("[LifecycleManager] Error restoring system.yaml: " + e.getMessage());
            }
        }

        System.out.println("[LifecycleManager] Shutdown completed successfully. All local servers closed.");
    }

    public boolean isCleanedUp() {
        return isCleanedUp.get();
    }
}

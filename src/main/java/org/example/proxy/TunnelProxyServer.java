package org.example.proxy;

import java.io.IOException;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TunnelProxyServer implements Runnable, AutoCloseable {

    private final int localPort;
    private final String remoteHost;
    private final int remotePort;

    private ServerSocket serverSocket;
    private Thread serverThread;
    private volatile boolean running = false;

    private final ExecutorService connectionPool = Executors.newVirtualThreadPerTaskExecutor();

    /** Active connections only: each handler removes itself when it closes. */
    private final Set<TunnelConnectionHandler> handlers = ConcurrentHashMap.newKeySet();

    public TunnelProxyServer(int localPort, String remoteHost, int remotePort) {
        this.localPort = localPort;
        this.remoteHost = remoteHost;
        this.remotePort = remotePort;
    }

    public synchronized void start() throws IOException {
        if (running) return;

        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true); // Allow immediate binding even if port is in TIME_WAIT state
            serverSocket.bind(new InetSocketAddress("127.0.0.1", localPort));
        } catch (BindException e) {
            throw new BindException("Port " + localPort + " is already in use by another application. "
                    + "Please check if another proxy instance, LeagueClientDebugger, or Riot Client is already running.");
        }

        running = true;

        serverThread = new Thread(this, "ProxyServer-Port-" + localPort);
        serverThread.setDaemon(true); // Ensure server thread doesn't prevent JVM shutdown
        serverThread.start();
        System.out.println("[ProxyServer] Started proxy on local port " + localPort + " pointing to " + remoteHost + ":" + remotePort);
    }

    @Override
    public synchronized void close() {
        if (!running) return;

        running = false;

        // 1. Close Server Socket to stop accepting new connections
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException e) {
            System.err.println("[ProxyServer] Error closing server socket on port " + localPort + ": " + e.getMessage());
        }

        // 2. Close all active connection handlers (copy first: close() removes from the set)
        for (TunnelConnectionHandler handler : new ArrayList<>(handlers)) {
            try {
                handler.close();
            } catch (Exception e) {
                System.err.println("[ProxyServer] Error closing connection handler: " + e.getMessage());
            }
        }
        handlers.clear();

        // 3. Terminate thread pool
        connectionPool.shutdownNow();

        // 4. Interrupt server acceptor thread
        if (serverThread != null && serverThread.isAlive()) {
            serverThread.interrupt();
        }

        System.out.println("[ProxyServer] Closed proxy on local port " + localPort);
    }

    @Override
    public void run() {
        while (running && serverSocket != null && !serverSocket.isClosed()) {
            try {
                Socket clientSocket = serverSocket.accept();
                System.out.println("[ProxyServer] Accepted connection from client " + clientSocket.getRemoteSocketAddress() + " on port " + localPort);

                // The handler connects to the remote host itself, so accept() is never blocked by a slow remote.
                TunnelConnectionHandler handler = new TunnelConnectionHandler(
                        clientSocket, remoteHost, remotePort, handlers::remove);
                handlers.add(handler);
                connectionPool.execute(handler);

            } catch (IOException e) {
                if (running) {
                    System.err.println("[ProxyServer] Socket error on port " + localPort + ": " + e.getMessage());
                }
            }
        }
    }

    public int getLocalPort() {
        return localPort;
    }

    public String getRemoteHost() {
        return remoteHost;
    }

    public int getRemotePort() {
        return remotePort;
    }

    public boolean isRunning() {
        return running;
    }
}

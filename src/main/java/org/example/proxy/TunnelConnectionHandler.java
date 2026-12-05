package org.example.proxy;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.util.function.Consumer;

/**
 * Pipes one client connection to the remote host and back.
 * The remote connection is opened here (not in the accept loop), so a slow remote can't block new clients.
 */
public class TunnelConnectionHandler implements Runnable, AutoCloseable {

    private static final int CONNECT_TIMEOUT_MS = 10_000;

    private final Socket clientSocket;
    private final String remoteHost;
    private final int remotePort;
    private final Consumer<TunnelConnectionHandler> onClose;
    private final Socket serverSocket = new Socket();
    private volatile boolean closed = false;

    public TunnelConnectionHandler(Socket clientSocket, String remoteHost, int remotePort,
                                   Consumer<TunnelConnectionHandler> onClose) {
        this.clientSocket = clientSocket;
        this.remoteHost = remoteHost;
        this.remotePort = remotePort;
        this.onClose = onClose;
    }

    @Override
    public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
        }

        closeQuietly(clientSocket);
        closeQuietly(serverSocket);
        onClose.accept(this);
    }

    @Override
    public void run() {
        try {
            serverSocket.connect(new InetSocketAddress(remoteHost, remotePort), CONNECT_TIMEOUT_MS);
        } catch (IOException e) {
            System.err.println("[ConnectionHandler] Failed to connect to " + remoteHost + ":" + remotePort + ": " + e.getMessage());
            close();
            return;
        }

        Thread clientToServer = Thread.ofVirtual().name("Proxy-Client-To-Server")
                .start(() -> pipe(clientSocket, serverSocket, "Client -> Server"));
        try {
            // Server -> Client runs on the current thread.
            pipe(serverSocket, clientSocket, "Server -> Client");
            clientToServer.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            close();
        }
    }

    /**
     * Copies bytes from one socket to the other. When the source reaches EOF, half-closes the
     * destination's output so the peer sees the end of stream while the other direction keeps working.
     */
    private void pipe(Socket from, Socket to, String direction) {
        byte[] buffer = new byte[8192];
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            int bytesRead;
            while (!closed && (bytesRead = in.read(buffer)) != -1) {
                out.write(buffer, 0, bytesRead);
                out.flush();
            }
            if (!to.isClosed() && !to.isOutputShutdown()) {
                to.shutdownOutput();
            }
        } catch (SocketException e) {
            // Expected when the other side or close() tears the sockets down.
        } catch (IOException e) {
            if (!closed) {
                System.err.println("[ConnectionHandler] [" + direction + "] error: " + e.getMessage());
            }
        }
    }

    private static void closeQuietly(Socket socket) {
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
    }

    public boolean isClosed() {
        return closed;
    }
}

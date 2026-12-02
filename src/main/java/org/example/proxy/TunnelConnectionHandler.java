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

        System.out.println("[ConnectionHandler] Connection to " + remoteHost + ":" + remotePort + " closed.");
    }

    @Override
    public void run() {
        try {
            serverSocket.connect(new InetSocketAddress(remoteHost, remotePort), CONNECT_TIMEOUT_MS);
            System.out.println("[ConnectionHandler] Established connection to remote host " + remoteHost + ":" + remotePort);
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
        long total = 0;
        boolean firstPacket = true;

        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            int bytesRead;
            while (!closed && (bytesRead = in.read(buffer)) != -1) {
                out.write(buffer, 0, bytesRead);
                out.flush();
                total += bytesRead;

                if (firstPacket) {
                    firstPacket = false;
                    logFirstPacket(direction, buffer, bytesRead);
                }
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
        System.out.println("[ConnectionHandler] [" + direction + "] finished, " + total + " bytes transferred.");
    }

    private void logFirstPacket(String direction, byte[] data, int length) {
        StringBuilder sb = new StringBuilder();
        sb.append("[ConnectionHandler] [").append(direction).append("] First packet (").append(length).append(" bytes): ");

        // Detect TLS Handshake (0x16 0x03 0x01/0x03)
        if (length >= 3 && data[0] == 0x16 && data[1] == 0x03 && (data[2] == 0x01 || data[2] == 0x03)) {
            sb.append("[Detected TLS Handshake] ");
        }

        // Print hex representation of the first 16 bytes
        int previewLen = Math.min(length, 16);
        for (int i = 0; i < previewLen; i++) {
            sb.append(String.format("%02X ", data[i]));
        }
        if (length > previewLen) {
            sb.append("...");
        }

        System.out.println(sb);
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

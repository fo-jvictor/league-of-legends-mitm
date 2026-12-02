package org.example.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class RequestLogManager {

    public interface RequestLogListener {
        void onRequestAdded(RequestLog log);
        void onRequestUpdated(RequestLog log);
        void onLogsCleared();
    }

    public static final int MAX_LOGS = 1000;
    private static final RequestLogManager INSTANCE = new RequestLogManager();

    private final List<RequestLog> logs = Collections.synchronizedList(new ArrayList<>());
    private final List<RequestLogListener> listeners = new CopyOnWriteArrayList<>();
    private volatile boolean paused = false;

    private RequestLogManager() {
    }

    public static RequestLogManager getInstance() {
        return INSTANCE;
    }

    public void addListener(RequestLogListener listener) {
        listeners.add(listener);
    }

    public void removeListener(RequestLogListener listener) {
        listeners.remove(listener);
    }

    /** While paused, new requests are still proxied but not recorded. */
    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public void addLog(RequestLog log) {
        if (paused) {
            return;
        }
        synchronized (logs) {
            if (logs.size() >= MAX_LOGS) {
                logs.remove(0); // Remove oldest
            }
            logs.add(log);
        }

        // Notify listeners
        for (RequestLogListener listener : listeners) {
            try {
                listener.onRequestAdded(log);
            } catch (Exception e) {
                System.err.println("[RequestLogManager] Error notifying listener: " + e.getMessage());
            }
        }
    }

    public void updateLog(RequestLog log) {
        // The list holds the same object, so its fields are already updated. We just notify listeners.
        for (RequestLogListener listener : listeners) {
            try {
                listener.onRequestUpdated(log);
            } catch (Exception e) {
                System.err.println("[RequestLogManager] Error notifying listener: " + e.getMessage());
            }
        }
    }

    public List<RequestLog> getLogs() {
        synchronized (logs) {
            return new ArrayList<>(logs);
        }
    }

    public int size() {
        return logs.size();
    }

    public void clear() {
        logs.clear();
        for (RequestLogListener listener : listeners) {
            try {
                listener.onLogsCleared();
            } catch (Exception e) {
                System.err.println("[RequestLogManager] Error notifying listener of clear: " + e.getMessage());
            }
        }
    }
}

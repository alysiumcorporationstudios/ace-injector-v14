package com.nusantara.injector.adapter;

import com.nusantara.mdevz.logger.LogItem;
import com.nusantara.mdevz.logger.SkStatus;

/**
 * Compatibility adapter forwarding SkStatus log entries to registered UI listeners.
 */
public class LogsAdapter implements SkStatus.LogListener {
    public interface Listener {
        void onLogItem(LogItem item);
    }

    private final Listener listener;

    public LogsAdapter(Listener listener) {
        this.listener = listener;
    }

    @Override
    public void newLog(LogItem logItem) {
        if (listener != null && logItem != null) {
            listener.onLogItem(logItem);
        }
    }

    @Override
    public void onClear() {
    }
}

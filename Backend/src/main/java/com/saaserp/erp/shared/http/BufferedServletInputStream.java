package com.saaserp.erp.shared.http;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/** Replay of bytes already bounded by the caller's request boundary. */
public class BufferedServletInputStream extends ServletInputStream {
    private final ByteArrayInputStream input;
    public BufferedServletInputStream(byte[] body) { input = new ByteArrayInputStream(body); }
    @Override public int read() { return input.read(); }
    @Override public boolean isFinished() { return input.available() == 0; }
    @Override public boolean isReady() { return true; }
    @Override public void setReadListener(ReadListener listener) {
        if (listener == null) throw new IllegalArgumentException("Read listener is required");
        try {
            listener.onDataAvailable();
            if (isFinished()) listener.onAllDataRead();
        } catch (IOException failure) {
            listener.onError(failure);
        }
    }
}

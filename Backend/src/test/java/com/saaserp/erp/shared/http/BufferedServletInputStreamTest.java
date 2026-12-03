package com.saaserp.erp.shared.http;

import jakarta.servlet.ReadListener;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BufferedServletInputStreamTest {
    @Test void streamReplaysBytesAndSignalsCompletion() throws Exception {
        try (var input = new BufferedServletInputStream(new byte[]{42})) {
        var listener = mock(ReadListener.class);
        doAnswer(invocation->{assertThat(input.read()).isEqualTo(42);return null;}).when(listener).onDataAvailable();
        assertThat(input.isReady()).isTrue(); assertThat(input.isFinished()).isFalse();
        input.setReadListener(listener);
        verify(listener).onDataAvailable(); verify(listener).onAllDataRead();
        assertThat(input.read()).isEqualTo(-1); assertThat(input.isFinished()).isTrue();
        }
    }
    @Test void pendingBytesAndListenerFailuresPreserveBoundarySemantics() throws Exception {
        try (var input = new BufferedServletInputStream(new byte[]{42})) {
        var listener = mock(ReadListener.class);
        input.setReadListener(listener); verify(listener,never()).onAllDataRead();
        var failure = new IOException("synthetic listener failure");
        doThrow(failure).when(listener).onDataAvailable();
        input.setReadListener(listener); verify(listener).onError(failure);
        assertThatThrownBy(()->input.setReadListener(null)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}

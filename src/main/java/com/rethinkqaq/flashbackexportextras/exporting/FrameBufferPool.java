// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.exporting;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayDeque;

/** JVM-owned direct storage. A session never admits more than capacity() frames. */
public final class FrameBufferPool {
    public static final long BUDGET = 256L << 20;
    private final ArrayDeque<FloatBuffer> free = new ArrayDeque<>();
    private final int pixels, capacity;
    private final long frameBytes;

    public FrameBufferPool(int width, int height, int bytesPerPixel) {
        pixels = Math.multiplyExact(width, height);
        if (width <= 0 || height <= 0 || bytesPerPixel <= 0) throw new IllegalArgumentException();
        frameBytes = (long) pixels * bytesPerPixel;
        capacity = (int) Math.clamp(BUDGET / frameBytes, 1L, 4L);
    }

    public int capacity() { return capacity; }
    public long frameBytes() { return frameBytes; }

    public synchronized FloatBuffer acquire() {
        var buffer = free.pollFirst();
        return buffer == null ? ByteBuffer.allocateDirect(Math.multiplyExact(pixels, 4))
                .order(ByteOrder.nativeOrder()).asFloatBuffer() : buffer.clear();
    }

    public synchronized void release(FloatBuffer buffer) {
        if (buffer.capacity() != pixels || free.size() >= capacity) return;
        for (FloatBuffer existing : free) if (existing == buffer) return;
        free.addLast(buffer);
    }
}

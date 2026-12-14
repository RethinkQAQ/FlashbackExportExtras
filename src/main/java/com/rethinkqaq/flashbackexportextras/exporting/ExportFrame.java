// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.exporting;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

public record ExportFrame(long id, double timestamp, int width, int height, Color color,
                          DepthCaptureState.DepthFrame depth, Camera camera, FrameBufferPool pool)
        implements AutoCloseable {
    public record Camera(double x, double y, double z, float yaw, float pitch, float fov) {}
    public enum Encoding { SDR_ABGR8, LINEAR_RGBA16F }

    public static final class Color implements AutoCloseable {
        public final int[] pixels;
        public final ByteBuffer linear;
        public final Encoding encoding;
        private final AtomicBoolean released = new AtomicBoolean();

        public Color(int[] pixels, ByteBuffer linear) {
            if ((pixels == null) == (linear == null)) throw new IllegalArgumentException("Expected one color source");
            this.pixels = pixels;
            this.linear = linear;
            encoding = linear == null ? Encoding.SDR_ABGR8 : Encoding.LINEAR_RGBA16F;
        }

        private boolean release() {
            if (!released.compareAndSet(false, true)) return false;
            SceneLinearHdrCaptureState.release(linear);
            return true;
        }

        @Override public void close() { release(); }
    }

    @Override public void close() {
        if (color.release()) pool.release(depth.data);
    }
}

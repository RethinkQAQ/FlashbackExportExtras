// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.integration;

import com.moulberry.flashback.exporting.VideoWriter;
import com.rethinkqaq.flashbackexportextras.FlashbackExportExtras;
import com.rethinkqaq.flashbackexportextras.exporting.*;
import com.rethinkqaq.flashbackexportextras.gpu.GpuExportBackendFactory;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.function.Consumer;

/** Converts upstream frames into owned data. Only the render thread touches the coordinator. */
public final class ExrVideoWriter implements VideoWriter {
    private final ExportSession session;
    private final ExportRequest request;
    private final boolean linear;
    private final FrameBufferPool pool;
    private final FrameCoordinator<ExportFrame.Color> frames;
    private final SerialFrameWriter<ExportFrame> output;
    private final IdentityHashMap<Object, Long> downloads = new IdentityHashMap<>();
    private final HashMap<Long, ExportFrame.Camera> cameras = new HashMap<>();
    private int peak;
    private long backpressureWaitCount;
    private long backpressureWaitNanos;
    private long backpressureWaitMaxNanos;
    private boolean finished;

    public ExrVideoWriter(ExportSession session, boolean linear) {
        this(session, linear, FlashbackExportBridge.waitPump(session));
    }

    ExrVideoWriter(ExportSession session, boolean linear, Runnable waitPump) {
        this.session = session;
        this.request = session.request;
        this.linear = linear;
        pool = new FrameBufferPool(request.width(), request.height(), linear ? 12 : 8);
        frames = new FrameCoordinator<>(pool.capacity(), ExportFrame.Color::close);
        output = new SerialFrameWriter<>("flashbackexportextras-exr-writer", pool.capacity(),
                () -> new MultiLayerExrWriter(request.output(), request.width(), request.height(),
                        request.options().linearDepth(), linear, request.options().transparent(), request.options().compression()),
                ExportFrame::close, waitPump, session::cancelled);
    }

    public FrameBufferPool pool() { return pool; }

    public void beforeCapture(Runnable drainDownloads) {
        beforeCapture(drainDownloads, () -> GpuExportBackendFactory.get().flush());
    }

    void beforeCapture(Runnable drainDownloads, Runnable flushGpu) {
        output.check();
        drain();
        if (frames.captured() - output.written() >= pool.capacity()) {
            flushGpu.run();
            drain();
            //? if >=26.1 {
            long waitStart = System.nanoTime();
            boolean waited = false;
            while (frames.captured() - output.written() >= pool.capacity()) {
                output.waitStep(waitStart);
                // 26.x Flashback's draining path renders a separate "Capturing..." screen.
                // Poll completed downloads without entering that finalization UI.
                if (!linear) drainDownloads.run();
                drain();
                waited = true;
            }
            if (waited) {
                long elapsed = System.nanoTime() - waitStart;
                backpressureWaitCount++;
                backpressureWaitNanos += elapsed;
                backpressureWaitMaxNanos = Math.max(backpressureWaitMaxNanos, elapsed);
            }
            //?} else {
            if (!linear && frames.captured() != frames.submitted()) drainDownloads.run();
            drain();
            if (frames.captured() != frames.submitted())
                throw new IllegalStateException("Incomplete readback at frame " + frames.submitted());
            long start = System.nanoTime();
            while (frames.captured() - output.written() >= pool.capacity()) output.waitStep(start);
            //?}
        }
    }

    public void capture(long id, DownloadTag target, ExportFrame.Camera camera) {
        frames.capture(id);
        cameras.put(id, camera);
        peak = Math.max(peak, (int)(frames.captured() - output.written()));
        if (!linear) target.flashbackexportextras$onDownload(image -> downloads.put(image, id));
    }

    private long id(Object image, int width, int height) {
        Long id = downloads.remove(image);
        if (id == null || width != request.width() || height != request.height())
            throw new IllegalStateException("Unmatched EXR color download or invalid size");
        return id;
    }

    //? if >=26.1 {
    /*@Override public void encode(com.moulberry.flashback.exporting.ImageFrame image) {
        try (image) {
            if (!linear && !session.cancelled()) {
                long id = id(image, image.width, image.height);
                if (image.format != com.moulberry.flashback.exporting.ImageFrame.Format.RGBA_U8)
                    throw new IllegalArgumentException("Expected RGBA8 color download");
                int[] pixels = new int[image.width * image.height];
                org.lwjgl.system.MemoryUtil.memIntBuffer(image.pixels, pixels.length).get(pixels);
                frames.submit(id, new ExportFrame.Color(pixels, null));
            }
        }
        drain();
    }
    *///?} else {
    @Override public void encode(com.mojang.blaze3d.platform.NativeImage image, java.nio.FloatBuffer audio) {
        try (image) {
            if (!linear && !session.cancelled()) {
                long id = id(image, image.getWidth(), image.getHeight());
                //? if >=1.21.4 {
                /*int[] pixels = image.getPixelsABGR();
                *///?} else {
                int[] pixels = image.getPixelsRGBA();
                //?}
                frames.submit(id, new ExportFrame.Color(pixels, null));
            }
        }
        drain();
    }
    //?}

    private void drain() {
        if (session.cancelled()) return;
        output.check();
        while (frames.submitted() < frames.captured()) {
            long id = frames.submitted();
            if (DepthCaptureState.peek(id) == null) return;
            if (linear) {
                var hdr = SceneLinearHdrCaptureState.poll(id);
                if (hdr == null) return;
                frames.submit(id, new ExportFrame.Color(null, hdr.data));
            }
            if (!frames.ready()) return;
            var depth = DepthCaptureState.poll(id);
            output.submit(new ExportFrame(id, id / request.fps(), request.width(), request.height(),
                    frames.take(), depth, cameras.remove(id), pool));
        }
    }

    @Override
    //? if >=1.21.5 {
    /*public void finish(Consumer<String> status) {
    *///?} else {
    public void finish() {
    //?}
        if (finished || session.cancelled()) return;
        drain();
        output.finish();
        frames.verify(output.written());
        DepthCaptureState.verifyComplete(frames.submitted());
        if (!downloads.isEmpty() || !cameras.isEmpty())
            throw new IllegalStateException("Unmatched EXR data");
        if (linear) SceneLinearHdrCaptureState.verifyComplete(frames.captured(), frames.submitted());
        finished = true;
        FlashbackExportExtras.LOGGER.info("EXR captured={}, submitted={}, written={}, peakQueue={}, peakFrameBytes={}, "
                        + "backpressureWaits={}, backpressureWaitMs={}, backpressureWaitMaxMs={}",
                frames.captured(), frames.submitted(), output.written(), output.peak(), peak * pool.frameBytes(),
                backpressureWaitCount, backpressureWaitNanos / 1_000_000,
                backpressureWaitMaxNanos / 1_000_000);
    }

    @Override public void close() {
        output.close();
        frames.discard();
        downloads.clear();
        cameras.clear();
    }
}

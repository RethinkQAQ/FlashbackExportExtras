// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.integration;

import com.rethinkqaq.flashbackexportextras.FlashbackExportExtrasConfig.*;
import com.rethinkqaq.flashbackexportextras.exporting.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import static org.junit.jupiter.api.Assertions.*;

class ExrAdapterTest {
    @TempDir Path dir;

    @Test void delayedColorReadbacksKeepTheirCapturedId() throws Exception {
        var options = new ExportRequest.Options(ExportMode.EXR, "shot", ExrCompression.NONE,
                true, false, true, 1000, 203, false, CameraPathExporter.Format.GLB, false);
        var session = new ExportSession(new ExportRequest(dir, 3, 2, 24, 0, 2, options));
        try (var writer = new ExrVideoWriter(session, false, () -> {})) {
            DepthCaptureState.begin(writer.pool());
            var first = new AtomicReference<Consumer<Object>>();
            var second = new AtomicReference<Consumer<Object>>();
            for (int i = 0; i < 2; i++) {
                long id = DepthCaptureState.reserveExportFrameId();
                DepthCaptureState.markCaptureSubmitted(id);
                writer.capture(id, (i == 0 ? first : second)::set, new ExportFrame.Camera(i,0,0,0,0,70));
                DepthCaptureState.submit(new DepthCaptureState.DepthFrame(id, writer.pool().acquire(),
                        new ProjectionData(-1,0,0,1,true), DepthCaptureState.Encoding.STANDARD_NDC, "test"));
            }
            for (var callback : java.util.List.of(second, first)) {
                //? if >=26.1 {
                /*var image = new com.moulberry.flashback.exporting.ImageFrame(3, 2,
                        com.moulberry.flashback.exporting.ImageFrame.Format.RGBA_U8, true);
                callback.get().accept(image);
                writer.encode(image);
                *///?} else {
                var image = new com.mojang.blaze3d.platform.NativeImage(3, 2, true);
                callback.get().accept(image);
                writer.encode(image, null);
                //?}
                if (callback == second) assertFalse(Files.exists(dir.resolve("0000.exr")));
            }
            //? if >=1.21.5 {
            /*writer.finish(ignored -> {});
            *///?} else {
            writer.finish();
            //?}
            assertTrue(Files.size(dir.resolve("0000.exr")) > 0);
            assertTrue(Files.size(dir.resolve("0001.exr")) > 0);
        } finally {
            DepthCaptureState.reset();
        }
    }

    //? if >=26.1 {
    /*@Test void backpressurePollsColorReadbacksWithoutFinalDrain() throws Exception {
        var options = new ExportRequest.Options(ExportMode.EXR, "shot", ExrCompression.NONE,
                true, false, true, 1000, 203, false, CameraPathExporter.Format.GLB, false);
        var session = new ExportSession(new ExportRequest(dir, 3, 2, 24, 0, 4, options));
        var callbacks = new ArrayList<Consumer<Object>>();
        try (var writer = new ExrVideoWriter(session, false, () -> {})) {
            DepthCaptureState.begin(writer.pool());
            for (int i = 0; i < 4; i++) {
                long id = DepthCaptureState.reserveExportFrameId();
                DepthCaptureState.markCaptureSubmitted(id);
                writer.capture(id, callbacks::add, new ExportFrame.Camera(i, 0, 0, 0, 0, 70));
                DepthCaptureState.submit(new DepthCaptureState.DepthFrame(id, writer.pool().acquire(),
                        new ProjectionData(-1, 0, 0, 1, true), DepthCaptureState.Encoding.STANDARD_NDC, "test"));
            }

            var polls = new java.util.concurrent.atomic.AtomicInteger();
            writer.beforeCapture(() -> {
                if (polls.getAndIncrement() != 0) return;
                int index = 0;
                var image = new com.moulberry.flashback.exporting.ImageFrame(3, 2,
                        com.moulberry.flashback.exporting.ImageFrame.Format.RGBA_U8, true);
                callbacks.get(index).accept(image);
                writer.encode(image);
            }, () -> {});

            assertTrue(polls.get() > 0, "backpressure should poll completed colors");

            for (int index = 1; index < 4; index++) {
                var image = new com.moulberry.flashback.exporting.ImageFrame(3, 2,
                        com.moulberry.flashback.exporting.ImageFrame.Format.RGBA_U8, true);
                callbacks.get(index).accept(image);
                writer.encode(image);
            }
            writer.finish(ignored -> {});
            assertEquals(4, writerOutputCount(dir));
        } finally {
            DepthCaptureState.reset();
        }
    }
    *///?}

    private static long writerOutputCount(Path directory) throws java.io.IOException {
        try (var files = Files.list(directory)) {
            return files.filter(path -> path.getFileName().toString().endsWith(".exr")).count();
        }
    }
}

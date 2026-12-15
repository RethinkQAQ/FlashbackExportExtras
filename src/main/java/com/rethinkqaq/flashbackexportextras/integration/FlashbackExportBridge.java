// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.integration;

import com.moulberry.flashback.Flashback;
import com.moulberry.flashback.combo_options.VideoContainer;
import com.moulberry.flashback.configuration.FlashbackConfigV1;
//? if sdl {
/*import com.moulberry.flashback.utils.AsyncFileDialogs;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.rethinkqaq.flashbackexportextras.mixins.SdlEventHandlerAccessor;
*///?} else {
import com.moulberry.flashback.exporting.AsyncFileDialogs;
import org.lwjgl.glfw.GLFW;
//?}
import com.moulberry.flashback.exporting.ExportSettings;
import com.moulberry.flashback.state.EditorStateManager;
import com.rethinkqaq.flashbackexportextras.FlashbackExportExtras;
import com.rethinkqaq.flashbackexportextras.FlashbackExportExtrasConfig;
import com.rethinkqaq.flashbackexportextras.FlashbackExportExtrasConfig.ExportMode;
import com.rethinkqaq.flashbackexportextras.exporting.*;
import net.minecraft.client.Minecraft;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import com.rethinkqaq.flashbackexportextras.gpu.GpuExportBackendFactory;

/** Associate by identity, even for two identical jobs. Removed queue entries can be collected. */
public final class FlashbackExportBridge {
    private record Pending(WeakReference<ExportSettings> key, ExportRequest request) {}
    private static final ArrayList<Pending> pending = new ArrayList<>();
    private static final AtomicBoolean choosing = new AtomicBoolean();

    private static synchronized ExportSettings register(ExportSettings settings, ExportRequest.Options options) {
        pending.removeIf(entry -> entry.key.get() == null);
        Path output = settings.output();
        if (options.mode() == ExportMode.EXR) output = output.resolve(options.name());
        var request = new ExportRequest(output, settings.resolutionX(), settings.resolutionY(),
                settings.framerate(), settings.startTick(), settings.endTick(), options);
        pending.add(new Pending(new WeakReference<>(settings), request));
        return settings;
    }

    public static synchronized ExportSession take(ExportSettings settings) {
        for (var it = pending.iterator(); it.hasNext();) {
            Pending item = it.next();
            ExportSettings key = item.key.get();
            if (key == null || key == settings) it.remove();
            if (key == settings) return new ExportSession(item.request);
        }
        return null;
    }

    public static CompletableFuture<ExportSettings> choose(String job, FlashbackConfigV1 config, int[] ticks,
                                                          Supplier<CompletableFuture<ExportSettings>> upstream) {
        if (!choosing.compareAndSet(false, true)) return CompletableFuture.completedFuture(null);
        try {
            var prefs = FlashbackExportExtrasConfig.INSTANCE;
            if (prefs.getExportMode() == ExportMode.HDR10 && HdrExportState.isAvailable() && unsupportedHdr(config)) {
                choosing.set(false);
                return CompletableFuture.completedFuture(null);
            }
            String name = prefs.exrOutputName == null ? "" : prefs.exrOutputName.trim();
            if (name.isEmpty()) name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'_HH_mm"));
            name = name.replaceAll("[^A-Za-z0-9._-]", "_");
            if (name.equals(".") || name.equals("..")) name = "export";
            var options = new ExportRequest.Options(prefs.getExportMode(), name, prefs.getExrCompression(),
                    prefs.depthLinearizeWorldSpace, prefs.exrSceneLinearHdr,
                    prefs.exrTransparentBackground && EditorStateManager.getCurrent() != null
                            && !EditorStateManager.getCurrent().replayVisuals.renderSky, prefs.hdrPeakBrightness,
                    prefs.hdrPaperWhiteNits, prefs.exportCameraPath, prefs.getCameraExportFormat(), prefs.cameraPathRelativeOrigin)
                    .forRuntime(HdrExportState.isAvailable());
            var future = options.mode() == ExportMode.EXR ? exr(job, config, ticks, options) : upstream.get();
            return future.thenApply(settings -> settings == null ? null : register(settings, options))
                    .whenComplete((result, failure) -> {
                        choosing.set(false);
                        if (failure != null) FlashbackExportExtras.LOGGER.error("Export selection failed", failure);
                    });
        } catch (RuntimeException | Error failure) {
            choosing.set(false);
            throw failure;
        }
    }

    private static CompletableFuture<ExportSettings> exr(String job, FlashbackConfigV1 config, int[] ticks,
                                                         ExportRequest.Options options) {
        var editor = EditorStateManager.getCurrent();
        var player = Minecraft.getInstance().player;
        var replay = Flashback.getReplayServer();
        if (editor == null || player == null || replay == null) return CompletableFuture.completedFuture(null);
        var state = editor.copy();
        var input = config.internalExport;
        int total = replay.getTotalReplayTicks();
        var range = editor.getFirstAndLastTicksInTracks();
        boolean explicit = ticks[0] >= 0 && ticks[1] >= 0;
        int first = Math.clamp(explicit ? ticks[0] : range.start(), 0, total);
        int last = Math.clamp(explicit ? ticks[1] : range.end() <= first ? total : range.end(), first, total);
        int width = input.resolution[0], height = input.resolution[1];
        double fps = Math.max(1, input.framerate[0]);
        boolean reset = input.resetRng, noGui = input.noGui;
        var position = player.position();
        float yaw = player.getYRot(), pitch = player.getXRot();
        //? if >=26.1 {
        /*var projection = input.projection;
        float zoom = input.orthographicZoom[0];
        if (panorama(config)) return CompletableFuture.completedFuture(null);
        *///?}
        // PNG_SEQUENCE only specifies directory semantics to ExportJob. No video codec is involved.
        return AsyncFileDialogs.openFolderDialog(input.defaultExportPath).thenApply(folder -> {
            if (folder == null || folder.isBlank()) return null;
            return new ExportSettings(job, state, position, yaw, pitch, width, height, first, last,
                    //? if >=26.1 {
                    /*projection, zoom, fps, reset, false,
                    *///?} else {
                    fps, reset,
                    //?}
                    VideoContainer.PNG_SEQUENCE, null, null, 0, options.transparent(), false, noGui,
                    //? if <26.1 {
                    false,
                    //?}
                    false, null, Path.of(folder), "%04d");
        });
    }

    /** Keep the cancel key and pending readbacks responsive under disk backpressure. */
    public static Runnable waitPump(ExportSession session) {
        return new Runnable() {
            private long pressed;
            @Override public void run() {
                //? if sdl {
                /*var client = (SdlEventHandlerAccessor) Minecraft.getInstance();
                RenderSystem.pollEvents(client.flashbackexportextras$events());
                boolean escape = InputConstants.isKeyDown(InputConstants.KEY_ESCAPE);
                *///?} else {
                //? if >=26.1 {
                /*com.mojang.blaze3d.systems.RenderSystem.pollEvents();
                long window = Minecraft.getInstance().getWindow().handle();
                *///?} else {
                GLFW.glfwPollEvents();
                long window = GLFW.glfwGetCurrentContext();
                //?}
                boolean escape = window != 0L && GLFW.glfwGetKey(window, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
                //?}
                GpuExportBackendFactory.endFrameOnRenderThread();
                if (!escape) {
                    pressed = 0;
                    return;
                }
                long now = System.nanoTime();
                if (pressed == 0) pressed = now;
                if (now - pressed >= 3_000_000_000L) session.cancel();
            }
        };
    }

    public static ProjectionData projection() {
        var matrix = com.moulberry.flashback.editor.ui.ReplayUI.lastProjectionMatrix;
        if (matrix == null) throw new IllegalStateException("Missing world projection");
        //? if >=26.2 {
        /*boolean zeroToOne = com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        *///?} else if >=26.1 {
        /*boolean zeroToOne = com.mojang.blaze3d.systems.RenderSystem.getDevice().isZZeroToOne();
        *///?} else {
        boolean zeroToOne = false;
        //?}
        return new ProjectionData(matrix.m22(), matrix.m23(), matrix.m32(), matrix.m33(), zeroToOne);
    }

    public static boolean unsupportedHdr(FlashbackConfigV1 config) {
        var input = config.internalExport;
        //? if >=26.1 {
        /*if (input.depthMap || panorama(config) || input.container.isImageSequence()) return true;
        *///?}
        return input.ssaa || input.container == VideoContainer.PNG_SEQUENCE;
    }

    public static boolean panorama(FlashbackConfigV1 config) {
        //? if >=26.1 {
        /*return switch (config.internalExport.projection) {
            case CUBE_MAP, EQUIRECTANGULAR -> true;
            default -> false;
        };
        *///?} else {
        return false;
        //?}
    }
}

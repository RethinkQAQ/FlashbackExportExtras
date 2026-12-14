/*
 * Flashback Export Extras
 * Copyright (C) RethinkQAQ
 *
 * This file is part of Flashback Export Extras.
 *
 * Flashback Export Extras is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Flashback Export Extras is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser
 * General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License along
 * with Flashback Export Extras. If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: LGPL-3.0-or-later
 */
package com.rethinkqaq.flashbackexportextras.mixins;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.moulberry.flashback.exporting.*;
/*? if >=26.1 {*/
/*import com.moulberry.flashback.exporting.ImageFrame;
*//*?}*/
import com.rethinkqaq.flashbackexportextras.integration.FlashbackExportBridge;
import com.rethinkqaq.flashbackexportextras.integration.DownloadTag;
import com.rethinkqaq.flashbackexportextras.integration.ExrVideoWriter;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.rethinkqaq.flashbackexportextras.FlashbackExportExtrasConfig.ExportMode;
import com.rethinkqaq.flashbackexportextras.FlashbackExportExtras;
import com.rethinkqaq.flashbackexportextras.exporting.*;
import com.rethinkqaq.flashbackexportextras.gpu.GpuExportBackendFactory;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
/*? if >=26.1 {*/
/*import org.spongepowered.asm.mixin.injection.Coerce;
*//*?}*/
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.file.Path;

@Mixin(value = ExportJob.class, remap = false)
public class MixinExportJob {

    @Unique private ExportSession feeSession;
    @Unique private ExrVideoWriter feeExr;
    @Shadow private void submitDownloadedFrames(VideoWriter writer, SaveableFramebufferQueue downloader,
                                               boolean drain) { throw new AssertionError(); }
    @Shadow private int writtenFrames;

    //? if >=1.21.5 {
    /*@Inject(method = "finishFrameNormal", at = @At("RETURN"), remap = false)
    *///?} else {
    @Inject(method = "finishFrame", at = @At("RETURN"), remap = false)
    //?}
    private void flashbackexportextras$observeCancel(CallbackInfoReturnable<Boolean> result) {
        if (feeSession != null && Boolean.TRUE.equals(result.getReturnValue())) feeSession.cancel();
        if (feeFramePending) {
            flashbackexportextras$recordCameraFrame();
            feeFramePending = false;
        }
    }

    @Shadow
    private ExportSettings settings;

    @Unique private boolean feeFramePending;

    @Unique
    private CameraPathExporter cameraExporter;

    @Unique
    private boolean isExrMode;

    @Unique
    private boolean isExrSceneLinearHdr;

    @Unique
    private boolean isHdrMode;

    @Unique
    private boolean flashbackexportextras_sessionActive;

    /**
     * The next EXR color download must consume the depth frame reserved for
     * the same Flashback output frame.  This counter is local to the export
     * session and deliberately independent from the asynchronous queue size.
     */
    @Unique
    private long flashbackexportextras_nextDepthColorFrameId;

    /*? if hdr {*/
    @Unique
    private HdrVideoWriter hdrWriterRef;

    @Unique
    private long flashbackexportextras_hdrCaptureFrameCount;
    /*?}*/

    // === Redirect createVideoWriter ===

    /*? if >=26.1 {*/
    /*@WrapOperation(method = "run",
            at = @At(value = "INVOKE",
                    target = "Lcom/moulberry/flashback/exporting/ExportJob;createVideoWriter(Lcom/moulberry/flashback/exporting/ExportSettings;Lcom/moulberry/flashback/exporting/ExportJob$TempFileInfo;)Lcom/moulberry/flashback/exporting/VideoWriter;"),
            remap = false)
    private VideoWriter redirectCreateWriter(ExportSettings settings, @Coerce Object tempFileInfo, Operation<VideoWriter> original) throws IOException {
        String tempFileName = tempFileInfo == null ? null
                : ((ExportJobTempFileInfoAccess) tempFileInfo).flashbackexportextras$getName();
        VideoWriter writer = flashbackexportextras$createWriter(settings, tempFileName);
        return writer != null ? writer : original.call(settings, tempFileInfo);
    }
    *//*?} else {*/
    @WrapOperation(method = "run",
            at = @At(value = "INVOKE",
                    target = "Lcom/moulberry/flashback/exporting/ExportJob;createVideoWriter(Lcom/moulberry/flashback/exporting/ExportSettings;Ljava/lang/String;)Lcom/moulberry/flashback/exporting/VideoWriter;"),
            remap = false)
    private VideoWriter redirectCreateWriter(ExportSettings settings, String tempFileName, Operation<VideoWriter> original) throws IOException {
        VideoWriter writer = flashbackexportextras$createWriter(settings, tempFileName);
        return writer != null ? writer : original.call(settings, tempFileName);
    }
    /*?}*/

    @Unique
    private VideoWriter flashbackexportextras$createWriter(ExportSettings settings, String tempFileName) throws IOException {
        FlashbackExportExtras.LOGGER.info(
                "ExportJob creating writer: output={}, container={}, resolution={}x{}, temp={}",
                settings.output(), settings.container(), settings.resolutionX(), settings.resolutionY(), tempFileName);
        feeSession = FlashbackExportBridge.take(settings);
        if (feeSession == null) return null;
        flashbackexportextras$configureExportModes();
        if (isExrMode && feeSession.request.options().sceneLinear() && !isExrSceneLinearHdr) {
            FlashbackExportExtras.LOGGER.warn(
                    "Scene-linear HDR EXR is unavailable in this runtime; exporting standard SDR color");
        }
        if (isExrMode) {
            Path outputDir = feeSession.request.output();
            FlashbackExportExtras.LOGGER.info("OpenEXR frame output directory: {}", outputDir);
            feeExr = new ExrVideoWriter(feeSession, isExrSceneLinearHdr);
            return feeExr;
        }
        /*? if hdr {*/
        if (isHdrMode) {
            Path tempPath = java.nio.file.Path.of(tempFileName);
            int w = settings.resolutionX();
            int h = settings.resolutionY();
            FlashbackExportExtras.LOGGER.info("HDR export temporary path: {}, final path: {}", tempPath, settings.output());
            int bitrate = settings.bitrate() > 0
                    ? settings.bitrate()
                    : Math.min(288_000_000,
                            5_000 + (int) Math.ceil(w * (double) h * settings.framerate()));
            hdrWriterRef = new HdrVideoWriter(tempPath, w, h, settings.framerate(), bitrate);
            return hdrWriterRef;
        }
        /*?}*/
        return null;
    }

    @Unique
    private void flashbackexportextras$configureExportModes() {
        /*? if hdr {*/
        isHdrMode = feeSession.request.options().mode() == ExportMode.HDR10
                && HdrExportState.isAvailable() && GpuExportBackendFactory.get().supportsHdr();
        /*?} else {*/
        /*isHdrMode = false;
        *//*?}*/
        isExrMode = feeSession.request.options().mode() == ExportMode.EXR;
        isExrSceneLinearHdr = isExrMode && feeSession.request.options().sceneLinear()
                && HdrExportState.isAvailable()
                && GpuExportBackendFactory.get().supportsSceneLinearHdr();
    }

    // === doExport HEAD ===

    @Inject(method = "doExport", at = @At("HEAD"), remap = false)
    private void onDoExportStart(VideoWriter videoWriter, SaveableFramebufferQueue downloader,
                                  CallbackInfo ci) {
        FlashbackExportExtras.LOGGER.info("ExportJob doExport started: writer={}",
                videoWriter == null ? "null" : videoWriter.getClass().getName());
        if (feeSession == null) return;
        feeSession.start();
        flashbackexportextras_sessionActive = true;
        flashbackexportextras_nextDepthColorFrameId = 0L;
        DepthCaptureState.reset();
        SceneLinearHdrCaptureState.reset();
        /*? if hdr {*/
        HdrVideoCaptureState.reset();
        flashbackexportextras_hdrCaptureFrameCount = 0L;
        /*?}*/

        ExportJob self = (ExportJob) (Object) this;

        if (isExrMode) {
            DepthCaptureState.width = self.getWidth();
            DepthCaptureState.height = self.getHeight();
            DepthCaptureState.begin(feeExr.pool());
        }

        /*? if hdr {*/
        if (isHdrMode) {
            int w = self.getWidth();
            int h = self.getHeight();
            HdrExportState.width = w;
            HdrExportState.height = h;
            HdrExportState.setPeakBrightness((float) feeSession.request.options().peakNits());
            HdrExportState.activate();
            FlashbackExportExtras.LOGGER.info("HDR export: {}x{} peak={}nits", w, h, HdrExportState.getPeakBrightness());
        }
        /*?}*/

        if (feeSession.request.options().camera()) {
            float aspectRatio = (float) settings.resolutionX() / (float) settings.resolutionY();
            cameraExporter = new CameraPathExporter(aspectRatio, settings.framerate(),
                    feeSession.request.options().relative());
        }
    }

    // === Reserve a depth frame before Flashback renders it ===

    @Redirect(method = "doExport",
            at = @At(value = "INVOKE",
                    target = "Lcom/moulberry/flashback/exporting/SaveableFramebufferQueue;take()Lcom/moulberry/flashback/exporting/SaveableFramebuffer;"),
            remap = false)
    private SaveableFramebuffer flashbackexportextras$reserveDepthFrame(
            SaveableFramebufferQueue downloader) {
        if (isExrMode) feeExr.beforeCapture(() -> submitDownloadedFrames(feeExr, downloader, true));
        SaveableFramebuffer framebuffer = downloader.take();
        feeFramePending = cameraExporter != null;
        if (isExrMode) {
            long frameId = DepthCaptureState.reserveExportFrameId();
            FlashbackExportExtras.LOGGER.debug("Reserved depth capture frame {}", frameId);
        }
        return framebuffer;
    }

    // === Start color download after the matching depth capture ===

    @Redirect(method = "doExport",
            at = @At(value = "INVOKE",
                    target = "Lcom/moulberry/flashback/exporting/SaveableFramebufferQueue;startDownload(Lcom/mojang/blaze3d/pipeline/RenderTarget;Lcom/moulberry/flashback/exporting/SaveableFramebuffer;Z)V"),
            remap = false)
    private void flashbackexportextras$captureAndStartDownload(SaveableFramebufferQueue downloader,
                                                        RenderTarget target,
                                                        SaveableFramebuffer framebuffer,
                                                        boolean flag) {
        if (isExrMode) {
            long frameId = DepthCaptureState.submittedCaptureFrameId();
            if (frameId != flashbackexportextras_nextDepthColorFrameId
                    || !DepthCaptureState.wasCaptureSubmitted(frameId)) {
                throw new IllegalStateException("No matching depth capture completed before color download: "
                        + "expected=" + flashbackexportextras_nextDepthColorFrameId + ", actual=" + frameId);
            }
            feeExr.capture(frameId, (DownloadTag) (Object) framebuffer, new ExportFrame.Camera(
                    DepthCaptureState.camX, DepthCaptureState.camY, DepthCaptureState.camZ,
                    DepthCaptureState.camYaw, DepthCaptureState.camPitch, DepthCaptureState.keyframeTargetFov));
            if (isExrSceneLinearHdr) {
                GpuExportBackendFactory.get().captureSceneLinearHdr(
                        target, target.width, target.height, frameId);
            }
        }
        flashbackexportextras$captureHdrBeforeDownload(target);
        downloader.startDownload(target, framebuffer, flag);
        if (isExrMode) {
            flashbackexportextras_nextDepthColorFrameId++;
        }
    }

    /** HDR capture shares the depth redirect so the two injectors cannot consume the same invocation. */
    @Unique
    private void flashbackexportextras$captureHdrBeforeDownload(RenderTarget target) {
        /*? if hdr {*/
        if (!isHdrMode) return;
        if (target == null) return;

        float peak = HdrExportState.getPeakBrightness();
        long frameId = flashbackexportextras_hdrCaptureFrameCount++;
        GpuExportBackendFactory.get().captureHdr(
                target, target.width, target.height, peak, frameId);
        flashbackexportextras$drainHdrFrames();

        // Step 1: Color transform — scRGB-nl → BT.2020 + PQ

        /*?}*/
    }

    @Unique
    private void flashbackexportextras$drainHdrFrames() {
        /*? if hdr {*/
        while (hdrWriterRef != null) {
            HdrVideoCaptureState.Frame frame =
                    HdrVideoCaptureState.poll(hdrWriterRef.getFrameCount());
            if (frame == null) break;
            hdrWriterRef.addHdrFrame(frame.frameId, frame.data);
        }
        /*?}*/
    }

    //? if >=1.21.5 {
    /*@Inject(method = "doExport",
            at = @At(value = "INVOKE",
                    target = "Lcom/moulberry/flashback/exporting/VideoWriter;finish(Ljava/util/function/Consumer;)V"),
            remap = false)
    private void flashbackexportextras$flushGpuBeforeFinish(VideoWriter videoWriter,
                                                     SaveableFramebufferQueue downloader,
                                                     CallbackInfo ci) {
        flashbackexportextrasFlushGpuReadback();
    }
    *///?} else {
    @Inject(method = "doExport",
            at = @At(value = "INVOKE",
                    target = "Lcom/moulberry/flashback/exporting/VideoWriter;finish()V"),
            remap = false)
    private void flashbackexportextras$flushGpuBeforeFinish(VideoWriter videoWriter,
                                                     SaveableFramebufferQueue downloader,
                                                     CallbackInfo ci) {
        flashbackexportextrasFlushGpuReadback();
    }
    //?}

    @Unique
    private void flashbackexportextrasFlushGpuReadback() {
        if (feeSession != null) feeSession.drain();
        if (!isExrMode && !isHdrMode) return;
        FlashbackExportExtras.LOGGER.info("Export GPU flush started: exr={}, hdr={}", isExrMode, isHdrMode);
        GpuExportBackendFactory.get().flush();
        /*? if hdr {*/
        if (isHdrMode) {
            flashbackexportextras$drainHdrFrames();
            long written = hdrWriterRef == null ? 0L : hdrWriterRef.getFrameCount();
            HdrVideoCaptureState.verifyComplete(flashbackexportextras_hdrCaptureFrameCount, written);
        }
        /*?}*/
        FlashbackExportExtras.LOGGER.info("Export GPU flush completed");
    }

    // Sample once per output, including upstream depth-only exports.

    @Unique
    private void flashbackexportextras$recordCameraFrame() {
        if (cameraExporter == null) return;
        Vec3 pos = new Vec3(DepthCaptureState.camX, DepthCaptureState.camY, DepthCaptureState.camZ);
        cameraExporter.recordFrame(pos, DepthCaptureState.camYaw, DepthCaptureState.camPitch,
                DepthCaptureState.keyframeTargetFov);
    }

    // === Redirect VideoWriter.encode ===

    /*? if >=26.1 {*/
    /*@Redirect(method = "submitDownloadedFrames",
            at = @At(value = "INVOKE",
                    target = "Lcom/moulberry/flashback/exporting/VideoWriter;encode(Lcom/moulberry/flashback/exporting/ImageFrame;)V"),
            remap = false)
    private void onVideoEncode(VideoWriter videoWriter, ImageFrame frame) {
        if (isHdrMode) {
            // HDR frames arrive through the asynchronous GPU readback stream;
            // release Flashback's normal SDR frame immediately.
            frame.close();
        } else {
            videoWriter.encode(frame);
        }
    }
    *//*?}*/

    //? if <26.1 {
    @Redirect(method = "submitDownloadedFrames",
            at = @At(value = "INVOKE",
                    target = "Lcom/moulberry/flashback/exporting/VideoWriter;encode(Lcom/mojang/blaze3d/platform/NativeImage;Ljava/nio/FloatBuffer;)V"),
            remap = false)
    private void onVideoEncode(VideoWriter videoWriter, NativeImage image, FloatBuffer audioBuffer) {
        if (isHdrMode) {
            // Normal pipeline's NativeImage is unused in HDR mode.
            image.close();
        } else {
            videoWriter.encode(image, audioBuffer);
        }
    }
    //?}

    // === Export session finalization ===

    @WrapMethod(method = "run", remap = false)
    private void flashbackexportextras$runExportSession(Operation<Void> original) {
        boolean completed = false;
        try {
            original.call();
            completed = feeSession != null && feeSession.state() == ExportSession.State.DRAINING;
        } finally {
            flashbackexportextras$finishExportSession(completed);
        }
    }

    // Flashback catches a failed move and reports the temporary location instead.
    @WrapOperation(method = "run", at = @At(value = "INVOKE",
            target = "Ljava/nio/file/Files;move(Ljava/nio/file/Path;Ljava/nio/file/Path;[Ljava/nio/file/CopyOption;)Ljava/nio/file/Path;"),
            remap = false)
    private Path flashbackexportextras$publish(Path from, Path to, java.nio.file.CopyOption[] options,
                                               Operation<Path> original) {
        boolean published = false;
        try {
            Path result = original.call(from, to, options);
            published = true;
            return result;
        } finally {
            if (!published && feeSession != null) feeSession.fail();
        }
    }

    @Unique
    private void flashbackexportextras$finishExportSession(boolean completed) {
        if (!flashbackexportextras_sessionActive) return;
        FlashbackExportExtras.LOGGER.info("Export session cleanup started: completed={}", completed);
        if (!completed) feeSession.fail();
        RuntimeException cameraExportFailure = null;
        if (completed && cameraExporter != null && writtenFrames > 0) {
            try {
                if (cameraExporter.getFrameCount() != writtenFrames)
                    throw new IOException("Camera samples " + cameraExporter.getFrameCount() + " != " + writtenFrames);
                Path output = feeSession.request.output();
                var cameraFormat = feeSession.request.options().format();
                Path cameraPath = cameraExporter.finish(CameraPathExporter.sibling(
                        output, isExrMode || java.nio.file.Files.isDirectory(output), cameraFormat), cameraFormat);
                FlashbackExportExtras.LOGGER.info("Camera path ({}) : {} frames → {}", cameraFormat,
                        cameraExporter.getFrameCount(), cameraPath);
            } catch (Exception e) {
                FlashbackExportExtras.LOGGER.error("Failed to finalize camera path", e);
                cameraExportFailure = new IllegalStateException("Failed to export selected camera path", e);
            }
        }

        flashbackexportextras$cleanupStep("HDR export state", () -> {
            /*? if hdr {*/
            HdrExportState.deactivate();
            /*?}*/
        });
        flashbackexportextras$cleanupStep("depth frame state", DepthCaptureState::reset);
        flashbackexportextras$cleanupStep("scene-linear HDR frame state", SceneLinearHdrCaptureState::reset);
        flashbackexportextras$cleanupStep("HDR10 frame state", () -> {
            /*? if hdr {*/
            HdrVideoCaptureState.reset();
            flashbackexportextras_hdrCaptureFrameCount = 0L;
            /*?}*/
        });
        flashbackexportextras$cleanupStep("GPU backend", GpuExportBackendFactory::reset);
        feeExr = null;
        cameraExporter = null;
        isExrMode = false;
        isExrSceneLinearHdr = false;
        isHdrMode = false;
        flashbackexportextras_nextDepthColorFrameId = 0L;
        /*? if hdr {*/
        hdrWriterRef = null;
        /*?}*/
        flashbackexportextras_sessionActive = false;
        FlashbackExportExtras.LOGGER.info("Export session cleanup completed");
        if (cameraExportFailure != null) {
            feeSession.fail();
            throw cameraExportFailure;
        }
        if (completed) feeSession.complete();
    }

    @Unique
    private void flashbackexportextras$cleanupStep(String name, Runnable cleanup) {
        try {
            cleanup.run();
        } catch (Throwable e) {
            FlashbackExportExtras.LOGGER.error("Export cleanup step failed: {}", name, e);
        }
    }
}

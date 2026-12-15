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
package com.rethinkqaq.flashbackexportextras.exporting;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** Sequential PQ/BT.2020 pipe. The output thread owns the stream and child lifecycle. */
public final class FfmpegWriter implements FrameWriter<ByteBuffer> {
    private final Process process;
    private final OutputStream stdin;
    private final byte[] bytes;
    private final long timeoutMillis;

    public static ProcessBuilder command(Path output, int width, int height, double framerate, int bitrate) {
        String outputStr = output.toAbsolutePath().toString();
        return new ProcessBuilder(
            "ffmpeg",
            "-y",
            "-f", "rawvideo",
            "-pixel_format", "rgba64",
            "-video_size", width + "x" + height,
            "-framerate", Double.toString(framerate),
            "-i", "pipe:0",
            "-c:v", "libx265",
            "-preset", "medium",
            "-b:v", String.valueOf(bitrate),
            "-minrate", String.valueOf(bitrate),
            "-maxrate", String.valueOf(bitrate),
            "-bufsize", String.valueOf(bitrate),
            "-pix_fmt", "yuv420p10le",
            "-color_primaries", "bt2020",
            "-color_trc", "smpte2084",
            "-colorspace", "bt2020nc",
            "-color_range", "pc",
            "-x265-params", "hdr-opt=1:repeat-headers=1:colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc"
                    + ":nal-hrd=cbr:vbv-maxrate=" + Math.max(1, bitrate / 1000)
                    + ":vbv-bufsize=" + Math.max(1, bitrate / 1000)
                    + ":filler=1",
            outputStr
        ).redirectError(ProcessBuilder.Redirect.INHERIT);
    }

    public FfmpegWriter(Path path, int width, int height, double fps, int bitrate) throws IOException {
        this(start(path, width, height, fps, bitrate), Math.multiplyExact(width * height, 8), 60_000);
    }

    private static Process start(Path path, int width, int height, double fps, int bitrate) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        return command(path, width, height, fps, bitrate).start();
    }

    FfmpegWriter(Process process, int size, long timeoutMillis) {
        this.process = process;
        stdin = process.getOutputStream();
        this.bytes = new byte[size];
        this.timeoutMillis = timeoutMillis;
    }

    @Override public void write(ByteBuffer frame) throws IOException {
        if (frame.remaining() != bytes.length) throw new IOException("Invalid HDR frame size");
        frame.get(bytes);
        stdin.write(bytes);
    }

    @Override public void finish() throws IOException {
        stdin.close();
        try {
            if (!process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)) throw new IOException("FFmpeg exit timeout");
            if (process.exitValue() != 0) throw new IOException("FFmpeg exited with code " + process.exitValue());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted waiting for FFmpeg", interrupted);
        } finally {
            close();
        }
    }

    @Override public void close() {
        if (process.isAlive()) process.destroyForcibly();
    }
}

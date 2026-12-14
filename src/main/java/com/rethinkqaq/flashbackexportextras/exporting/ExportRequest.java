// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.exporting;

import com.rethinkqaq.flashbackexportextras.FlashbackExportExtrasConfig.*;
import java.nio.file.Path;

/** No references to mutable UI state or replay objects. */
public record ExportRequest(Path output, int width, int height, double fps, int start, int end,
                            Options options) {
    public record Options(ExportMode mode, String name, ExrCompression compression,
                          boolean linearDepth, boolean sceneLinear, boolean transparent,
                          int peakNits, int paperWhiteNits, boolean camera, CameraPathExporter.Format format,
                          boolean relative) {}

    public ExportRequest {
        if (width <= 0 || height <= 0 || !Double.isFinite(fps) || fps <= 0 || end < start)
            throw new IllegalArgumentException("Invalid export dimensions or time range");
        output = output.toAbsolutePath().normalize();
    }
}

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
                          boolean relative) {
        /** Resolve saved HDR preferences for this job without rewriting the user's configuration. */
        public Options forRuntime(boolean hdrAvailable) {
            if (hdrAvailable || (mode != ExportMode.HDR10 && !sceneLinear)) return this;
            return new Options(mode == ExportMode.HDR10 ? ExportMode.VIDEO : mode, name, compression,
                    linearDepth, false, transparent, peakNits, paperWhiteNits, camera, format, relative);
        }
    }

    public ExportRequest {
        if (width <= 0 || height <= 0 || !Double.isFinite(fps) || fps <= 0 || end < start)
            throw new IllegalArgumentException("Invalid export dimensions or time range");
        output = output.toAbsolutePath().normalize();
    }
}

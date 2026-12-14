// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.exporting;

/** Immutable Z/W rows for a right-handed perspective or orthographic projection.
 * Framebuffer Z always arrives in [0,1], independently of the device clip range.
 */
public record ProjectionData(float zz, float zw, float wz, float ww, boolean zeroToOne) {
    public ProjectionData {
        if (!Float.isFinite(zz + zw + wz + ww) || zz * ww == zw * wz)
            throw new IllegalArgumentException("Degenerate depth projection");
    }

    public boolean reversed() { return zz * ww - zw * wz > 0; }

    public float convert(float sample, DepthCaptureState.Encoding source, boolean linear) {
        if (source == DepthCaptureState.Encoding.LINEAR_WORLD_METERS) return sample;
        boolean reverse = source == DepthCaptureState.Encoding.REVERSED_NDC;
        if (!linear) return reverse ? 1f - sample : sample;
        // Invert clipZ/clipW directly. Avoid cancelling tiny reversed-Z samples.
        double projected = reverse == reversed() ? sample : 1.0 - sample;
        double ndc = zeroToOne ? projected : 2 * projected - 1;
        double divisor = zz - ndc * zw;
        return divisor == 0 ? Float.POSITIVE_INFINITY : (float)((wz - ndc * ww) / divisor);
    }
}

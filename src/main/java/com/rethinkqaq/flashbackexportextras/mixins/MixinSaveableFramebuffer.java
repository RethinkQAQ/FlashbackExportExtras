// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.mixins;

import com.moulberry.flashback.exporting.SaveableFramebuffer;
import com.rethinkqaq.flashbackexportextras.integration.DownloadTag;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Carry the capture identity across the upstream asynchronous readback. */
@Mixin(value = SaveableFramebuffer.class, remap = false)
public abstract class MixinSaveableFramebuffer implements DownloadTag {
    @Unique private Consumer<Object> feeDownload;

    @Override public void flashbackexportextras$onDownload(Consumer<Object> callback) {
        if (feeDownload != null) throw new IllegalStateException("Framebuffer still in use");
        feeDownload = callback;
    }

    @Inject(method = "finishDownload", at = @At("RETURN"), remap = false)
    private void flashbackexportextras$downloaded(CallbackInfoReturnable<?> result) {
        if (feeDownload != null && result.getReturnValue() != null) {
            feeDownload.accept(result.getReturnValue());
            feeDownload = null;
        }
    }
}

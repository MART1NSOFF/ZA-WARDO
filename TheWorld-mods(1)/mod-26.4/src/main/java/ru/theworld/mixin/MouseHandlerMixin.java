package ru.theworld.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import ru.theworld.client.TheWorldClient;

/** Замороженный игрок не может даже повернуть голову. */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void theworld$lockCamera(double mousea, CallbackInfo ci) {
        if (TheWorldClient.isLocalPlayerFrozen()) {
            ci.cancel();
        }
    }
}

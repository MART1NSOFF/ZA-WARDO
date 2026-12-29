package ru.theworld.mixin;

import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import ru.theworld.FreezeRules;

/** Уточняет ванильную заморозку, пока действует The World. Работает и на сервере, и на клиенте. */
@Mixin(TickRateManager.class)
public class TickRateManagerMixin {
    @Inject(method = "isEntityFrozen", at = @At("RETURN"), cancellable = true)
    private void theworld$rules(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        Boolean frozen = FreezeRules.override(entity);
        if (frozen != null) {
            cir.setReturnValue(frozen);
        }
    }
}

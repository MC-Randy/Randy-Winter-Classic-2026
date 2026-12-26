package org.roview.randywinterclassic26.mixin;

import net.minecraft.advancements.DisplayInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import org.roview.randywinterclassic26.charm.CharmAdvancements;

/** No chat line for advancements earned by an operator's grant to everyone. */
@Mixin(DisplayInfo.class)
public class DisplayInfoMixin {
	@Inject(method = "announceToChat", at = @At("HEAD"), cancellable = true)
	private void randywinterclassic26$quietGrants(CallbackInfoReturnable<Boolean> cir) {
		if (CharmAdvancements.isQuiet()) {
			cir.setReturnValue(false);
		}
	}
}

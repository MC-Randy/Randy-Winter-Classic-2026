package org.roview.randywinterclassic26.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import org.roview.randywinterclassic26.client.beam.HeartbeamClient;
import org.roview.randywinterclassic26.network.DoubleJumpPayload;
import org.roview.randywinterclassic26.power.DoubleJumpPower;

/** The mid-air jumps of the Double Jump and Double Double Jump charms. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	@Unique
	private int randywinterclassic26$jumpsUsed;

	@Inject(method = "aiStep", at = @At("HEAD"))
	private void randywinterclassic26$recharge(CallbackInfo ci) {
		if (DoubleJumpPower.isGrounded((LocalPlayer) (Object) this)) {
			this.randywinterclassic26$jumpsUsed = 0;
		}
	}

	/** One Shot: no walking, jumping, sneaking or flying about until the shot is over. */
	@Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/ClientInput;tick()V", shift = At.Shift.AFTER))
	private void randywinterclassic26$holdStill(CallbackInfo ci) {
		LocalPlayer player = (LocalPlayer) (Object) this;
		if (HeartbeamClient.locked(player)) {
			player.input.keyPresses = Input.EMPTY;
			((ClientInputAccessor) player.input).randywinterclassic26$setMoveVector(Vec2.ZERO);
			player.setSprinting(false);
		}
	}

	/**
	 * Vanilla only tries to open an elytra on a fresh press of jump, which is exactly when to double jump. The double
	 * jumps take the first presses in the air; the one after opens the elytra as usual.
	 */
	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;tryToStartFallFlying()Z"))
	private boolean randywinterclassic26$doubleJump(LocalPlayer player, Operation<Boolean> original) {
		if (this.randywinterclassic26$jumpsUsed < DoubleJumpPower.extraJumps(player) && DoubleJumpPower.canDoubleJump(player)) {
			this.randywinterclassic26$jumpsUsed++;
			player.jumpFromGround();
			ClientPlayNetworking.send(DoubleJumpPayload.INSTANCE);
			return false;
		}
		return original.call(player);
	}
}

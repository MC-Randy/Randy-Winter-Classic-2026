package org.roview.randywinterclassic26.client.mixin;

import net.minecraft.client.player.ClientInput;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets One Shot stop the player's walking input. */
@Mixin(ClientInput.class)
public interface ClientInputAccessor {
	@Accessor("moveVector")
	void randywinterclassic26$setMoveVector(Vec2 vector);
}

package org.roview.randywinterclassic26.network;

import java.util.List;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.phys.Vec3;

import org.roview.randywinterclassic26.RandyWinterClassic26;
import org.roview.randywinterclassic26.power.HeartbeamPower;

/**
 * Server to clients, every tick a One Shot beam fires: where it runs (it may bounce, and cross portals into other
 * dimensions). No legs means the shot is over.
 */
public record BeamPathPayload(int shooterId, List<HeartbeamPower.Leg> legs) implements CustomPacketPayload {
	public static final Type<BeamPathPayload> TYPE = new Type<>(RandyWinterClassic26.id("beam_path"));
	private static final StreamCodec<RegistryFriendlyByteBuf, HeartbeamPower.Leg> LEG = StreamCodec.composite(
			ResourceKey.streamCodec(Registries.DIMENSION), HeartbeamPower.Leg::dimension,
			Vec3.STREAM_CODEC, HeartbeamPower.Leg::from,
			Vec3.STREAM_CODEC, HeartbeamPower.Leg::to,
			HeartbeamPower.Leg::new);
	public static final StreamCodec<RegistryFriendlyByteBuf, BeamPathPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, BeamPathPayload::shooterId,
			LEG.apply(ByteBufCodecs.list()), BeamPathPayload::legs,
			BeamPathPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}

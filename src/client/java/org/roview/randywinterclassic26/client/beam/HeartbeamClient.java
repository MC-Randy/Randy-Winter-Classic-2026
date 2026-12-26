package org.roview.randywinterclassic26.client.beam;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import org.roview.randywinterclassic26.client.CharmKeys;
import org.roview.randywinterclassic26.charm.Charm;
import org.roview.randywinterclassic26.item.ModItems;
import org.roview.randywinterclassic26.network.BeamPathPayload;
import org.roview.randywinterclassic26.network.BeamPayload;
import org.roview.randywinterclassic26.network.FireBeamPayload;
import org.roview.randywinterclassic26.power.HeartbeamPower;

/** Heartbeam key (V) and the beam visuals: red particles drawn locally from each beaming player's chest. */
public final class HeartbeamClient {
	private static final DustParticleOptions CORE = new DustParticleOptions(0xFF1A1A, 2.0F);
	private static final DustParticleOptions GLOW = new DustParticleOptions(0xFF7070, 1.0F);
	private static final double STEP = 0.35;
	/**
	 * Seen from your own eyes the chest is right under the camera: particles there fill the screen.
	 * In first person, your own beam starts this far out and the charge gathers this far ahead.
	 */
	private static final double FIRST_PERSON_GAP = 3.0;

	/** A beam being drawn: who fires it, where it was aimed, and how long ago it started. */
	private static final class Beam {
		final BeamPayload shot;
		final Entity shooter;
		int ticks;

		Beam(BeamPayload shot, Entity shooter) {
			this.shot = shot;
			this.shooter = shooter;
		}
	}

	private static final Map<Integer, Beam> BEAMS = new HashMap<>();
	private static KeyMapping fireKey;

	private HeartbeamClient() {
	}

	public static void init() {
		fireKey = CharmKeys.shared(ModItems.HEARTBEAM_CHARM, KeyMappingHelper.registerKeyMapping(new KeyMapping("key.randywinterclassic26.heartbeam",
				InputConstants.Type.KEYBOARD, InputConstants.KEY_V, CharmKeys.CATEGORY)));
		ClientPlayNetworking.registerGlobalReceiver(BeamPayload.TYPE, (payload, context) -> {
			Entity shooter = context.client().level.getEntity(payload.entityId());
			if (shooter != null) {
				BEAMS.put(payload.entityId(), new Beam(payload, shooter));
				if (shooter == context.client().player) {
					aim(context.client().player, payload);
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BeamPathPayload.TYPE, (payload, context) -> draw(context.client(), payload));
		ClientTickEvents.END_CLIENT_TICK.register(HeartbeamClient::tick);
	}

	/** Whether this player is in the middle of their own shot, and so can't turn or move themselves. */
	public static boolean locked(LocalPlayer player) {
		Beam beam = BEAMS.get(player.getId());
		return beam != null && beam.shooter == player && player.isAlive() && Charm.isWearing(player, ModItems.HEARTBEAM_CHARM);
	}

	/** Holds your own view on the aim the server is firing along. */
	private static void aim(LocalPlayer player, BeamPayload shot) {
		player.setYRot(shot.yRot());
		player.setXRot(shot.xRot());
		player.yRotO = shot.yRot();
		player.xRotO = shot.xRot();
		player.setYHeadRot(shot.yRot());
	}

	/** The wind-up: sparks streaming in, a ring closing around the aim, and an orb that swells until it fires. */
	private static void charge(ClientLevel level, Vec3 centre, Vec3 look, float along) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 4 + (int) (along * 12); i++) {
			Vec3 offset = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize().scale(1.6 - along);
			level.addParticle(GLOW, centre.x + offset.x, centre.y + offset.y, centre.z + offset.z, -offset.x * 0.15, -offset.y * 0.15, -offset.z * 0.15);
		}
		Vec3 side = look.cross(Math.abs(look.y) > 0.99 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
		Vec3 up = side.cross(look);
		double ring = 1.4 * (1.0F - along) + 0.15;
		for (int i = 0; i < 16; i++) {
			double angle = i * Math.PI / 8 + along * 6;
			Vec3 point = centre.add(side.scale(Math.cos(angle) * ring)).add(up.scale(Math.sin(angle) * ring));
			level.addParticle(GLOW, point.x, point.y, point.z, 0, 0, 0);
		}
		for (int i = 0; i < 2 + (int) (along * 14); i++) {
			double radius = 0.05 + along * 0.3;
			level.addParticle(CORE, centre.x + random.nextGaussian() * radius * 0.5, centre.y + random.nextGaussian() * radius * 0.5,
					centre.z + random.nextGaussian() * radius * 0.5, 0, 0, 0);
		}
	}

	/** The course last drawn, for tests. */
	private static List<HeartbeamPower.Leg> drawn = List.of();

	public static List<HeartbeamPower.Leg> drawn() {
		return drawn;
	}

	/** One tick of a beam: the stretches of it that are in this dimension. */
	private static void draw(Minecraft client, BeamPathPayload payload) {
		ClientLevel level = client.level;
		if (payload.legs().isEmpty()) {
			BEAMS.remove(payload.shooterId());
			return;
		}
		if (level == null) {
			return;
		}
		drawn = payload.legs();
		RandomSource random = level.getRandom();
		Entity camera = client.getCameraEntity();
		boolean ownView = camera != null && camera.getId() == payload.shooterId() && client.options.getCameraType().isFirstPerson();
		List<HeartbeamPower.Leg> legs = payload.legs();
		for (int i = 0; i < legs.size(); i++) {
			HeartbeamPower.Leg leg = legs.get(i);
			if (!leg.dimension().equals(level.dimension())) {
				continue;
			}
			Vec3 point = leg.from();
			Vec3 delta = leg.to().subtract(point);
			double length = delta.length();
			Vec3 step = delta.normalize().scale(STEP);
			double start = ownView && i == 0 ? FIRST_PERSON_GAP : 0.0;
			for (double d = 0; d < length; d += STEP, point = point.add(step)) {
				if (d < start) {
					continue;
				}
				level.addParticle(CORE, true, false, point.x, point.y, point.z, 0, 0, 0);
				if (random.nextInt(3) == 0) {
					level.addParticle(GLOW, true, false, point.x + random.nextGaussian() * 0.2, point.y + random.nextGaussian() * 0.2,
							point.z + random.nextGaussian() * 0.2, 0, 0, 0);
				}
			}
			Vec3 end = leg.to();
			if (i < legs.size() - 1) {
				// A spark where it glances off obsidian or goes into a portal.
				level.addParticle(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFF80FF), true, false, end.x, end.y, end.z, 0, 0, 0);
			} else {
				// Impact flare.
				level.addParticle(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFF3030), true, false, end.x, end.y, end.z, 0, 0, 0);
				for (int puff = 0; puff < 3; puff++) {
					level.addParticle(ParticleTypes.SMOKE, end.x, end.y, end.z, random.nextGaussian() * 0.05, 0.05, random.nextGaussian() * 0.05);
				}
			}
		}
	}

	private static void tick(Minecraft client) {
		while (fireKey.consumeClick()) {
			if (client.player != null && client.gui.screen() == null && Charm.isWearing(client.player, ModItems.HEARTBEAM_CHARM)
					&& !CharmKeys.takenByShrimp(client.player, fireKey)) {
				ClientPlayNetworking.send(FireBeamPayload.INSTANCE);
			}
		}
		ClientLevel level = client.level;
		if (level == null || client.isPaused()) {
			if (level == null) {
				BEAMS.clear();
			}
			return;
		}
		Iterator<Beam> it = BEAMS.values().iterator();
		while (it.hasNext()) {
			Beam beam = it.next();
			int ticks = beam.ticks++;
			Entity entity = level.getEntity(beam.shot.entityId());
			if (!(entity instanceof Player player) || entity != beam.shooter || ticks >= HeartbeamPower.CHARGE_TICKS + HeartbeamPower.FIRE_TICKS) {
				it.remove();
				continue;
			}
			if (player == client.player && locked(client.player)) {
				// A vehicle can still turn its rider.
				aim(client.player, beam.shot);
			}
			if (ticks >= HeartbeamPower.CHARGE_TICKS) {
				// The server sends the beam's course each tick (draw).
				continue;
			}
			Vec3 look = Vec3.directionFromRotation(beam.shot.xRot(), beam.shot.yRot());
			Vec3 from = HeartbeamPower.origin(player, 1.0F, look);
			boolean ownView = player == client.getCameraEntity() && client.options.getCameraType().isFirstPerson();
			// In your own first-person view it gathers at a point ahead of you, not against the camera.
			charge(level, ownView ? from.add(look.scale(FIRST_PERSON_GAP)) : from, look, ticks / (float) HeartbeamPower.CHARGE_TICKS);
		}
	}
}

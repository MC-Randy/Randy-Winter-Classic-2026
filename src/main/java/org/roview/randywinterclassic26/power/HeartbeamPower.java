package org.roview.randywinterclassic26.power;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.roview.randywinterclassic26.RandyWinterClassic26;
import org.roview.randywinterclassic26.charm.Charm;
import org.roview.randywinterclassic26.item.ModItems;
import org.roview.randywinterclassic26.network.BeamPathPayload;
import org.roview.randywinterclassic26.network.BeamPayload;
import org.roview.randywinterclassic26.network.FireBeamPayload;

/**
 * One Shot (item id heartbeam_charm, its old name): press the beam key to charge, then fire a red beam from the chest
 * along your view. It kills what it touches and carves a 3x3 tunnel; only unbreakable blocks stop it. Damage goes
 * through the normal death checks, so Phoenix and a held Totem of Undying still save. The aim is fixed when the shot
 * starts: the wearer can't turn or move themselves until it ends (HeartbeamClient holds them; the server keeps the aim). Clients draw the beam themselves from a BeamPayload (HeartbeamClient), so no per-tick particle packets.
 */
public final class HeartbeamPower {
	public static final int CHARGE_TICKS = 20;
	public static final int FIRE_TICKS = 10;
	public static final double RANGE = 64.0;
	/** How close to the beam's centre line an entity has to be. */
	public static final double RADIUS = 1.0;
	/** A reflected beam has to come this much closer to hit its own shooter. */
	private static final double SELF_RADIUS = 0.25;
	public static final int MAX_BOUNCES = 5;
	/** Stops two portals facing each other from going on for ever. */
	public static final int MAX_PASSES = 16;
	/** Players this close to any part of a beam are shown it. */
	private static final double VIEW_DISTANCE = 192.0;
	/** The beam starts this far in front of the chest. */
	private static final double CHEST_OFFSET = 0.45;
	/** The tunnel reaches this many blocks out from the beam's centre block: 1 is 3x3. */
	private static final int TUNNEL = 1;
	/** With griefing off the beam passes through this many solid blocks (a thin wall) and stops at the next. */
	public static final int PIERCED_BLOCKS = 2;
	/** Enough to kill anything. */
	public static final float DAMAGE = 1_000_000.0F;
	/** A Viltrumite survives one shot, barely: 70 of their 100 hearts. */
	public static final float VILTRUMITE_DAMAGE = 140.0F;
	/** How hard firing shoves the shooter back, in blocks per tick. */
	public static final double RECOIL = 1.1;
	public static final int COOLDOWN_TICKS = 60 * 20;
	public static final ResourceKey<DamageType> DAMAGE_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE, RandyWinterClassic26.id("one_shot"));
	/** Your own beam coming back: the same damage with its own death message. */
	public static final ResourceKey<DamageType> REFLECTED_DAMAGE_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE,
			RandyWinterClassic26.id("one_shot_reflected"));
	public static final GameRule<Boolean> GRIEFING = GameRuleBuilder.forBoolean(true)
			.category(GameRuleCategory.PLAYER)
			.buildAndRegister(RandyWinterClassic26.id("one_shot_griefing"));
	/** A beam in progress. Each entity is struck once per shot, so whatever saves it isn't immediately overrun. */
	private static final class Shot {
		int ticks;
		/** The dimension it was fired in. */
		final ResourceKey<Level> dimension;
		/** Where the shooter was looking when they fired. */
		final float yRot;
		final float xRot;
		final Set<UUID> struck = new HashSet<>();

		Shot(ResourceKey<Level> dimension, float yRot, float xRot) {
			this.dimension = dimension;
			this.yRot = yRot;
			this.xRot = xRot;
		}
	}

	/** The running beam per player; absent when idle. */
	private static final Map<ServerPlayer, Shot> ACTIVE = new WeakHashMap<>();

	private HeartbeamPower() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(FireBeamPayload.TYPE, FireBeamPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BeamPayload.TYPE, BeamPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BeamPathPayload.TYPE, BeamPathPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(FireBeamPayload.TYPE, (payload, context) -> fire(context.player()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Shot shot = ACTIVE.get(player);
				if (shot != null) {
					tick(player, shot);
				}
			}
		});
	}

	/** Where the beam leaves the body: the middle of the chest, a little in front. Same math on client and server. */
	public static Vec3 origin(Player player, float partialTicks, Vec3 look) {
		return player.getPosition(partialTicks).add(0, player.getBbHeight() * 0.62, 0).add(look.scale(CHEST_OFFSET));
	}

	/** Whether this player's beam destroys things. */
	public static boolean destroys(ServerPlayer player) {
		return player.level().getGameRules().get(GRIEFING) && player.mayBuild();
	}

	/** One straight stretch of a beam. */
	public record Leg(ResourceKey<Level> dimension, Vec3 from, Vec3 to) {
	}

	/** Where a stretch ran into something: a mirror or a portal that sends it on, or something that ends it. */
	private record Stop(BlockHitResult hit, boolean mirror, PortalPower.@Nullable Passage passage) {
		boolean turns() {
			return this.mirror || this.passage != null;
		}
	}

	/** Obsidian and crying obsidian turn the beam, and it never breaks them. */
	public static boolean reflects(BlockState state) {
		return state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN);
	}

	/**
	 * The beam's whole course: RANGE blocks in total, turning off obsidian at most MAX_BOUNCES times and passing
	 * through linked portals (into any dimension) at most MAX_PASSES times. A destroying beam is otherwise only stopped
	 * by unbreakable blocks; one that doesn't destroy stops at the first solid block past the {@link #PIERCED_BLOCKS} it
	 * goes through. Only the server knows the portals, so clients are sent the result.
	 */
	public static List<Leg> path(ServerPlayer player, Vec3 origin, Vec3 look, boolean destroys) {
		List<Leg> legs = new ArrayList<>();
		ServerLevel level = player.level();
		Vec3 from = origin;
		Vec3 direction = look.normalize();
		// Pressed against a wall, the beam's start is already inside it: find that wall from the chest itself.
		Vec3 chest = origin.subtract(look.scale(CHEST_OFFSET));
		Stop near = trace(level, player, chest, origin, destroys, new int[] {PIERCED_BLOCKS});
		if (near != null && near.turns()) {
			from = chest;
		}
		int[] passed = {0};
		double left = RANGE;
		int bounces = 0;
		int passes = 0;
		while (left > 0) {
			Vec3 target = from.add(direction.scale(left));
			Stop stop = trace(level, player, from, target, destroys, passed);
			if (stop == null) {
				legs.add(new Leg(level.dimension(), from, target));
				break;
			}
			Vec3 point = stop.hit.getLocation();
			legs.add(new Leg(level.dimension(), from, point));
			left -= from.distanceTo(point);
			if (stop.passage != null && passes++ < MAX_PASSES) {
				PortalPower.Passage passage = stop.passage;
				from = passage.exit(point);
				direction = PortalPower.turn(direction, passage.in().face(), passage.out().face());
				level = passage.target();
			} else if (stop.mirror && !stop.hit.isInside() && bounces++ < MAX_BOUNCES) {
				Direction face = stop.hit.getDirection();
				direction = switch (face.getAxis()) {
					case X -> direction.multiply(-1, 1, 1);
					case Y -> direction.multiply(1, -1, 1);
					case Z -> direction.multiply(1, 1, -1);
				};
				// Just off the surface, or the next stretch would hit the same block again.
				from = point.add(face.getStepX() * 0.001, face.getStepY() * 0.001, face.getStepZ() * 0.001);
			} else {
				break;
			}
		}
		return legs;
	}

	private static Stop trace(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 to, boolean destroys, int[] passed) {
		return BlockGetter.traverseBlocks(from, to, level, (world, pos) -> {
			BlockState state = world.getBlockState(pos);
			VoxelShape shape = state.getCollisionShape(world, pos, CollisionContext.of(player));
			BlockHitResult hit = shape.clip(from, to, pos);
			if (hit == null) {
				return null;
			}
			if (!hit.isInside()) {
				hit = exposed(world, hit, to.subtract(from));
			}
			// A portal comes first: it may well be on obsidian.
			PortalPower.Passage passage = hit.isInside() ? null : PortalPower.passage(world, pos, hit.getDirection());
			if (passage != null) {
				return new Stop(hit, false, passage);
			}
			if (reflects(state)) {
				return new Stop(hit, true, null);
			}
			boolean stops = destroys ? state.getDestroySpeed(world, pos) < 0 : ++passed[0] > PIERCED_BLOCKS;
			return stops ? new Stop(hit, false, null) : null;
		}, world -> null);
	}

	/**
	 * A ray landing exactly on the seam between two blocks can be told it struck the side they share. No light reaches
	 * that side, so take the open face the ray also arrived at, or it would bounce the wrong way.
	 */
	private static BlockHitResult exposed(ServerLevel level, BlockHitResult hit, Vec3 direction) {
		BlockPos pos = hit.getBlockPos();
		if (!covered(level, pos, hit.getDirection())) {
			return hit;
		}
		Vec3 point = hit.getLocation();
		for (Direction face : Direction.values()) {
			Direction.Axis axis = face.getAxis();
			double plane = pos.get(axis) + (face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0);
			if (direction.get(axis) * face.getAxisDirection().getStep() < 0.0 && Math.abs(point.get(axis) - plane) < 1.0E-6
					&& !covered(level, pos, face)) {
				return new BlockHitResult(point, face, pos, false);
			}
		}
		return hit;
	}

	private static boolean covered(ServerLevel level, BlockPos pos, Direction face) {
		BlockPos next = pos.relative(face);
		return level.getBlockState(next).isCollisionShapeFullBlock(level, next);
	}

	/** Loads what the beam will cross, or creatures at a far exit wouldn't be there to be hit. */
	private static void load(MinecraftServer server, List<Leg> legs) {
		for (Leg leg : legs) {
			ServerLevel level = server.getLevel(leg.dimension());
			Vec3 delta = leg.to().subtract(leg.from());
			int steps = (int) Math.ceil(delta.length() / 8.0);
			for (int i = 0; i <= steps; i++) {
				BlockPos pos = BlockPos.containing(leg.from().add(delta.scale(steps == 0 ? 0.0 : (double) i / steps)));
				level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(pos), 1);
			}
		}
	}

	/** Sends the course to the shooter and to everyone near any of it, to be drawn. */
	private static void show(ServerPlayer shooter, List<Leg> legs) {
		BeamPathPayload payload = new BeamPathPayload(shooter.getId(), legs);
		for (ServerPlayer watcher : shooter.level().getServer().getPlayerList().getPlayers()) {
			if (watcher == shooter || sees(watcher, legs)) {
				ServerPlayNetworking.send(watcher, payload);
			}
		}
	}

	/** Whether any stretch passes near enough to this player to be seen. */
	public static boolean sees(ServerPlayer player, List<Leg> legs) {
		Vec3 eye = player.getEyePosition();
		return legs.stream().anyMatch(leg -> {
			if (!leg.dimension().equals(player.level().dimension())) {
				return false;
			}
			Vec3 delta = leg.to().subtract(leg.from());
			double along = delta.lengthSqr() < 1.0E-8 ? 0.0 : Math.clamp(eye.subtract(leg.from()).dot(delta) / delta.lengthSqr(), 0.0, 1.0);
			return leg.from().add(delta.scale(along)).distanceTo(eye) < VIEW_DISTANCE;
		});
	}

	public static boolean firing(ServerPlayer player) {
		return ACTIVE.containsKey(player);
	}

	/** Ends a shot early (the shooter went through a portal). */
	static void interrupt(ServerPlayer player) {
		if (ACTIVE.containsKey(player)) {
			stop(player);
		}
	}

	/** Start the beam if the player can fire it now. Returns whether it started. */
	public static boolean fire(ServerPlayer player) {
		if (!Charm.isWearing(player, ModItems.HEARTBEAM_CHARM) || ACTIVE.containsKey(player) || player.isSpectator()
				|| Cooldowns.remainingTicks(player, Cooldowns.HEARTBEAM) > 0) {
			return false;
		}
		Shot shot = new Shot(player.level().dimension(), player.getViewYRot(1.0F), player.getViewXRot(1.0F));
		ACTIVE.put(player, shot);
		Cooldowns.start(player, ModItems.HEARTBEAM_CHARM, Cooldowns.HEARTBEAM, COOLDOWN_TICKS);
		BeamPayload payload = new BeamPayload(player.getId(), shot.yRot, shot.xRot);
		ServerPlayNetworking.send(player, payload);
		for (ServerPlayer watcher : PlayerLookup.tracking(player)) {
			if (watcher != player) {
				ServerPlayNetworking.send(watcher, payload);
			}
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.5F, 1.6F);
		return true;
	}

	private static void tick(ServerPlayer player, Shot shot) {
		ServerLevel level = player.level();
		int ticks = shot.ticks++;
		boolean done = ticks >= CHARGE_TICKS + FIRE_TICKS || !player.isAlive() || !level.dimension().equals(shot.dimension) || !Charm.isWearing(player, ModItems.HEARTBEAM_CHARM);
		if (done) {
			stop(player);
			return;
		}
		if (ticks == CHARGE_TICKS) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.2F, 1.5F);
		}
		Vec3 look = Vec3.directionFromRotation(shot.xRot, shot.yRot);
		if (ticks < CHARGE_TICKS) {
			if (ticks % 5 == 0) {
				load(level.getServer(), path(player, origin(player, 1.0F, look), look, destroys(player)));
			}
			// A whine that climbs as the shot gathers.
			if (ticks % 4 == 0) {
				float along = ticks / (float) CHARGE_TICKS;
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.8F + along, 0.8F + along * 1.2F);
			}
			return;
		}
		if (ticks == CHARGE_TICKS) {
			recoil(player, look);
		}

		boolean destroys = destroys(player);
		List<Leg> legs = path(player, origin(player, 1.0F, look), look, destroys);
		load(level.getServer(), legs);
		show(player, legs);
		for (int i = 0; i < legs.size(); i++) {
			// Only a turned stretch can come back at the shooter.
			sweep(level.getServer().getLevel(legs.get(i).dimension()), player, shot, legs.get(i), destroys, i > 0);
		}
	}

	/** Breaks and strikes everything along one stretch of the beam. */
	private static void sweep(ServerLevel level, ServerPlayer player, Shot shot, Leg leg, boolean destroys, boolean reflected) {
		Vec3 from = leg.from();
		Vec3 to = leg.to();
		if (destroys) {
			carve(level, player, from, to, PortalPower.linkedWalls(level));
		}
		Vec3 direction = to.subtract(from).normalize();
		AABB area = new AABB(from, to).inflate(RADIUS);
		for (Entity entity : level.getEntities(reflected ? null : player, area, e -> e.isAlive() && !e.isSpectator())) {
			AABB box = entity.getBoundingBox().inflate(entity == player ? SELF_RADIUS : RADIUS);
			if (!box.contains(from) && box.clip(from, to).isEmpty()) {
				continue;
			}
			if (entity instanceof LivingEntity living && !(entity instanceof ArmorStand)) {
				if (shot.struck.add(living.getUUID())) {
					strike(level, player, living, direction);
				}
			} else if (destroys && isMatter(player, entity) && level.mayInteract(player, entity.blockPosition())) {
				// Storage minecarts and chest boats are erased with their contents, like storage blocks.
				if (entity instanceof Container container) {
					container.clearContent();
				}
				entity.discard();
			}
		}
	}

	/** Throws the shooter back from their own shot. Players move client-side, so the push has to be sent. */
	private static void recoil(ServerPlayer player, Vec3 look) {
		// A little hop, and no more than that from aiming at the ground: it isn't a way to fly.
		double up = Math.clamp(0.25 - look.y * 0.5, -0.4, 0.6);
		player.stopRiding();
		player.setDeltaMovement(-look.x * RECOIL, up, -look.z * RECOIL);
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
		player.resetFallDistance();
	}

	/** Whether the world's first Ender Dragon is still to be beaten. One Shot can't hurt it; later ones it can. */
	public static boolean firstDragon(MinecraftServer server) {
		ServerLevel end = server.getLevel(Level.END);
		EnderDragonFight fight = end == null ? null : end.getDragonFight();
		return fight != null && !fight.hasPreviouslyKilledDragon();
	}

	private static void strike(ServerLevel level, ServerPlayer player, LivingEntity living, Vec3 direction) {
		if (living instanceof EnderDragon && firstDragon(level.getServer())) {
			player.sendOverlayMessage(Component.translatable("gui.randywinterclassic26.first_dragon"));
			return;
		}
		float damage = living instanceof Player target && ViltrumiteFlight.isMighty(target) ? VILTRUMITE_DAMAGE : DAMAGE;
		// Your own reflected beam names no attacker, or team friendly-fire rules would spare you.
		DamageSource source = living == player ? level.damageSources().source(REFLECTED_DAMAGE_TYPE)
				: level.damageSources().source(DAMAGE_TYPE, player);
		living.damageCooldownTime = 0;
		if (ViltrumitePower.legendary(() -> living.hurtServer(level, source, damage))) {
			living.push(direction.x * 0.6, 0.1 + direction.y * 0.3, direction.z * 0.6);
			// Players move client-side; make sure the push reaches them.
			living.syncVelocity = true;
		}
	}

	/** Non-living things the beam erases. Map markers aren't matter. */
	private static boolean isMatter(ServerPlayer player, Entity entity) {
		return !(entity instanceof Marker || entity instanceof Display || entity instanceof Interaction
				|| entity instanceof EnderDragonPart || entity == player.getRootVehicle()
				// Dropped items and experience are spared, or a victim's gear and levels would be gone with them.
				|| entity instanceof ItemEntity || entity instanceof ExperienceOrb);
	}

	/** Erases every breakable block and fluid around the beam's line. Blocks drop what they would (containers spill). */
	private static void carve(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 to, Set<BlockPos> spared) {
		Vec3 delta = to.subtract(from);
		Direction.Axis along = Direction.getApproximateNearest(delta).getAxis();
		Set<BlockPos> tunnel = new LinkedHashSet<>();
		int steps = (int) Math.ceil(delta.length() * 2);
		for (int i = 0; i <= steps; i++) {
			BlockPos centre = BlockPos.containing(from.add(delta.scale((double) i / steps)));
			for (int a = -TUNNEL; a <= TUNNEL; a++) {
				for (int b = -TUNNEL; b <= TUNNEL; b++) {
					tunnel.add(switch (along) {
						case X -> centre.offset(0, a, b);
						case Y -> centre.offset(a, 0, b);
						case Z -> centre.offset(a, b, 0);
					});
				}
			}
		}
		for (BlockPos pos : tunnel) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && !reflects(state) && !spared.contains(pos) && state.getDestroySpeed(level, pos) >= 0 && level.mayInteract(player, pos)) {
				ViltrumiteFlight.breakDropping(level, player, pos.immutable(), state, Blocks.AIR.defaultBlockState());
			}
		}
	}

	private static void stop(ServerPlayer player) {
		ACTIVE.remove(player);
		// Lets the shooter's client move again, if the shot ended early.
		ServerPlayNetworking.send(player, new BeamPathPayload(player.getId(), List.of()));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.0F, 1.6F);
	}
}

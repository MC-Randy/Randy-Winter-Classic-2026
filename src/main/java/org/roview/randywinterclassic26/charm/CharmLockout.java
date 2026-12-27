package org.roview.randywinterclassic26.charm;

import java.util.HashMap;
import java.util.Map;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

import org.roview.randywinterclassic26.RandyWinterClassic26;
import org.roview.randywinterclassic26.item.ModItems;
import org.roview.randywinterclassic26.power.SatchelPower;

/**
 * The price of Keepsake: killed by another player while wearing it, you respawn with every other charm you had on taken
 * off and locked out, for longer the rarer it is. A locked charm can't be put on until its time is up. Keepsake itself
 * stays on, and charms that weren't worn aren't locked.
 */
public final class CharmLockout {
	/** When each locked charm works again (game time). */
	private static final AttachmentType<Map<Item, Long>> UNTIL = AttachmentRegistry.create(RandyWinterClassic26.id("charm_lockout"),
			builder -> builder
					.persistent(Codec.unboundedMap(BuiltInRegistries.ITEM.byNameCodec(), Codec.LONG))
					.copyOnDeath()
					// Everyone: whether someone's Shroud or Hat works matters to the others.
					.syncWith(ByteBufCodecs.map(HashMap::new, ByteBufCodecs.registry(Registries.ITEM), ByteBufCodecs.VAR_LONG),
							AttachmentSyncPredicate.all()));
	/** Died to a player with Keepsake: lock what was worn at the respawn, after Keepsake has done its job. */
	private static final AttachmentType<Boolean> PENDING = AttachmentRegistry.create(RandyWinterClassic26.id("charm_lockout_pending"),
			builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	private CharmLockout() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player && Charm.isWearing(player, ModItems.KEEPSAKE_CHARM) && byPlayer(player, source)) {
				player.setAttached(PENDING, true);
			}
		});
	}

	/** Another player's blow, arrow or pet, or a death they set up (a knock off a cliff). */
	private static boolean byPlayer(ServerPlayer victim, DamageSource source) {
		return source.getEntity() instanceof Player attacker && attacker != victim
				|| victim.getKillCredit() instanceof Player credited && credited != victim;
	}

	/** Takes off and locks every worn charm but Keepsake, if the death called for it. */
	static void onRespawn(ServerPlayer player) {
		if (!player.getAttachedOrElse(PENDING, false)) {
			return;
		}
		player.removeAttached(PENDING);
		boolean any = false;
		for (CharmItem charm : Charm.equipped(player)) {
			if (charm != ModItems.KEEPSAKE_CHARM) {
				lock(player, charm, duration(charm.rarity()));
				any = true;
			}
		}
		if (any) {
			player.sendSystemMessage(Component.translatable("gui.randywinterclassic26.lockout.start"));
		}
	}

	/** Takes one charm off and locks it for this many ticks from now (the tests use short ones). */
	public static void lock(Player player, Item charm, int ticks) {
		Map<Item, Long> until = new HashMap<>(player.getAttachedOrElse(UNTIL, Map.of()));
		until.put(charm, player.level().getGameTime() + ticks);
		player.setAttached(UNTIL, Map.copyOf(until));
		SatchelPower.keep(player, charm);
		Charm.unequip(player, charm);
	}

	/** How long a charm of this rarity stays locked, in ticks. */
	public static int duration(CharmRarity rarity) {
		int minutes = switch (rarity) {
			case COMMON -> 5;
			case UNCOMMON -> 10;
			case RARE -> 15;
			case EPIC -> 20;
			case LEGENDARY -> 30;
			case MYTHIC -> 45;
		};
		return minutes * 60 * 20;
	}

	/** Ticks until this charm works again; 0 if it isn't locked. */
	public static int remaining(Player player, Item charm) {
		Map<Item, Long> until = player.getAttached(UNTIL);
		Long end = until == null ? null : until.get(charm);
		return end == null ? 0 : (int) Math.max(0L, end - player.level().getGameTime());
	}

	public static boolean locked(Player player, Item charm) {
		return remaining(player, charm) > 0;
	}

	/** "4:59". */
	public static String time(int ticks) {
		int seconds = (ticks + 19) / 20;
		return seconds / 60 + ":" + String.format("%02d", seconds % 60);
	}

	static Object state(Player player) {
		return player.getAttached(UNTIL);
	}
}

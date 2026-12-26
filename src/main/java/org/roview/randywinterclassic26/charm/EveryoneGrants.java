package org.roview.randywinterclassic26.charm;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import org.roview.randywinterclassic26.RandyWinterClassic26;
import org.roview.randywinterclassic26.item.ModItems;

/**
 * Things an operator has given to everyone: all the notches, or every charm of one rarity. Saved with the world, so
 * players who are away or new get them when they join. Each player gets each grant once: what an operator takes off
 * them afterwards stays off, unless the grant is given again.
 */
public final class EveryoneGrants {
	public static final String NOTCHES = "notches";

	/** The number of the latest grant, and for each thing still being given out, the number it was given under. */
	private static final class Data extends SavedData {
		static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("last").forGetter(data -> data.last),
				Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("grants").forGetter(data -> data.grants)
		).apply(i, Data::new));
		static final SavedDataType<Data> TYPE = new SavedDataType<>(
				RandyWinterClassic26.id("everyone_grants"), Data::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

		private int last;
		private final Map<String, Integer> grants;

		Data() {
			this(0, Map.of());
		}

		private Data(int last, Map<String, Integer> grants) {
			this.last = last;
			this.grants = new HashMap<>(grants);
		}
	}

	/** The number of each grant this player has already had. */
	private static final AttachmentType<Map<String, Integer>> RECEIVED = AttachmentRegistry.create(RandyWinterClassic26.id("grants_received"),
			builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	private EveryoneGrants() {
	}

	static void init() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> catchUp(handler.player));
	}

	/** The name a rarity's grant goes by, in commands and in the save. */
	public static String key(CharmRarity rarity) {
		return rarity.name().toLowerCase(Locale.ROOT);
	}

	private static Data data(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(Data.TYPE);
	}

	/** Gives {@code key} ({@link #NOTCHES} or a rarity) to everyone online now, and to the rest when they join. */
	public static void give(MinecraftServer server, String key) {
		Data data = data(server);
		data.grants.put(key, ++data.last);
		data.setDirty();
		List.copyOf(server.getPlayerList().getPlayers()).forEach(EveryoneGrants::catchUp);
	}

	/** Stops giving things to players who haven't had them yet. Nobody loses anything. */
	public static void cancel(MinecraftServer server) {
		Data data = data(server);
		data.grants.clear();
		data.setDirty();
	}

	private static void catchUp(ServerPlayer player) {
		Map<String, Integer> received = new HashMap<>(player.getAttachedOrElse(RECEIVED, Map.of()));
		data(player.level().getServer()).grants.forEach((key, number) -> {
			if (!number.equals(received.put(key, number))) {
				apply(player, key);
			}
		});
		if (!received.isEmpty()) {
			player.setAttached(RECEIVED, Map.copyOf(received));
		}
	}

	private static void apply(ServerPlayer player, String key) {
		if (key.equals(NOTCHES)) {
			player.setAttached(Charm.UNLOCKED_NOTCHES, Charm.NOTCHES);
		} else {
			// Silently: a whole server getting a tier at once would bury the chat and Discord.
			CharmAdvancements.quietly(() -> ModItems.CHARMS.stream().filter(charm -> key(charm.rarity()).equals(key))
					.forEach(charm -> Charm.learn(player, charm)));
		}
		player.sendSystemMessage(Component.translatable("gui.randywinterclassic26.granted." + key));
	}
}

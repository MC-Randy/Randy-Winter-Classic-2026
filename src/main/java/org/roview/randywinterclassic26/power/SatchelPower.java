package org.roview.randywinterclassic26.power;

import java.util.List;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import org.roview.randywinterclassic26.RandyWinterClassic26;
import org.roview.randywinterclassic26.charm.Charm;
import org.roview.randywinterclassic26.item.ModItems;

/**
 * Satchel charms: extra inventory slots beside the inventory screen (InventoryMenuMixin). What's in them drops when
 * the charm comes off, and on death like the rest of the inventory.
 */
public final class SatchelPower {
	public static final int BASIC_SLOTS = 18;
	public static final int SUPER_SLOTS = 54;
	public static final int COLUMNS = 6;
	/** Where the first slot sits, relative to the inventory screen's corner. */
	public static final int SLOT_X = 184;
	public static final int SLOT_Y = 8;

	private static final AttachmentType<NonNullList<ItemStack>> CONTENTS = AttachmentRegistry.create(RandyWinterClassic26.id("satchel"),
			builder -> builder.persistent(ItemStack.OPTIONAL_CODEC.listOf().xmap(SatchelPower::pad, list -> list)).copyOnDeath());

	/** The size of a satchel a lockout took off: its contents wait here until one that big is worn again. */
	private static final AttachmentType<Integer> KEPT = AttachmentRegistry.create(RandyWinterClassic26.id("satchel_kept"),
			builder -> builder.persistent(Codec.INT).copyOnDeath());

	private SatchelPower() {
	}

	private static NonNullList<ItemStack> pad(List<ItemStack> saved) {
		NonNullList<ItemStack> list = NonNullList.withSize(SUPER_SLOTS, ItemStack.EMPTY);
		for (int i = 0; i < Math.min(saved.size(), SUPER_SLOTS); i++) {
			list.set(i, saved.get(i));
		}
		return list;
	}

	/** The player's satchel, all 54 places; only the first {@link #size} are usable. */
	public static NonNullList<ItemStack> contents(Player player) {
		return player.getAttachedOrCreate(CONTENTS, () -> NonNullList.withSize(SUPER_SLOTS, ItemStack.EMPTY));
	}

	public static int size(Player player) {
		return Charm.isWearing(player, ModItems.SUPER_SATCHEL_CHARM) ? SUPER_SLOTS
				: Charm.isWearing(player, ModItems.BASIC_SATCHEL_CHARM) ? BASIC_SLOTS : 0;
	}

	/** A lockout is taking this charm off: if it's a worn satchel, don't spill it. */
	public static void keep(Player player, Item charm) {
		int slots = charm == ModItems.SUPER_SATCHEL_CHARM ? SUPER_SLOTS : charm == ModItems.BASIC_SATCHEL_CHARM ? BASIC_SLOTS : 0;
		if (slots > 0 && Charm.isWearing(player, charm)) {
			player.setAttached(KEPT, slots);
		}
	}

	/** How many places hold on to their items; only what is past these spills. */
	private static int held(Player player) {
		int worn = size(player);
		int kept = player.getAttachedOrElse(KEPT, 0);
		if (kept == 0) {
			return worn;
		}
		// Worn again, or the charm was taken away altogether: the usual rules from here on.
		Item charm = kept == SUPER_SLOTS ? ModItems.SUPER_SATCHEL_CHARM : ModItems.BASIC_SATCHEL_CHARM;
		if (worn >= kept || !Charm.owns(player, charm)) {
			player.removeAttached(KEPT);
			return worn;
		}
		return kept;
	}

	/** Puts as much of the stack as fits into the satchel, shrinking it. Returns whether anything went in. */
	public static boolean insert(Player player, ItemStack stack) {
		int size = player.hasInfiniteMaterials() ? 0 : size(player);
		if (size == 0 || stack.isEmpty()) {
			return false;
		}
		NonNullList<ItemStack> contents = contents(player);
		int before = stack.getCount();
		// Top up matching stacks first, then use empty places.
		for (int i = 0; i < size && !stack.isEmpty(); i++) {
			ItemStack there = contents.get(i);
			if (!there.isEmpty() && ItemStack.isSameItemSameComponents(there, stack)) {
				int moved = Math.min(stack.getCount(), there.getMaxStackSize() - there.getCount());
				if (moved > 0) {
					there.grow(moved);
					stack.shrink(moved);
				}
			}
		}
		for (int i = 0; i < size && !stack.isEmpty(); i++) {
			if (contents.get(i).isEmpty()) {
				contents.set(i, stack.split(stack.getMaxStackSize()));
			}
		}
		return stack.getCount() < before;
	}

	/** Death without keepInventory: everything falls out. */
	public static void dropAll(Player player) {
		player.removeAttached(KEPT);
		drop(player, 0, true);
	}

	private static void drop(Player player, int from, boolean died) {
		NonNullList<ItemStack> contents = contents(player);
		for (int i = from; i < contents.size(); i++) {
			ItemStack stack = contents.get(i);
			if (stack.isEmpty()) {
				continue;
			}
			contents.set(i, ItemStack.EMPTY);
			if (died && EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
				continue; // Curse of Vanishing
			}
			ItemEntity item = player.createItemStackToDrop(stack, died, false);
			if (item != null) {
				player.level().addFreshEntity(item);
			}
		}
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isAlive() && player.hasAttached(CONTENTS)) {
					drop(player, held(player), false);
				}
			}
		});
	}
}

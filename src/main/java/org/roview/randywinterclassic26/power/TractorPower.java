package org.roview.randywinterclassic26.power;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import org.roview.randywinterclassic26.charm.Charm;
import org.roview.randywinterclassic26.item.ModItems;

/**
 * Tractor Charm: a crop you break is planted again from a seed you carry (inventory or satchel). The harvest's own seed
 * counts: for a couple of seconds the spot waits for you to pick one up. Sneak to break a crop for good.
 */
public final class TractorPower {
	/** How long a spot waits for a seed, in ticks. */
	public static final int WAIT_TICKS = 40;

	/** A spot waiting to be replanted. */
	private static final class Spot {
		final ServerPlayer player;
		final ServerLevel level;
		final BlockPos pos;
		final BlockState sapling;
		final Item seed;
		int ticks;

		Spot(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState sapling, Item seed) {
			this.player = player;
			this.level = level;
			this.pos = pos;
			this.sapling = sapling;
			this.seed = seed;
		}
	}

	private static final List<Spot> WAITING = new ArrayList<>();

	private TractorPower() {
	}

	public static void init() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer && !player.isShiftKeyDown()
					&& player.mayBuild() && Charm.isWearing(player, ModItems.TRACTOR_CHARM)) {
				broke(serverPlayer, serverLevel, pos.immutable(), state);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(TractorPower::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WAITING.clear());
	}

	private static void broke(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
		BlockState sapling;
		if (state.is(Blocks.ATTACHED_MELON_STEM)) {
			sapling = Blocks.MELON_STEM.defaultBlockState();
		} else if (state.is(Blocks.ATTACHED_PUMPKIN_STEM)) {
			sapling = Blocks.PUMPKIN_STEM.defaultBlockState();
		} else if (state.is(Blocks.TORCHFLOWER) && level.getBlockState(pos.below()).is(Blocks.FARMLAND)) {
			// A ripe torchflower crop is the flower itself; one standing anywhere else is decoration.
			sapling = Blocks.TORCHFLOWER_CROP.defaultBlockState();
		} else if (state.is(Blocks.COCOA)) {
			sapling = state.setValue(CocoaBlock.AGE, 0);
		} else if (Crops.grows(state.getBlock())) {
			sapling = state.getBlock().defaultBlockState();
		} else {
			return;
		}
		if (state.is(Blocks.PITCHER_CROP) && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER) {
			pos = pos.below();
		}
		Item seed = sapling.getCloneItemStack(level, pos, false).getItem();
		if (seed != Items.AIR) {
			WAITING.add(new Spot(player, level, pos, sapling, seed));
		}
	}

	private static void tick(MinecraftServer server) {
		WAITING.removeIf(spot -> {
			ServerPlayer player = spot.player;
			if (++spot.ticks > WAIT_TICKS || player.isRemoved() || !player.isAlive() || player.level() != spot.level
					|| !Charm.isWearing(player, ModItems.TRACTOR_CHARM)) {
				return true;
			}
			if (!spot.level.getBlockState(spot.pos).isAir() || !spot.sapling.canSurvive(spot.level, spot.pos)
					|| !takeSeed(player, spot.seed)) {
				return false;
			}
			spot.level.setBlockAndUpdate(spot.pos, spot.sapling);
			spot.level.playSound(null, spot.pos, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 0.8F, 1.0F);
			return true;
		});
	}

	/** Uses up one seed from the inventory or a worn satchel. Creative players need one but keep it. */
	private static boolean takeSeed(ServerPlayer player, Item seed) {
		List<ItemStack> places = new ArrayList<>();
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			places.add(player.getInventory().getItem(i));
		}
		places.addAll(SatchelPower.contents(player).subList(0, SatchelPower.size(player)));
		for (ItemStack stack : places) {
			if (stack.is(seed)) {
				if (!player.hasInfiniteMaterials()) {
					stack.shrink(1);
				}
				return true;
			}
		}
		return false;
	}
}

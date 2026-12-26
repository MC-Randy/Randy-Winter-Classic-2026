package org.roview.randywinterclassic26.power;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import org.roview.randywinterclassic26.charm.Charm;
import org.roview.randywinterclassic26.item.ModItems;

/** Cropwhisperer Charm: five times the harvest from ripe crops you break or pick, and crops around you grow faster. */
public final class CropwhispererPower {
	public static final int MULTIPLIER = 5;
	/** How far the faster growth reaches, sideways and up or down. */
	public static final int RADIUS = 6;
	public static final int HEIGHT = 3;
	/** Crops near a wearer grow this many times as fast. */
	public static final int GROWTH_FACTOR = 3;
	private static final int INTERVAL = 20;

	private CropwhispererPower() {
	}

	public static void init() {
		// Every block and harvest loot table passes through here, with whoever broke or picked it.
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			BlockState state = context.getOptional(LootContextParams.BLOCK_STATE);
			if (state != null && Crops.ripe(state) && wearer(context) != null) {
				multiply(drops);
			}
		});
		// Breaking the top of a pitcher plant drops the harvest from the bottom half with nobody's name on it.
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel serverLevel && state.is(Blocks.PITCHER_CROP) && Crops.ripe(state)
					&& state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER && !player.preventsBlockDrops()
					&& Charm.isWearing(player, ModItems.CROPWHISPERER_CHARM)) {
				Block.popResource(serverLevel, pos.below(), new ItemStack(Items.PITCHER_PLANT, MULTIPLIER - 1));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(CropwhispererPower::tick);
	}

	private static ServerPlayer wearer(LootContext context) {
		Entity entity = context.getOptional(LootContextParams.THIS_ENTITY);
		if (entity == null) {
			entity = context.getOptional(LootContextParams.INTERACTING_ENTITY);
		}
		return entity instanceof ServerPlayer player && Charm.isWearing(player, ModItems.CROPWHISPERER_CHARM) ? player : null;
	}

	private static void multiply(List<ItemStack> drops) {
		List<ItemStack> extra = new ArrayList<>();
		for (ItemStack stack : drops) {
			int total = stack.getCount() * MULTIPLIER;
			stack.setCount(Math.min(total, stack.getMaxStackSize()));
			for (total -= stack.getCount(); total > 0; total -= stack.getMaxStackSize()) {
				extra.add(stack.copyWithCount(Math.min(total, stack.getMaxStackSize())));
			}
		}
		drops.addAll(extra);
	}

	/**
	 * Gives nearby crops extra random ticks, so light, water and farmland matter as usual. A block gets one vanilla tick
	 * in about 4096 / randomTickSpeed ticks; the extra ones are added at that rate. Two wearers don't stack.
	 */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % INTERVAL != 0) {
			return;
		}
		Set<GlobalPos> done = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			int speed = player.level().getGameRules().get(GameRules.RANDOM_TICK_SPEED);
			grow(player, (GROWTH_FACTOR - 1) * INTERVAL * speed / 4096.0F, done);
		}
	}

	/** Gives each crop in the player's reach not yet in {@code done} an extra random tick with this chance. */
	public static void grow(ServerPlayer player, float chance, Set<GlobalPos> done) {
		if (!player.isAlive() || player.isSpectator() || !Charm.isWearing(player, ModItems.CROPWHISPERER_CHARM)) {
			return;
		}
		ServerLevel level = player.level();
		BlockPos centre = player.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-RADIUS, -HEIGHT, -RADIUS), centre.offset(RADIUS, HEIGHT, RADIUS))) {
			if (level.isLoaded(pos) && Crops.grows(level.getBlockState(pos).getBlock())
					&& done.add(GlobalPos.of(level.dimension(), pos.immutable())) && level.getRandom().nextFloat() < chance) {
				level.getBlockState(pos).randomTick(level, pos.immutable(), level.getRandom());
			}
		}
	}
}

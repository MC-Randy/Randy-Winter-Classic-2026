package org.roview.randywinterclassic26.power;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Which blocks the farming charms count as crops. */
final class Crops {
	private Crops() {
	}

	/** Planted things that grow by random ticks (stems included). */
	static boolean grows(Block block) {
		return block instanceof CropBlock || block instanceof NetherWartBlock || block instanceof CocoaBlock
				|| block instanceof SweetBerryBushBlock || block instanceof StemBlock || block instanceof PitcherCropBlock;
	}

	/**
	 * Fully grown, with a harvest that had to be grown: placing what drops and breaking it again gets nothing extra.
	 * So no melons or pumpkins, and no ripe torchflower (it's the flower itself, which can be placed).
	 */
	static boolean ripe(BlockState state) {
		if (state.getBlock() instanceof CropBlock crop) {
			return crop.isMaxAge(state);
		}
		if (state.is(Blocks.NETHER_WART)) {
			return state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
		}
		if (state.is(Blocks.COCOA)) {
			return state.getValue(CocoaBlock.AGE) >= CocoaBlock.MAX_AGE;
		}
		if (state.is(Blocks.SWEET_BERRY_BUSH)) {
			// It can be picked one stage before it's full.
			return state.getValue(SweetBerryBushBlock.AGE) >= 2;
		}
		return state.is(Blocks.PITCHER_CROP) && state.getValue(PitcherCropBlock.AGE) >= PitcherCropBlock.MAX_AGE;
	}
}

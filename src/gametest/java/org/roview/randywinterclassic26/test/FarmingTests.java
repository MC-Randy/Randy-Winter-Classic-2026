package org.roview.randywinterclassic26.test;

import java.util.HashSet;
import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import org.roview.randywinterclassic26.item.ModItems;
import org.roview.randywinterclassic26.power.CropwhispererPower;
import org.roview.randywinterclassic26.power.SatchelPower;

/** Cropwhisperer and Tractor. */
public class FarmingTests {
	private static final BlockPos CROP = new BlockPos(3, 2, 3);

	private static ServerPlayer farmer(GameTestHelper helper, Item... charms) {
		TestSupport.floor(helper);
		ServerPlayer player = TestSupport.survivalPlayer(helper);
		if (charms.length > 0) {
			TestSupport.equip(player, charms);
		}
		return player;
	}

	private static void plant(GameTestHelper helper, BlockState crop) {
		helper.setBlock(CROP.below(), crop.is(Blocks.NETHER_WART) ? Blocks.SOUL_SAND : Blocks.FARMLAND);
		helper.setBlock(CROP, crop);
	}

	private static BlockState wheat(int age) {
		return Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, age);
	}

	private static BlockState carrots(int age) {
		return Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE, age);
	}

	private static int dropped(GameTestHelper helper, Item item) {
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(CROP)).inflate(3),
				entity -> entity.getItem().is(item)).stream().mapToInt(entity -> entity.getItem().getCount()).sum();
	}

	private static void clearItems(GameTestHelper helper) {
		helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(CROP)).inflate(4))
				.forEach(ItemEntity::discard);
	}

	private static void done(GameTestHelper helper, ServerPlayer player) {
		clearItems(helper);
		TestSupport.remove(player);
		helper.succeed();
	}

	@GameTest
	public void cropwhispererMultipliesRipeCropsOnly(GameTestHelper helper) {
		ServerPlayer player = farmer(helper, ModItems.CROPWHISPERER_CHARM);
		BlockPos pos = helper.absolutePos(CROP);
		plant(helper, wheat(7));
		player.gameMode.destroyBlock(pos);
		helper.assertValueEqual(dropped(helper, Items.WHEAT), 5, "ripe wheat");
		helper.assertValueEqual(dropped(helper, Items.WHEAT_SEEDS) % 5, 0, "seeds come in fives");
		clearItems(helper);
		plant(helper, wheat(3));
		player.gameMode.destroyBlock(pos);
		helper.assertValueEqual(dropped(helper, Items.WHEAT_SEEDS), 1, "unripe wheat");
		clearItems(helper);
		plant(helper, Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 3));
		player.gameMode.destroyBlock(pos);
		int warts = dropped(helper, Items.NETHER_WART);
		helper.assertTrue(warts >= 10 && warts % 5 == 0, "nether wart: " + warts);
		clearItems(helper);
		// Melons and placeable things are never multiplied.
		helper.setBlock(CROP, Blocks.TORCHFLOWER);
		player.gameMode.destroyBlock(pos);
		helper.assertValueEqual(dropped(helper, Items.TORCHFLOWER), 1, "torchflower");
		done(helper, player);
	}

	@GameTest
	public void cropsAreNormalWithoutTheCharms(GameTestHelper helper) {
		ServerPlayer player = farmer(helper);
		player.getInventory().add(new ItemStack(Items.WHEAT_SEEDS, 3));
		plant(helper, wheat(7));
		player.gameMode.destroyBlock(helper.absolutePos(CROP));
		helper.assertValueEqual(dropped(helper, Items.WHEAT), 1, "wheat");
		helper.runAfterDelay(5, () -> {
			helper.assertBlockPresent(Blocks.AIR, CROP);
			done(helper, player);
		});
	}

	@GameTest
	public void pickingBerriesIsMultiplied(GameTestHelper helper) {
		ServerPlayer player = farmer(helper, ModItems.CROPWHISPERER_CHARM);
		helper.setBlock(CROP.below(), Blocks.GRASS_BLOCK);
		helper.setBlock(CROP, Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3));
		BlockPos pos = helper.absolutePos(CROP);
		player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false));
		int berries = dropped(helper, Items.SWEET_BERRIES);
		helper.assertTrue(berries >= 10 && berries % 5 == 0, "berries: " + berries);
		done(helper, player);
	}

	@GameTest
	public void eitherHalfOfAPitcherPlantGivesFive(GameTestHelper helper) {
		ServerPlayer player = farmer(helper, ModItems.CROPWHISPERER_CHARM);
		BlockState lower = Blocks.PITCHER_CROP.defaultBlockState().setValue(PitcherCropBlock.AGE, 4);
		plant(helper, lower);
		helper.setBlock(CROP.above(), lower.setValue(PitcherCropBlock.HALF, DoubleBlockHalf.UPPER));
		player.gameMode.destroyBlock(helper.absolutePos(CROP.above()));
		helper.runAfterDelay(3, () -> {
			helper.assertValueEqual(dropped(helper, Items.PITCHER_PLANT), 5, "from the top half");
			clearItems(helper);
			plant(helper, lower);
			helper.setBlock(CROP.above(), lower.setValue(PitcherCropBlock.HALF, DoubleBlockHalf.UPPER));
			player.gameMode.destroyBlock(helper.absolutePos(CROP));
			helper.runAfterDelay(3, () -> {
				helper.assertValueEqual(dropped(helper, Items.PITCHER_PLANT), 5, "from the bottom half");
				done(helper, player);
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void tractorReplantsFromWhatYouCarry(GameTestHelper helper) {
		ServerPlayer player = farmer(helper, ModItems.TRACTOR_CHARM);
		player.getInventory().add(new ItemStack(Items.CARROT, 3));
		plant(helper, carrots(7));
		player.gameMode.destroyBlock(helper.absolutePos(CROP));
		helper.runAfterDelay(3, () -> {
			helper.assertBlockState(CROP, carrots(0));
			helper.assertValueEqual(player.getInventory().countItem(Items.CARROT), 2, "one carrot planted");
			// Nothing to plant at first; a seed picked up a moment later does it.
			plant(helper, wheat(7));
			player.gameMode.destroyBlock(helper.absolutePos(CROP));
			helper.runAfterDelay(5, () -> {
				helper.assertBlockPresent(Blocks.AIR, CROP);
				player.getInventory().add(new ItemStack(Items.WHEAT_SEEDS));
				helper.runAfterDelay(3, () -> {
					helper.assertBlockState(CROP, wheat(0));
					helper.assertValueEqual(player.getInventory().countItem(Items.WHEAT_SEEDS), 0, "seed used");
					done(helper, player);
				});
			});
		});
	}

	@GameTest(maxTicks = 120)
	public void tractorGivesUpAndSneakingSkips(GameTestHelper helper) {
		ServerPlayer player = farmer(helper, ModItems.TRACTOR_CHARM);
		plant(helper, carrots(7));
		player.gameMode.destroyBlock(helper.absolutePos(CROP));
		helper.runAfterDelay(45, () -> {
			player.getInventory().add(new ItemStack(Items.CARROT, 3));
			helper.runAfterDelay(3, () -> {
				helper.assertBlockPresent(Blocks.AIR, CROP);
				plant(helper, carrots(7));
				player.setShiftKeyDown(true);
				player.gameMode.destroyBlock(helper.absolutePos(CROP));
				helper.runAfterDelay(3, () -> {
					helper.assertBlockPresent(Blocks.AIR, CROP);
					helper.assertValueEqual(player.getInventory().countItem(Items.CARROT), 3, "carrots");
					done(helper, player);
				});
			});
		});
	}

	@GameTest
	public void bothTogetherReplantFromASatchel(GameTestHelper helper) {
		ServerPlayer player = farmer(helper, ModItems.CROPWHISPERER_CHARM, ModItems.TRACTOR_CHARM, ModItems.BASIC_SATCHEL_CHARM);
		SatchelPower.contents(player).set(0, new ItemStack(Items.CARROT, 2));
		plant(helper, carrots(7));
		player.gameMode.destroyBlock(helper.absolutePos(CROP));
		int carrots = dropped(helper, Items.CARROT);
		helper.assertTrue(carrots >= 5 && carrots % 5 == 0, "carrots: " + carrots);
		helper.runAfterDelay(3, () -> {
			helper.assertBlockState(CROP, carrots(0));
			helper.assertValueEqual(SatchelPower.contents(player).get(0).getCount(), 1, "carrots left in the satchel");
			done(helper, player);
		});
	}

	@GameTest(structure = "randywinterclassic26-test:long_range")
	public void extraGrowthReachesNearbyCropsOnly(GameTestHelper helper) {
		ServerPlayer player = farmer(helper);
		BlockPos near = new BlockPos(3, 2, 3);
		BlockPos far = new BlockPos(3, 2, 3 + CropwhispererPower.RADIUS + 6);
		for (BlockPos pos : List.of(near, far)) {
			helper.setBlock(pos.below(), Blocks.SOUL_SAND);
			helper.setBlock(pos, Blocks.NETHER_WART);
		}
		player.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(near.west())));
		grow(player);
		helper.assertBlockState(near, Blocks.NETHER_WART.defaultBlockState()); // control: not worn
		TestSupport.equip(player, ModItems.CROPWHISPERER_CHARM);
		grow(player);
		helper.assertBlockState(near, Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 3));
		helper.assertBlockState(far, Blocks.NETHER_WART.defaultBlockState());
		done(helper, player);
	}

	/** Enough sure extra ticks that nether wart (one in ten) ripens. */
	private static void grow(ServerPlayer player) {
		for (int i = 0; i < 300; i++) {
			CropwhispererPower.grow(player, 1.0F, new HashSet<>());
		}
	}
}

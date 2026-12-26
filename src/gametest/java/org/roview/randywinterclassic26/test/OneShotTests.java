package org.roview.randywinterclassic26.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

import org.roview.randywinterclassic26.item.ModItems;
import org.roview.randywinterclassic26.power.HeartbeamPower;

/** One Shot. Its range reaches other tests, so each runs alone. */
public class OneShotTests {
	private static final int AFTER = HeartbeamPower.CHARGE_TICKS + HeartbeamPower.FIRE_TICKS + 3;

	/** A wearer on a stone floor, facing +X down the lane at z = 3. */
	private static ServerPlayer shooter(GameTestHelper helper) {
		TestSupport.floor(helper);
		ServerPlayer player = TestSupport.player(helper, GameType.SURVIVAL, new Vec3(1.5, 1, 3.5));
		TestSupport.face(player, -90.0F);
		TestSupport.equip(player, ModItems.HEARTBEAM_CHARM);
		return player;
	}

	/** A motionless husk with 200 health and heavy armor. */
	private static Husk husk(GameTestHelper helper, double x) {
		Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(x, 1, 3.5));
		husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
		husk.getAttribute(Attributes.ARMOR).setBaseValue(30.0);
		husk.setHealth(200.0F);
		return husk;
	}

	private static void wall(GameTestHelper helper, int x, net.minecraft.world.level.block.Block block) {
		for (int y = 1; y <= 4; y++) {
			for (int z = 1; z <= 5; z++) {
				helper.setBlock(x, y, z, block);
			}
		}
	}

	private static void done(GameTestHelper helper, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			TestSupport.remove(player);
		}
		helper.succeed();
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_recoil", maxTicks = 80)
	public void firingThrowsTheShooterBack(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		helper.runAfterDelay(HeartbeamPower.CHARGE_TICKS - 5, () -> {
			helper.assertTrue(player.getDeltaMovement().x > -0.1, "thrown back while still charging (control)");
			helper.runAfterDelay(7, () -> {
				// Facing +X, so the throw is towards -X, with a hop.
				helper.assertTrue(player.getDeltaMovement().x < -0.3, "no recoil: " + player.getDeltaMovement());
				done(helper, player);
			});
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_aim_is_locked", maxTicks = 80)
	public void turningDoesNotMoveTheBeam(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		Husk aimedAt = husk(helper, 6.5);
		Husk turnedTo = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(1.5, 1, 6.5));
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		// Now face +Z, at the other husk, while it charges.
		TestSupport.face(player, 0.0F);
		helper.runAfterDelay(AFTER, () -> {
			helper.assertFalse(aimedAt.isAlive(), "the beam left where it was aimed");
			helper.assertValueEqual(turnedTo.getHealth(), turnedTo.getMaxHealth(), "health of the one turned to");
			done(helper, player);
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_bounces", maxTicks = 80)
	public void bouncesOffObsidianAtAnAngle(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		// Facing halfway between +X and +Z, at a wall along z = 6: it turns towards +X and -Z.
		TestSupport.face(player, -45.0F);
		for (int x = 1; x <= 7; x++) {
			for (int y = 1; y <= 4; y++) {
				helper.setBlock(x, y, 6, Blocks.OBSIDIAN);
			}
		}
		Husk banked = husk(helper, 6.5);
		Husk behind = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(5.5, 1, 7.5));
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		helper.runAfterDelay(AFTER, () -> {
			helper.assertFalse(banked.isAlive(), "the bank shot missed");
			helper.assertValueEqual(behind.getHealth(), behind.getMaxHealth(), "health behind the mirror");
			helper.assertTrue(player.isAlive(), "an angled bounce hit the shooter");
			for (int x = 1; x <= 7; x++) {
				helper.assertBlockPresent(Blocks.OBSIDIAN, new BlockPos(x, 2, 6));
			}
			done(helper, player);
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_seams")
	public void landingOnTheSeamBetweenTwoMirrorsStillBouncesOffTheFront(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		for (int x = 1; x <= 7; x++) {
			for (int y = 1; y <= 4; y++) {
				helper.setBlock(x, y, 6, Blocks.OBSIDIAN);
			}
		}
		// Shots at exactly 45 degrees from starts that put the hit on, and right beside, the joins between blocks.
		Vec3 look = new Vec3(1.0, 0.0, 1.0).normalize();
		for (double x = 1.0; x <= 4.0; x += 1.0) {
			for (double nudge : new double[] {-1.0E-9, 0.0, 1.0E-9}) {
				Vec3 from = Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO)).add(x + nudge, 2.1, 4.0);
				var legs = HeartbeamPower.path(player, from, look, true);
				var bounced = legs.get(1);
				helper.assertTrue(bounced.to().x > bounced.from().x + 0.5 && bounced.to().z < bounced.from().z - 0.5,
						"from x=" + x + " + " + nudge + " it went " + bounced.to().subtract(bounced.from()));
			}
		}
		done(helper, player);
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_comes_back", maxTicks = 80)
	public void aHeadOnShotComesBackEvenThroughTeamRules(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		var scoreboard = helper.getLevel().getScoreboard();
		var team = scoreboard.addPlayerTeam("oneshot");
		team.setAllowFriendlyFire(false);
		scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
		wall(helper, 4, Blocks.CRYING_OBSIDIAN);
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		helper.runAfterDelay(AFTER, () -> {
			scoreboard.removePlayerTeam(team);
			helper.assertFalse(player.isAlive(), "their own reflected beam spared them");
			var source = player.getLastDamageSource();
			helper.assertTrue(source != null && source.is(HeartbeamPower.REFLECTED_DAMAGE_TYPE), "died of " + source);
			helper.assertBlockPresent(Blocks.CRYING_OBSIDIAN, new BlockPos(4, 2, 3));
			done(helper, player);
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_bounce_limit")
	public void bouncesAreLimitedAndShareTheRange(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		wall(helper, 0, Blocks.OBSIDIAN);
		wall(helper, 4, Blocks.OBSIDIAN);
		Vec3 look = player.getViewVector(1.0F);
		var legs = HeartbeamPower.path(player, HeartbeamPower.origin(player, 1.0F, look), look, true);
		helper.assertValueEqual(legs.size(), HeartbeamPower.MAX_BOUNCES + 1, "stretches between two mirrors");
		double length = legs.stream().mapToDouble(leg -> leg.from().distanceTo(leg.to())).sum();
		helper.assertTrue(length <= HeartbeamPower.RANGE, "travelled " + length);
		done(helper, player);
	}

	private static void setDragonKilledBefore(GameTestHelper helper, boolean killed) {
		try {
			var fight = helper.getLevel().getServer().getLevel(Level.END).getDragonFight();
			var field = fight.getClass().getDeclaredField("hasPreviouslyKilledDragon");
			field.setAccessible(true);
			field.setBoolean(fight, killed);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_first_dragon", maxTicks = 120)
	public void sparesOnlyTheFirstDragon(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		var dragon = helper.spawnWithNoFreeWill(EntityTypes.ENDER_DRAGON, new Vec3(6.5, 1, 3.5));
		setDragonKilledBefore(helper, false);
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		helper.runAfterDelay(AFTER, () -> {
			helper.assertValueEqual(dragon.getHealth(), dragon.getMaxHealth(), "the first dragon's health");
			// A later dragon: the same shot from a second shooter, as the first is recharging.
			setDragonKilledBefore(helper, true);
			ServerPlayer second = TestSupport.player(helper, GameType.SURVIVAL, new Vec3(1.5, 1, 3.5));
			TestSupport.face(second, -90.0F);
			TestSupport.equip(second, ModItems.HEARTBEAM_CHARM);
			helper.assertTrue(HeartbeamPower.fire(second), "second beam didn't start");
			helper.runAfterDelay(AFTER, () -> {
				setDragonKilledBefore(helper, false);
				helper.assertTrue(dragon.getHealth() < dragon.getMaxHealth() / 2, "a later dragon was spared: " + dragon.getHealth());
				dragon.discard();
				done(helper, player, second);
			});
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_kills_and_has_cooldown", maxTicks = 80)
	public void killsAndHasCooldown(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		Husk husk = husk(helper, 6.5);
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		helper.assertFalse(HeartbeamPower.fire(player), "beam fired again during its cooldown");
		helper.runAfterDelay(AFTER, () -> {
			helper.assertFalse(husk.isAlive(), "an armored 200 health husk survived");
			done(helper, player);
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_destroys_what_is_in_its_path", maxTicks = 80)
	public void destroysWhatIsInItsPath(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		wall(helper, 3, Blocks.STONE_BRICKS);
		helper.setBlock(4, 2, 3, Blocks.CHEST);
		helper.getLevel().getBlockEntity(helper.absolutePos(new BlockPos(4, 2, 3)), net.minecraft.world.level.block.entity.BlockEntityTypes.CHEST)
				.ifPresent((ChestBlockEntity chest) -> chest.setItem(0, new ItemStack(Items.DIAMOND, 5)));
		Entity cart = helper.spawn(EntityTypes.CHEST_MINECART, new Vec3(5.5, 1, 3.5));
		((net.minecraft.world.Container) cart).setItem(0, new ItemStack(Items.EMERALD, 5));
		ItemEntity treasure = helper.spawnItem(ModItems.SHRIMP_CHARM, new Vec3(6.5, 2, 3.5));
		ItemEntity dropped = helper.spawnItem(Items.APPLE, new Vec3(5.5, 2, 3.5)); // not a diamond: it would merge with the chest's spilled diamonds
		Entity orb = helper.spawn(EntityTypes.EXPERIENCE_ORB, new Vec3(5.5, 2, 3.5));
		// Held in place, or it would drift to the shooter and be picked up.
		Vec3 spot = orb.position();
		helper.onEachTick(() -> {
			if (orb.isAlive()) {
				orb.setPos(spot);
				orb.setDeltaMovement(Vec3.ZERO);
			}
		});
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		helper.runAfterDelay(AFTER, () -> {
			helper.assertTrue(orb.isAlive(), "experience was erased");
			orb.discard();
			for (int y = 1; y <= 3; y++) {
				for (int z = 2; z <= 4; z++) {
					helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, y, z));
				}
			}
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 2, 3));
			helper.assertBlockPresent(Blocks.STONE_BRICKS, new BlockPos(3, 4, 3)); // above the 3x3
			helper.assertBlockPresent(Blocks.STONE_BRICKS, new BlockPos(3, 2, 1)); // beside it
			helper.assertFalse(cart.isAlive(), "the minecart survived");
			helper.assertTrue(treasure.isAlive(), "a dropped treasure was destroyed");
			helper.assertTrue(dropped.isAlive(), "a dropped item was destroyed");
			// The chest's contents spilled out instead of vanishing.
			int spilled = helper.getLevel().getEntitiesOfClass(ItemEntity.class, treasure.getBoundingBox().inflate(8),
					item -> item != dropped && item.getItem().is(Items.DIAMOND)).stream().mapToInt(item -> item.getItem().getCount()).sum();
			helper.assertValueEqual(spilled, 5, "diamonds that spilled from the chest");
			helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, treasure.getBoundingBox().inflate(8),
					item -> item != treasure && item != dropped).size() > 0, "the destroyed blocks dropped nothing");
			treasure.discard();
			dropped.discard();
			done(helper, player);
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_stops_at_unbreakable_blocks", maxTicks = 80)
	public void stopsAtUnbreakableBlocks(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		wall(helper, 4, Blocks.BEDROCK);
		Husk behind = husk(helper, 6.5);
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		helper.runAfterDelay(AFTER, () -> {
			helper.assertBlockPresent(Blocks.BEDROCK, new BlockPos(4, 2, 3));
			helper.assertValueEqual(behind.getHealth(), 200.0F, "health behind bedrock");
			done(helper, player);
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_spares_blocks_with_griefing_off", maxTicks = 100)
	public void sparesBlocksWithGriefingOff(GameTestHelper helper) {
		var rules = helper.getLevel().getGameRules();
		var server = helper.getLevel().getServer();
		rules.set(HeartbeamPower.GRIEFING, false, server);
		ServerPlayer player = shooter(helper);
		wall(helper, 3, Blocks.STONE);
		Husk near = husk(helper, 4.5);
		wall(helper, 5, Blocks.STONE);
		wall(helper, 6, Blocks.STONE);
		Husk far = husk(helper, 7.5);
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		helper.runAfterDelay(AFTER, () -> {
			rules.set(HeartbeamPower.GRIEFING, true, server);
			helper.assertBlockPresent(Blocks.STONE, new BlockPos(3, 2, 3));
			helper.assertFalse(near.isAlive(), "beam didn't pierce a thin wall");
			helper.assertValueEqual(far.getHealth(), 200.0F, "health behind three blocks");
			done(helper, player);
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_is_survived_by_totem_and_viltrumite", maxTicks = 80)
	public void isSurvivedByTotemAndViltrumite(GameTestHelper helper) {
		ServerPlayer player = shooter(helper);
		Husk blessed = husk(helper, 3.5);
		blessed.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		ServerPlayer viltrumite = TestSupport.player(helper, GameType.SURVIVAL, new Vec3(5.5, 1, 3.5));
		TestSupport.equip(viltrumite, ModItems.SHRIMP_CHARM);
		ServerPlayer phoenix = TestSupport.player(helper, GameType.SURVIVAL, new Vec3(7.5, 1, 3.5));
		TestSupport.equip(phoenix, ModItems.PHOENIX_CHARM);
		helper.runAfterDelay(3, () -> {
			viltrumite.setHealth(viltrumite.getMaxHealth());
			helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
			helper.runAfterDelay(AFTER, () -> {
				helper.assertTrue(blessed.isAlive() && blessed.getOffhandItem().isEmpty(), "the totem didn't save its holder");
				float lost = viltrumite.getMaxHealth() - viltrumite.getHealth();
				// Some healing happens between the shot and now.
				helper.assertTrue(viltrumite.isAlive() && lost > HeartbeamPower.VILTRUMITE_DAMAGE - 10 && lost <= HeartbeamPower.VILTRUMITE_DAMAGE,
						"Viltrumite lost " + lost);
				helper.assertTrue(phoenix.isAlive() && phoenix.getHealth() > 0, "Phoenix didn't save");
				done(helper, player, viltrumite, phoenix);
			});
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_one_shot_cooldown_survives_death", maxTicks = 40)
	public void cooldownSurvivesDeath(GameTestHelper helper) {
		ServerPlayer player = TestSupport.survivalPlayer(helper);
		TestSupport.equip(player, ModItems.HEARTBEAM_CHARM);
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		player.kill(helper.getLevel());
		ServerPlayer again = TestSupport.respawn(player, false, Entity.RemovalReason.KILLED);
		helper.assertFalse(HeartbeamPower.fire(again), "dying reset the cooldown");
		done(helper, again);
	}
}

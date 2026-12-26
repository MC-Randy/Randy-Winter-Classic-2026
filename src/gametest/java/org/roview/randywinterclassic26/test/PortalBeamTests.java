package org.roview.randywinterclassic26.test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import org.roview.randywinterclassic26.item.ModItems;
import org.roview.randywinterclassic26.power.HeartbeamPower;
import org.roview.randywinterclassic26.power.PortalPower;

/** One Shot through Portal Charm portals. The portals belong to someone else, who is offline. */
public class PortalBeamTests {
	private static final String LONG = "randywinterclassic26-test:long_range";
	private static final int AFTER = HeartbeamPower.CHARGE_TICKS + HeartbeamPower.FIRE_TICKS + 3;

	/** Stands at z = 3 facing +X, at a wall at x = 5 (its beam meets the block at y = 2). */
	private static ServerPlayer shooter(GameTestHelper helper, Block entryWall) {
		TestSupport.floor(helper);
		ServerPlayer player = TestSupport.player(helper, GameType.SURVIVAL, new Vec3(1.5, 1, 3.5));
		TestSupport.face(player, -90.0F);
		TestSupport.equip(player, ModItems.HEARTBEAM_CHARM);
		for (int y = 1; y <= 4; y++) {
			for (int z = 1; z <= 5; z++) {
				helper.setBlock(5, y, z, entryWall);
			}
		}
		return player;
	}

	private static void portal(GameTestHelper helper, UUID owner, int colour, BlockPos first, Direction face) {
		PortalPower.restore(helper.getLevel().getServer(), owner, colour, new PortalPower.Portal(helper.getLevel().dimension(),
				helper.absolutePos(first), face, face.getAxis() == Direction.Axis.Y ? 1 : 2));
	}

	/** The blue portal on the wall ahead of the shooter. */
	private static UUID entry(GameTestHelper helper) {
		UUID owner = UUID.randomUUID();
		portal(helper, owner, PortalPower.BLUE, new BlockPos(4, 1, 3), Direction.WEST);
		return owner;
	}

	/** An orange portal on a wall at z = 8 that faces +Z. */
	private static void exitSouth(GameTestHelper helper, UUID owner) {
		helper.setBlock(4, 1, 8, Blocks.STONE_BRICKS);
		helper.setBlock(4, 2, 8, Blocks.STONE_BRICKS);
		portal(helper, owner, PortalPower.ORANGE, new BlockPos(4, 1, 9), Direction.SOUTH);
	}

	private static Husk husk(GameTestHelper helper, double x, double y, double z) {
		Husk husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(x, y, z));
		husk.setNoGravity(true);
		return husk;
	}

	private static void shoot(GameTestHelper helper, ServerPlayer player, UUID owner, Runnable check) {
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		helper.runAfterDelay(AFTER, () -> {
			check.run();
			PortalPower.clear(owner);
			TestSupport.remove(player);
			helper.succeed();
		});
	}

	private static List<HeartbeamPower.Leg> path(ServerPlayer player) {
		Vec3 look = player.getViewVector(1.0F);
		return HeartbeamPower.path(player, HeartbeamPower.origin(player, 1.0F, look), look, true);
	}

	@GameTest(environment = "randywinterclassic26-test:alone_portal_beam_passes", structure = LONG, maxTicks = 80)
	public void goesThroughALinkedPairAndSparesTheirWalls(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, Blocks.STONE_BRICKS);
		UUID owner = entry(helper);
		exitSouth(helper, owner);
		Husk through = husk(helper, 4.5, 1, 15.5);
		Husk behind = husk(helper, 7.5, 1, 3.5);
		shoot(helper, player, owner, () -> {
			helper.assertFalse(through.isAlive(), "nothing came out of the exit");
			helper.assertTrue(behind.isAlive(), "the beam carried on through the entry wall");
			helper.assertTrue(player.isAlive(), "hit the shooter");
			for (int y = 1; y <= 2; y++) {
				helper.assertBlockPresent(Blocks.STONE_BRICKS, new BlockPos(5, y, 3));
				helper.assertBlockPresent(Blocks.STONE_BRICKS, new BlockPos(4, y, 8));
			}
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_portal_beam_lone", structure = LONG, maxTicks = 80)
	public void aLonePortalIsJustWall(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, Blocks.STONE_BRICKS);
		UUID owner = entry(helper);
		Husk behind = husk(helper, 7.5, 1, 3.5);
		shoot(helper, player, owner, () -> {
			helper.assertFalse(behind.isAlive(), "stopped at a portal that leads nowhere");
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(5, 2, 3));
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_portal_beam_obsidian", structure = LONG, maxTicks = 80)
	public void aPortalOnObsidianLetsItThroughInsteadOfBouncing(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, Blocks.OBSIDIAN);
		UUID owner = entry(helper);
		exitSouth(helper, owner);
		Husk through = husk(helper, 4.5, 1, 15.5);
		shoot(helper, player, owner, () -> {
			helper.assertFalse(through.isAlive(), "didn't come out");
			helper.assertTrue(player.isAlive(), "bounced back instead");
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_portal_beam_floor", structure = LONG, maxTicks = 80)
	public void comesOutOfAFloorGoingUp(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, Blocks.STONE_BRICKS);
		UUID owner = entry(helper);
		portal(helper, owner, PortalPower.ORANGE, new BlockPos(3, 1, 10), Direction.UP);
		Husk above = husk(helper, 3.5, 3, 10.5);
		Husk ahead = husk(helper, 3.5, 1, 14.5);
		shoot(helper, player, owner, () -> {
			helper.assertFalse(above.isAlive(), "didn't come up");
			helper.assertTrue(ahead.isAlive(), "went sideways out of a floor portal");
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_portal_beam_self", structure = LONG, maxTicks = 80)
	public void canComeOutOntoTheShooter(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, Blocks.STONE_BRICKS);
		UUID owner = entry(helper);
		helper.setBlock(1, 5, 3, Blocks.STONE_BRICKS);
		portal(helper, owner, PortalPower.ORANGE, new BlockPos(1, 4, 3), Direction.DOWN);
		shoot(helper, player, owner, () -> helper.assertFalse(player.isAlive(), "their own beam from above spared them"));
	}

	@GameTest(environment = "randywinterclassic26-test:alone_portal_beam_loop", structure = LONG)
	public void facingPortalsRunOutInsteadOfLooping(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, Blocks.STONE_BRICKS);
		UUID owner = entry(helper);
		helper.setBlock(0, 1, 3, Blocks.STONE_BRICKS);
		helper.setBlock(0, 2, 3, Blocks.STONE_BRICKS);
		portal(helper, owner, PortalPower.ORANGE, new BlockPos(1, 1, 3), Direction.EAST);
		List<HeartbeamPower.Leg> legs = path(player);
		double length = legs.stream().mapToDouble(leg -> leg.from().distanceTo(leg.to())).sum();
		helper.assertTrue(legs.size() > 10 && legs.size() <= HeartbeamPower.MAX_PASSES + 1, "stretches: " + legs);
		helper.assertTrue(length <= HeartbeamPower.RANGE, "travelled " + length);
		PortalPower.clear(owner);
		TestSupport.remove(player);
		helper.succeed();
	}

	@GameTest
	public void everyPairOfPortalFacesTurnsProperly(GameTestHelper helper) {
		Vec3 slanted = new Vec3(0.3, -0.5, 0.8);
		for (Direction entry : Direction.values()) {
			for (Direction exit : Direction.values()) {
				Vec3 out = PortalPower.turn(entry.getUnitVec3().scale(-1.0), entry, exit);
				helper.assertTrue(out.distanceTo(exit.getUnitVec3()) < 1.0E-6, entry + " to " + exit + " came out " + out);
				helper.assertTrue(Math.abs(PortalPower.turn(slanted, entry, exit).length() - slanted.length()) < 1.0E-6,
						entry + " to " + exit + " changed the speed");
			}
		}
		helper.succeed();
	}

	@GameTest(environment = "randywinterclassic26-test:alone_portal_beam_walk", structure = LONG, maxTicks = 80)
	public void walkingThroughAPortalEndsTheShot(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, Blocks.STONE_BRICKS);
		UUID owner = entry(helper);
		exitSouth(helper, owner);
		Vec3 start = player.position();
		helper.assertTrue(HeartbeamPower.fire(player), "beam didn't start");
		// Walk into the entry a little each tick.
		for (int i = 1; i <= 6; i++) {
			int step = i;
			helper.runAfterDelay(i, () -> {
				if (player.getZ() < start.z + 3) {
					player.setPos(start.x + Math.min(step * 0.7, 3.2), start.y, start.z);
				}
			});
		}
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(player.getZ() > start.z + 3, "didn't go through: " + player.position());
			helper.assertFalse(HeartbeamPower.firing(player), "still firing on the far side");
			PortalPower.clear(owner);
			TestSupport.remove(player);
			helper.succeed();
		});
	}

	@GameTest(environment = "randywinterclassic26-test:alone_portal_beam_nether", structure = LONG, maxTicks = 160)
	public void crossesIntoTheNether(GameTestHelper helper) {
		ServerPlayer player = shooter(helper, Blocks.STONE_BRICKS);
		UUID owner = entry(helper);
		ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
		// A little room built in the Nether: the exit on a wall, glass in the way, and someone beyond it.
		BlockPos base = new BlockPos(helper.absolutePos(BlockPos.ZERO).getX(), 80, helper.absolutePos(BlockPos.ZERO).getZ());
		List<ChunkPos> chunks = new ArrayList<>();
		for (int z = 0; z <= 16; z += 8) {
			chunks.add(ChunkPos.containing(base.offset(0, 0, z)));
		}
		chunks.forEach(chunk -> nether.getChunkSource().addTicketWithRadius(TicketType.PORTAL, chunk, 2));
		for (int x = -2; x <= 2; x++) {
			for (int y = -1; y <= 4; y++) {
				for (int z = 0; z <= 14; z++) {
					nether.setBlockAndUpdate(base.offset(x, y, z), (y == -1 || z == 0 ? Blocks.NETHER_BRICKS : Blocks.AIR).defaultBlockState());
				}
			}
		}
		nether.setBlockAndUpdate(base.offset(0, 1, 4), Blocks.GLASS.defaultBlockState());
		PortalPower.restore(nether.getServer(), owner, PortalPower.ORANGE,
				new PortalPower.Portal(Level.NETHER, base.offset(0, 0, 1), Direction.SOUTH, 2));
		Husk husk = EntityTypes.HUSK.create(nether, EntitySpawnReason.COMMAND);
		husk.snapTo(Vec3.atBottomCenterOf(base.offset(0, 0, 8)));
		husk.setNoAi(true);
		husk.setPersistenceRequired();
		nether.addFreshEntity(husk);
		helper.runAfterDelay(20, () -> {
			List<HeartbeamPower.Leg> legs = path(player);
			helper.assertValueEqual(legs.getLast().dimension(), Level.NETHER, "where it ends");
			helper.assertTrue(HeartbeamPower.sees(player, legs), "the shooter isn't shown their beam");
			helper.assertFalse(HeartbeamPower.sees(player, legs.subList(1, legs.size())), "shown a Nether stretch from here");
			helper.assertTrue(husk.isAlive(), "gone before the shot (control)");
			shoot(helper, player, owner, () -> {
				helper.assertFalse(husk.isAlive(), "the husk in the Nether survived: " + husk.getHealth());
				helper.assertTrue(nether.getBlockState(base.offset(0, 1, 4)).isAir(), "the glass in the Nether stands");
				helper.assertTrue(nether.getBlockState(base.offset(0, 0, 0)).is(Blocks.NETHER_BRICKS)
						&& nether.getBlockState(base.offset(0, 1, 0)).is(Blocks.NETHER_BRICKS), "the exit's wall was broken");
				husk.discard();
			});
		});
	}
}

package org.roview.randywinterclassic26.test.client;

import java.util.UUID;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.roview.randywinterclassic26.charm.Charm;
import org.roview.randywinterclassic26.client.beam.HeartbeamClient;
import org.roview.randywinterclassic26.item.ModItems;
import org.roview.randywinterclassic26.network.BeamPathPayload;
import org.roview.randywinterclassic26.power.Cooldowns;
import org.roview.randywinterclassic26.power.HeartbeamPower;
import org.roview.randywinterclassic26.power.PortalPower;

/**
 * One Shot with a real client on a dedicated server: the aim lock (real mouse and keys), bouncing off obsidian, and
 * portals near, far (in unloaded chunks), into the Nether, seen from the Nether, and recoil through one.
 */
public class OneShotPortalClientTest implements FabricClientGameTest {
	/** The shooter's spot: a platform high above the terrain. */
	private static final BlockPos BASE = new BlockPos(0, 180, 0);
	private static final BlockPos FAR = new BlockPos(3000, 180, 0);
	private static final BlockPos NETHER = new BlockPos(0, 80, 0);

	private static void check(boolean condition, String message) {
		if (!condition) {
			System.out.println("BEAM-SCENE-FAILED " + message);
			throw new AssertionError(message);
		}
	}

	private static ServerPlayer player(MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	/** A floor with empty air above it. */
	private static void room(ServerLevel level, BlockPos at, int fromX, int toX, int fromZ, int toZ) {
		for (int x = fromX; x <= toX; x++) {
			for (int z = fromZ; z <= toZ; z++) {
				for (int y = -1; y <= 6; y++) {
					level.setBlock(at.offset(x, y, z), (y < 0 ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
	}

	/** A patch of wall three wide and four high, centred on {@code middle}'s column, across the given axis. */
	private static void wall(ServerLevel level, BlockPos middle, Direction.Axis across, Block block) {
		for (int side = -1; side <= 1; side++) {
			for (int y = 0; y < 4; y++) {
				BlockPos pos = across == Direction.Axis.Z ? middle.offset(side, y, 0) : middle.offset(0, y, side);
				level.setBlockAndUpdate(pos, block.defaultBlockState());
			}
		}
	}

	private static void husk(ServerLevel level, Vec3 at) {
		Husk husk = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
		husk.snapTo(at);
		husk.setNoAi(true);
		husk.setPersistenceRequired();
		level.addFreshEntity(husk);
	}

	private static int husks(ServerLevel level, BlockPos around) {
		return level.getEntitiesOfClass(Husk.class, new AABB(around).inflate(20), husk -> husk.isAlive()).size();
	}

	private static void portals(MinecraftServer server, UUID owner, ResourceAt blue, ResourceAt orange) {
		PortalPower.restore(server, owner, PortalPower.BLUE, new PortalPower.Portal(blue.level(), blue.first(), blue.face(), 2));
		PortalPower.restore(server, owner, PortalPower.ORANGE, new PortalPower.Portal(orange.level(), orange.first(), orange.face(), 2));
	}

	private record ResourceAt(net.minecraft.resources.ResourceKey<Level> level, BlockPos first, Direction face) {
	}

	/** Puts the shooter back on their spot, recharged and looking where asked. */
	private static void ready(ClientGameTestContext context, TestDedicatedServerContext server, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer player = player(s);
			player.teleportTo(s.overworld(), BASE.getX() + 0.5, BASE.getY(), BASE.getZ() + 0.5, java.util.Set.of(), yaw, pitch, true);
			player.setDeltaMovement(Vec3.ZERO);
			player.removeAttached(Cooldowns.HEARTBEAM);
			player.setHealth(player.getMaxHealth());
		});
		context.waitTicks(30);
		context.getInput().lookAt(yaw, pitch);
		context.waitTicks(10);
	}

	/**
	 * Moves the mouse in play. A test window never has focus, so the game ignores moveCursor; this feeds the movement to
	 * the same method the game's own mouse handling turns the player with.
	 */
	private static void mouse(ClientGameTestContext context, double dx, double dy) {
		context.runOnClient(client -> {
			try {
				for (String name : new String[] {"accumulatedDX", "accumulatedDY"}) {
					var field = client.mouseHandler.getClass().getDeclaredField(name);
					field.setAccessible(true);
					field.setDouble(client.mouseHandler, name.endsWith("X") ? dx : dy);
				}
				var turn = client.mouseHandler.getClass().getDeclaredMethod("turnPlayer", double.class);
				turn.setAccessible(true);
				turn.invoke(client.mouseHandler, 0.05);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	private static float yaw(ClientGameTestContext context) {
		return context.computeOnClient(client -> client.player.getYRot());
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestDedicatedServerContext server = context.worldBuilder().createServer()) {
			try (TestDedicatedServerConnection connection = server.connect()) {
				connection.waitForChunksRender();
				server.runCommand("gamemode survival @a");
				server.runCommand("time set noon");
				server.runCommand("gamerule spawn_mobs false");
				server.runOnServer(s -> {
					ServerPlayer player = player(s);
					room(s.overworld(), BASE, -12, 12, -5, 28);
					player.setAttached(Charm.UNLOCKED_NOTCHES, Charm.NOTCHES);
					Charm.learn(player, ModItems.HEARTBEAM_CHARM);
					check(Charm.equip(player, ModItems.HEARTBEAM_CHARM), "couldn't equip");
				});

				aimLock(context, server);
				obsidian(context, server);
				nearPortals(context, server);
				farPortals(context, server);
				nether(context, server);
				recoilIntoPortal(context, server);
			}
		}
	}

	private static void aimLock(ClientGameTestContext context, TestDedicatedServerContext server) {
		ready(context, server, 0.0F, 0.0F);
		float before = yaw(context);
		mouse(context, 150, 0);
		context.waitTicks(3);
		check(Math.abs(yaw(context) - before) > 5, "the mouse doesn't turn the player (control): " + yaw(context));
		context.getInput().lookAt(0.0F, 0.0F);
		context.waitTicks(10);
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitTicks(4);
		check(context.computeOnClient(client -> HeartbeamClient.locked(client.player)), "not locked while charging");
		Vec3 at = context.computeOnClient(client -> client.player.position());
		float locked = yaw(context);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keyJump);
		mouse(context, 200, 80);
		context.waitTicks(10);
		check(Math.abs(yaw(context) - locked) < 0.01F, "turned during the shot: " + yaw(context));
		Vec3 now = context.computeOnClient(client -> client.player.position());
		check(now.distanceTo(at) < 0.1, "moved during the shot: " + at + " to " + now);
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(30);
		float after = yaw(context);
		mouse(context, 150, 0);
		context.waitTicks(3);
		check(!context.computeOnClient(client -> HeartbeamClient.locked(client.player)) && Math.abs(yaw(context) - after) > 5,
				"still locked after the shot");
		System.out.println("BEAM-SCENE aim lock ok");
	}

	private static void obsidian(ClientGameTestContext context, TestDedicatedServerContext server) {
		server.runOnServer(s -> {
			// A mirror along x = 6: a shot at 45 degrees comes back across to x = 0 around z = 11.5.
			for (int z = 3; z <= 9; z++) {
				for (int y = 0; y < 4; y++) {
					s.overworld().setBlockAndUpdate(BASE.offset(6, y, z), Blocks.OBSIDIAN.defaultBlockState());
				}
			}
			husk(s.overworld(), Vec3.atBottomCenterOf(BASE.offset(0, 0, 11)));
		});
		ready(context, server, -45.0F, 0.0F);
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitTicks(26);
		context.takeScreenshot("beam_00_obsidian");
		context.waitTicks(20);
		check(context.computeOnClient(client -> HeartbeamClient.drawn().size()) == 2, "client wasn't sent a bounce");
		check(server.computeOnServer(s -> husks(s.overworld(), BASE) == 0 && player(s).isAlive()), "the bank shot missed");
		server.runOnServer(s -> room(s.overworld(), BASE, -12, 12, -5, 28));
		System.out.println("BEAM-SCENE obsidian ok");
	}

	private static void nearPortals(ClientGameTestContext context, TestDedicatedServerContext server) {
		UUID owner = UUID.randomUUID();
		server.runOnServer(s -> {
			wall(s.overworld(), BASE.offset(0, 0, 10), Direction.Axis.Z, Blocks.STONE_BRICKS);
			wall(s.overworld(), BASE.offset(-8, 0, 5), Direction.Axis.X, Blocks.STONE_BRICKS);
			portals(s, owner, new ResourceAt(Level.OVERWORLD, BASE.offset(0, 0, 9), Direction.NORTH),
					new ResourceAt(Level.OVERWORLD, BASE.offset(-7, 0, 5), Direction.EAST));
			husk(s.overworld(), Vec3.atBottomCenterOf(BASE.offset(5, 0, 5)));
		});
		ready(context, server, 0.0F, 0.0F);
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitTicks(26);
		context.takeScreenshot("beam_01_portals_third_person");
		context.waitTicks(20);
		check(context.computeOnClient(client -> HeartbeamClient.drawn().size()) == 2, "client wasn't sent the exit stretch");
		check(server.computeOnServer(s -> husks(s.overworld(), BASE) == 0), "the husk past the exit survived");

		// The same, through your own eyes.
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		ready(context, server, 0.0F, 0.0F);
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitTicks(26);
		context.takeScreenshot("beam_02_portals_first_person");
		context.waitTicks(20);
		server.runOnServer(s -> {
			PortalPower.clear(owner);
			room(s.overworld(), BASE, -12, 12, -5, 28);
		});
		System.out.println("BEAM-SCENE near portals ok");
	}

	private static void farPortals(ClientGameTestContext context, TestDedicatedServerContext server) {
		UUID owner = UUID.randomUUID();
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			level.getChunkAt(FAR);
			room(level, FAR, -3, 3, -1, 15);
			wall(level, FAR.offset(0, 0, 0), Direction.Axis.Z, Blocks.STONE_BRICKS);
			husk(level, Vec3.atBottomCenterOf(FAR.offset(0, 0, 9)));
			// Out of the beam's way: it shows the far chunk's creatures really were loaded and counted.
			husk(level, Vec3.atBottomCenterOf(FAR.offset(3, 0, 9)));
			wall(level, BASE.offset(0, 0, 10), Direction.Axis.Z, Blocks.STONE_BRICKS);
		});
		// Long enough for every ticket there to run out and the chunks to be saved and dropped.
		context.waitTicks(700);
		check(server.computeOnServer(s -> !s.overworld().hasChunkAt(FAR.offset(0, 0, 9))), "the far chunk is still loaded");
		// Only now: a standing portal keeps its own chunk loaded once it has been looked at.
		server.runOnServer(s -> portals(s, owner, new ResourceAt(Level.OVERWORLD, BASE.offset(0, 0, 9), Direction.NORTH),
				new ResourceAt(Level.OVERWORLD, FAR.offset(0, 0, 1), Direction.SOUTH)));
		ready(context, server, 0.0F, 0.0F);
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitTicks(50);
		server.runOnServer(s -> s.overworld().setChunkForced(FAR.getX() >> 4, 0, true));
		context.waitTicks(60);
		int left = server.computeOnServer(s -> husks(s.overworld(), FAR));
		check(left == 1, "only the bystander should be left at the unloaded exit: " + left);
		server.runOnServer(s -> {
			s.overworld().setChunkForced(FAR.getX() >> 4, 0, false);
			PortalPower.clear(owner);
			room(s.overworld(), BASE, -12, 12, -5, 28);
		});
		System.out.println("BEAM-SCENE far exit ok");
	}

	private static void nether(ClientGameTestContext context, TestDedicatedServerContext server) {
		UUID owner = UUID.randomUUID();
		server.runOnServer(s -> {
			ServerLevel nether = s.getLevel(Level.NETHER);
			nether.getChunkAt(NETHER);
			nether.getChunkAt(NETHER.offset(0, 0, 16));
			room(nether, NETHER, -8, 8, -1, 22);
			wall(nether, NETHER, Direction.Axis.Z, Blocks.NETHER_BRICKS);
			husk(nether, Vec3.atBottomCenterOf(NETHER.offset(0, 0, 9)));
			husk(nether, Vec3.atBottomCenterOf(NETHER.offset(5, 0, 9)));
			wall(s.overworld(), BASE.offset(0, 0, 10), Direction.Axis.Z, Blocks.STONE_BRICKS);
		});
		context.waitTicks(700);
		check(server.computeOnServer(s -> !s.getLevel(Level.NETHER).hasChunkAt(NETHER.offset(0, 0, 9))), "the Nether chunk is still loaded");
		server.runOnServer(s -> portals(s, owner, new ResourceAt(Level.OVERWORLD, BASE.offset(0, 0, 9), Direction.NORTH),
				new ResourceAt(Level.NETHER, NETHER.offset(0, 0, 1), Direction.SOUTH)));
		ready(context, server, 0.0F, 0.0F);
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitTicks(26);
		context.takeScreenshot("beam_03_into_the_nether");
		context.waitTicks(20);
		check(context.computeOnClient(client -> HeartbeamClient.drawn().stream()
				.anyMatch(leg -> leg.dimension().equals(Level.NETHER))), "no Nether stretch sent");
		server.runOnServer(s -> s.getLevel(Level.NETHER).setChunkForced(0, 0, true));
		context.waitTicks(60);
		check(server.computeOnServer(s -> husks(s.getLevel(Level.NETHER), NETHER) == 1), "only the bystander should be left in the Nether");

		// Standing in the Nether, shown a beam coming out of the portal there.
		server.runOnServer(s -> player(s).teleportTo(s.getLevel(Level.NETHER), NETHER.getX() + 6.5, NETHER.getY(), NETHER.getZ() + 8.5,
				java.util.Set.of(), 90.0F, 5.0F, true));
		connection(context);
		context.getInput().lookAt(90.0F, 5.0F);
		for (int i = 0; i < 12; i++) {
			server.runOnServer(s -> {
				Vec3 from = Vec3.atBottomCenterOf(NETHER.offset(0, 0, 1)).add(0, 1.1, -0.45);
				ServerPlayNetworking.send(player(s), new BeamPathPayload(-1,
						java.util.List.of(new HeartbeamPower.Leg(Level.NETHER, from, from.add(0, 0, 18)))));
			});
			context.waitTick();
		}
		context.takeScreenshot("beam_04_seen_in_the_nether");
		server.runOnServer(s -> {
			s.getLevel(Level.NETHER).setChunkForced(0, 0, false);
			PortalPower.clear(owner);
		});
		ready(context, server, 0.0F, 0.0F);
		server.runOnServer(s -> room(s.overworld(), BASE, -12, 12, -5, 28));
		System.out.println("BEAM-SCENE nether ok");
	}

	private static void connection(ClientGameTestContext context) {
		context.waitFor(client -> client.level != null && client.level.dimension().equals(Level.NETHER) && client.gui.screen() == null, 600);
		context.waitTicks(100);
	}

	private static void recoilIntoPortal(ClientGameTestContext context, TestDedicatedServerContext server) {
		UUID owner = UUID.randomUUID();
		server.runOnServer(s -> {
			wall(s.overworld(), BASE.offset(0, 0, -2), Direction.Axis.Z, Blocks.STONE_BRICKS);
			wall(s.overworld(), BASE.offset(9, 0, 18), Direction.Axis.X, Blocks.STONE_BRICKS);
			portals(s, owner, new ResourceAt(Level.OVERWORLD, BASE.offset(0, 0, -1), Direction.SOUTH),
					new ResourceAt(Level.OVERWORLD, BASE.offset(8, 0, 18), Direction.WEST));
		});
		ready(context, server, 0.0F, 0.0F);
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitTicks(27);
		context.takeScreenshot("beam_05_recoil_through_portal");
		check(context.computeOnClient(client -> client.player.getZ()) > BASE.getZ() + 10, "recoil didn't carry through the portal: "
				+ context.computeOnClient(client -> client.player.position()));
		check(!context.computeOnClient(client -> HeartbeamClient.locked(client.player)), "still locked on the far side");
		float before = yaw(context);
		mouse(context, 150, 0);
		context.waitTicks(3);
		check(Math.abs(yaw(context) - before) > 5, "can't turn on the far side");
		server.runOnServer(s -> PortalPower.clear(owner));
		System.out.println("BEAM-SCENE recoil ok");
	}
}

package org.roview.randywinterclassic26.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

import org.roview.randywinterclassic26.charm.Charm;
import org.roview.randywinterclassic26.charm.CharmRarity;
import org.roview.randywinterclassic26.charm.EveryoneGrants;
import org.roview.randywinterclassic26.item.ModItems;

/**
 * {@code /charms everyone}. It reaches every player on the server and everyone who joins, so each test runs alone and
 * cancels the grants before and after.
 */
public class EveryoneTests {
	private static void run(GameTestHelper helper, String command) {
		var server = helper.getLevel().getServer();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
	}

	private static long count(CharmRarity rarity) {
		return ModItems.CHARMS.stream().filter(charm -> charm.rarity() == rarity).count();
	}

	@GameTest(environment = "randywinterclassic26-test:alone_everyone_rarity")
	public void aRarityReachesThoseOnlineAndThoseWhoJoinLater(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		EveryoneGrants.cancel(server);
		ServerPlayer online = TestSupport.survivalPlayer(helper);
		ServerPlayer away = TestSupport.survivalPlayer(helper);
		ServerPlayer[] back = new ServerPlayer[1];
		back[0] = TestSupport.rejoin(helper, away, () -> run(helper, "charms everyone rare"));
		for (ServerPlayer player : new ServerPlayer[] {online, back[0]}) {
			helper.assertValueEqual((long) Charm.collection(player).size(), count(CharmRarity.RARE), "charms");
			helper.assertTrue(Charm.collection(player).stream().allMatch(charm -> charm.rarity() == CharmRarity.RARE), "another rarity");
			helper.assertTrue(Charm.collection(player).stream().noneMatch(charm -> Charm.isPure(player, charm)), "came Pure");
			helper.assertValueEqual(Charm.capacity(player), Charm.STARTING_NOTCHES, "notches (control)");
		}
		// Taken off a player, it stays off when they relog, until it is given again.
		Charm.forgetAll(online);
		ServerPlayer again = TestSupport.rejoin(helper, online);
		helper.assertTrue(Charm.collection(again).isEmpty(), "given a second time on relog");
		run(helper, "charms everyone rare");
		helper.assertValueEqual((long) Charm.collection(again).size(), count(CharmRarity.RARE), "given again");
		EveryoneGrants.cancel(server);
		TestSupport.remove(again);
		TestSupport.remove(back[0]);
		helper.succeed();
	}

	@GameTest(environment = "randywinterclassic26-test:alone_everyone_notches")
	public void notchesAreSeparateAndCancelStopsLaterJoiners(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		EveryoneGrants.cancel(server);
		ServerPlayer player = TestSupport.survivalPlayer(helper);
		server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "charms everyone notches");
		helper.assertValueEqual(Charm.capacity(player), Charm.STARTING_NOTCHES, "without permission (control)");
		run(helper, "charms everyone notches");
		helper.assertValueEqual(Charm.capacity(player), Charm.NOTCHES, "notches");
		helper.assertTrue(Charm.collection(player).isEmpty(), "charms came with the notches");
		ServerPlayer later = TestSupport.survivalPlayer(helper);
		helper.assertValueEqual(Charm.capacity(later), Charm.NOTCHES, "a later joiner");
		run(helper, "charms everyone cancel");
		ServerPlayer after = TestSupport.survivalPlayer(helper);
		helper.assertValueEqual(Charm.capacity(after), Charm.STARTING_NOTCHES, "joined after cancel");
		helper.assertValueEqual(Charm.capacity(player), Charm.NOTCHES, "cancel took notches away");
		for (ServerPlayer each : new ServerPlayer[] {player, later, after}) {
			TestSupport.remove(each);
		}
		helper.succeed();
	}
}

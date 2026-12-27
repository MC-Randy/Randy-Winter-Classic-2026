package org.roview.randywinterclassic26.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import org.roview.randywinterclassic26.charm.Charm;
import org.roview.randywinterclassic26.charm.CharmItem;
import org.roview.randywinterclassic26.charm.CharmLockout;
import org.roview.randywinterclassic26.charm.CharmRarity;
import org.roview.randywinterclassic26.item.ModItems;
import org.roview.randywinterclassic26.power.SatchelPower;

/** Keepsake's lockout after a player kills you, and the Shrimp's rule about Pure charms. */
public class LockoutTests {
	private static ServerPlayer player(GameTestHelper helper, double x) {
		return TestSupport.player(helper, GameType.SURVIVAL, new Vec3(x, 1, 3.5));
	}

	private static void hit(GameTestHelper helper, ServerPlayer victim, ServerPlayer attacker, float damage) {
		victim.damageCooldownTime = 0;
		victim.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(attacker), damage);
	}

	private static ServerPlayer respawn(ServerPlayer dead) {
		return TestSupport.respawn(dead, false, Entity.RemovalReason.KILLED);
	}

	@GameTest(maxTicks = 100)
	public void aPlayerKillLocksWornCharmsButKeepsEverything(GameTestHelper helper) {
		TestSupport.floor(helper);
		ServerPlayer victim = player(helper, 2.5);
		ServerPlayer killer = player(helper, 5.5);
		TestSupport.equip(victim, ModItems.KEEPSAKE_CHARM, ModItems.BASIC_SATCHEL_CHARM, ModItems.BASIC_HEALTH_CHARM);
		Charm.learn(victim, ModItems.NIGHT_EYE_CHARM);
		Charm.learn(victim, ModItems.MAGNET_CHARM);
		Charm.purify(victim, ModItems.MAGNET_CHARM);
		helper.assertTrue(Charm.equip(victim, ModItems.MAGNET_CHARM), "Pure Magnet");
		helper.runAfterDelay(5, () -> {
			victim.getInventory().add(new ItemStack(Items.DIAMOND, 5));
			SatchelPower.contents(victim).set(0, new ItemStack(Items.EMERALD, 7));
			victim.giveExperienceLevels(10);
			helper.assertTrue(victim.getMaxHealth() > 20.0F, "no health bonus (control)");
			hit(helper, victim, killer, 1000.0F);
			helper.assertFalse(victim.isAlive(), "not dead");
			ServerPlayer again = respawn(victim);
			helper.runAfterDelay(30, () -> {
				helper.assertValueEqual(again.getInventory().countItem(Items.DIAMOND), 5, "diamonds");
				helper.assertValueEqual(again.experienceLevel, 10, "levels");
				helper.assertValueEqual(SatchelPower.contents(again).get(0).getCount(), 7, "satchel emeralds, held not spilled");
				helper.assertValueEqual(SatchelPower.size(again), 0, "usable satchel places");
				helper.assertValueEqual(again.getMaxHealth(), 20.0F, "a locked Health charm");
				for (var charm : new CharmItem[] {(CharmItem) ModItems.BASIC_SATCHEL_CHARM, (CharmItem) ModItems.BASIC_HEALTH_CHARM, (CharmItem) ModItems.MAGNET_CHARM}) {
					int left = CharmLockout.remaining(again, charm);
					helper.assertTrue(left > CharmLockout.duration(charm.rarity()) - 200 && left <= CharmLockout.duration(charm.rarity()),
							charm + " locked for " + left);
					helper.assertFalse(Charm.isWearing(again, charm), charm + " stayed on");
					helper.assertValueEqual(Charm.checkEquip(again, charm), Charm.EquipResult.LOCKED_OUT, "putting it back on");
				}
				helper.assertFalse(CharmLockout.locked(again, ModItems.NIGHT_EYE_CHARM), "locked a charm that wasn't on");
				helper.assertFalse(CharmLockout.locked(again, ModItems.KEEPSAKE_CHARM), "locked Keepsake");
				helper.assertTrue(Charm.isWearing(again, ModItems.KEEPSAKE_CHARM), "Keepsake came off");
				helper.assertTrue(Charm.equip(again, ModItems.NIGHT_EYE_CHARM), "an unlocked charm won't go on");
				int left = CharmLockout.remaining(again, ModItems.BASIC_HEALTH_CHARM);
				// Killed again at once: Keepsake still saves, what is on now locks, and running timers carry on.
				helper.runAfterDelay(20, () -> {
					// A respawned fake player comes back in creative and can't be hurt until a relog. Which also shows
					// that relogging doesn't get round the lock.
					again.setGameMode(GameType.SURVIVAL);
					ServerPlayer relogged = TestSupport.rejoin(helper, again);
					helper.assertTrue(CharmLockout.locked(relogged, ModItems.BASIC_HEALTH_CHARM), "a relog unlocked it");
					hit(helper, relogged, killer, 1000.0F);
					helper.assertFalse(relogged.isAlive(), "not dead the second time");
					ServerPlayer back = respawn(relogged);
					helper.assertValueEqual(back.getInventory().countItem(Items.DIAMOND), 5, "diamonds after the second death");
					helper.assertValueEqual(SatchelPower.contents(back).get(0).getCount(), 7, "satchel after the second death");
					helper.assertTrue(CharmLockout.locked(back, ModItems.NIGHT_EYE_CHARM), "the newly worn charm");
					int now = CharmLockout.remaining(back, ModItems.BASIC_HEALTH_CHARM);
					helper.assertTrue(now > 0 && now <= left - 15, "the timer restarted: " + left + " then " + now);
					// Once it's over the satchel goes back on with its items, and behaves as usual again.
					CharmLockout.lock(back, ModItems.BASIC_SATCHEL_CHARM, 0);
					helper.assertTrue(Charm.equip(back, ModItems.BASIC_SATCHEL_CHARM), "satchel back on");
					helper.runAfterDelay(3, () -> {
						helper.assertValueEqual(SatchelPower.contents(back).get(0).getCount(), 7, "satchel once worn again");
						Charm.unequip(back, ModItems.BASIC_SATCHEL_CHARM);
						helper.runAfterDelay(3, () -> {
							helper.assertTrue(SatchelPower.contents(back).get(0).isEmpty(), "taking it off didn't spill it");
							TestSupport.remove(back);
							TestSupport.remove(killer);
							helper.succeed();
						});
					});
				});
			});
		});
	}

	@GameTest(maxTicks = 100)
	public void aLockRunsOut(GameTestHelper helper) {
		TestSupport.floor(helper);
		ServerPlayer player = player(helper, 2.5);
		TestSupport.equip(player, ModItems.BASIC_HEALTH_CHARM);
		CharmLockout.lock(player, ModItems.BASIC_HEALTH_CHARM, 40);
		helper.runAfterDelay(25, () -> {
			helper.assertValueEqual(player.getMaxHealth(), 20.0F, "while locked");
			helper.runAfterDelay(45, () -> {
				helper.assertTrue(Charm.toggle(player, ModItems.BASIC_HEALTH_CHARM), "can't put it back on afterwards");
				TestSupport.remove(player);
				helper.succeed();
			});
		});
	}

	@GameTest
	public void onlyAPlayerKillWithKeepsakeOnLocks(GameTestHelper helper) {
		TestSupport.floor(helper);
		ServerPlayer killer = player(helper, 5.5);
		// The world kills a Keepsake wearer.
		ServerPlayer fallen = player(helper, 1.5);
		TestSupport.equip(fallen, ModItems.KEEPSAKE_CHARM, ModItems.BASIC_HEALTH_CHARM);
		fallen.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1000.0F);
		ServerPlayer first = respawn(fallen);
		helper.assertFalse(CharmLockout.locked(first, ModItems.BASIC_HEALTH_CHARM), "locked by a death no player caused");
		// A player kills someone who owns Keepsake but isn't wearing it.
		ServerPlayer bare = player(helper, 2.5);
		Charm.learn(bare, ModItems.KEEPSAKE_CHARM);
		TestSupport.equip(bare, ModItems.BASIC_HEALTH_CHARM);
		hit(helper, bare, killer, 1000.0F);
		ServerPlayer second = respawn(bare);
		helper.assertFalse(CharmLockout.locked(second, ModItems.BASIC_HEALTH_CHARM), "locked without wearing it");
		// Hurt by a player, then finished off by something else: still their kill.
		ServerPlayer pushed = player(helper, 3.5);
		TestSupport.equip(pushed, ModItems.KEEPSAKE_CHARM, ModItems.BASIC_HEALTH_CHARM);
		hit(helper, pushed, killer, 2.0F);
		pushed.damageCooldownTime = 0;
		pushed.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1000.0F);
		ServerPlayer third = respawn(pushed);
		helper.assertTrue(CharmLockout.locked(third, ModItems.BASIC_HEALTH_CHARM), "knocked to their death, but not locked");
		for (ServerPlayer player : new ServerPlayer[] {killer, first, second, third}) {
			TestSupport.remove(player);
		}
		helper.succeed();
	}

	@GameTest
	public void theRarerTheLonger(GameTestHelper helper) {
		int last = 0;
		for (CharmRarity rarity : CharmRarity.values()) {
			helper.assertTrue(CharmLockout.duration(rarity) > last, "not longer: " + rarity);
			last = CharmLockout.duration(rarity);
		}
		helper.assertValueEqual(CharmLockout.duration(CharmRarity.COMMON), 5 * 60 * 20, "Common");
		helper.assertValueEqual(CharmLockout.duration(CharmRarity.MYTHIC), 45 * 60 * 20, "Mythic");
		helper.succeed();
	}

	@GameTest
	public void theShrimpAllowsNoPureCharms(GameTestHelper helper) {
		TestSupport.floor(helper);
		ServerPlayer player = player(helper, 2.5);
		player.setAttached(Charm.UNLOCKED_NOTCHES, Charm.NOTCHES);
		for (var charm : new net.minecraft.world.item.Item[] {ModItems.MAGNET_CHARM, ModItems.SHRIMP_CHARM, ModItems.KEEPSAKE_CHARM}) {
			Charm.learn(player, charm);
		}
		helper.assertFalse(Charm.purify(player, ModItems.KEEPSAKE_CHARM), "Keepsake was made Pure");
		helper.assertTrue(Charm.purify(player, ModItems.MAGNET_CHARM), "Magnet wasn't (control)");
		helper.assertTrue(Charm.equip(player, ModItems.MAGNET_CHARM), "Pure Magnet");
		helper.assertValueEqual(Charm.checkEquip(player, ModItems.SHRIMP_CHARM), Charm.EquipResult.NO_PURE_WITH_SHRIMP, "Shrimp over a Pure charm");
		Charm.unequip(player, ModItems.MAGNET_CHARM);
		helper.assertTrue(Charm.equip(player, ModItems.SHRIMP_CHARM), "Shrimp alone");
		helper.assertValueEqual(Charm.checkEquip(player, ModItems.MAGNET_CHARM), Charm.EquipResult.NO_PURE_WITH_SHRIMP, "Pure charm over the Shrimp");
		// A loadout from before the rule.
		player.setAttached(Charm.EQUIPPED, java.util.List.of(ModItems.SHRIMP_CHARM, ModItems.MAGNET_CHARM));
		helper.runAfterDelay(3, () -> {
			helper.assertFalse(Charm.isWearing(player, ModItems.MAGNET_CHARM), "the Pure charm stayed on");
			helper.assertTrue(Charm.isWearing(player, ModItems.SHRIMP_CHARM), "the Shrimp came off");
			TestSupport.remove(player);
			helper.succeed();
		});
	}
}

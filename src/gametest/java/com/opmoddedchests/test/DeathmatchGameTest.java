package com.opmoddedchests.test;

import com.opmoddedchests.OpModdedChests;
import com.opmoddedchests.config.OpChestsConfig;
import com.opmoddedchests.deathmatch.Deathmatch;
import com.opmoddedchests.deathmatch.DeathmatchConfig;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;

/** Plays a whole fast deathmatch with three fake players on a real server. */
public final class DeathmatchGameTest {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		OpModdedChests.LOGGER.info("RESULT deathmatch {}: {}", ok ? "ok" : "FAILED", what);
		helper.assertTrue(ok, Component.literal(what));
	}

	private static boolean inArena(ServerPlayer player) {
		return Math.abs(player.getX() - 10000) < 60 && Math.abs(player.getZ() - 10000) < 60 && player.getY() > 255;
	}

	@GameTest(maxTicks = 1500)
	public void wholeMatch(GameTestHelper helper) {
		DeathmatchConfig config = OpChestsConfig.get().deathmatch;
		config.graceSeconds = 2;
		config.shrinkMinutes = 0.25; // 15 seconds
		ServerLevel level = helper.getLevel();
		MinecraftServer server = level.getServer();
		WorldBorder border = server.overworld().getWorldBorder();
		double oldSize = border.getSize();
		double oldCenter = border.getCenterX();

		ServerPlayer first = helper.makeMockServerPlayerInLevel();
		ServerPlayer second = helper.makeMockServerPlayerInLevel();
		ServerPlayer leaver = helper.makeMockServerPlayerInLevel();
		ServerPlayer[] beaten = {second};
		for (ServerPlayer player : new ServerPlayer[] {first, second, leaver}) player.setGameMode(GameType.SURVIVAL);
		BlockPos home = helper.absolutePos(new BlockPos(1, 2, 1));
		first.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
		second.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);

		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "opchests deathmatch start");
		check(helper, Deathmatch.get().status().contains("0:10"), "countdown started: " + Deathmatch.get().status());

		helper.runAtTickTime(215, () -> {
			check(helper, Deathmatch.get().phase() == Deathmatch.Phase.FIGHT, "fight started");
			check(helper, inArena(first) && inArena(second) && inArena(leaver), "everyone was teleported to the arena");
			check(helper, first.distanceTo(second) > 20, "players start apart: " + first.distanceTo(second));
			check(helper, border.getSize() == 100 && Math.abs(border.getCenterX() - 10000.5) < 0.01, "border is around the arena");
			check(helper, server.overworld().getBlockState(new BlockPos(10000, 260, 10000)).is(Blocks.SMOOTH_STONE), "floor was built");
			check(helper, server.overworld().getBlockState(first.blockPosition()).isAir(), "player is not inside a wall");
			check(helper, !first.hurtServer(server.overworld(), first.damageSources().generic(), 4), "no damage in grace period");
		});
		helper.runAtTickTime(400, () -> {
			check(helper, border.getSize() < 75 && border.getSize() > 20, "border is closing: " + border.getSize());
			first.teleportTo(0, 100, 0);
		});
		helper.runAtTickTime(415, () -> {
			check(helper, inArena(first), "a player who escaped was brought back");
			leaver.connection.disconnect(Component.literal("test"));
			server.getPlayerList().remove(leaver);
		});
		helper.runAtTickTime(560, () -> check(helper, Math.abs(border.getSize() - 6) < 0.5, "border closed to: " + border.getSize()));
		helper.runAtTickTime(565, () -> second.kill(server.overworld()));
		helper.runAtTickTime(570, () -> {
			check(helper, Deathmatch.get().phase() == Deathmatch.Phase.CELEBRATION, "last player standing won");
			beaten[0] = server.getPlayerList().respawn(second, false, Entity.RemovalReason.KILLED);
			check(helper, beaten[0].gameMode.getGameModeForPlayer() == GameType.SPECTATOR && inArena(beaten[0]), "beaten player watches");
		});
		helper.runAtTickTime(785, () -> {
			check(helper, Deathmatch.get().phase() == Deathmatch.Phase.WAITING, "match is over");
			for (ServerPlayer player : new ServerPlayer[] {first, beaten[0]}) {
				check(helper, player.blockPosition().closerThan(home, 4), "player is back home: " + player.blockPosition() + " / " + home);
				check(helper, player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "game mode is back");
			}
			check(helper, border.getSize() == oldSize && border.getCenterX() == oldCenter, "world border is back to " + border.getSize());
			check(helper, Deathmatch.get().status().startsWith("No deathmatch planned"), "it does not repeat by itself");
			server.getPlayerList().remove(first);
			server.getPlayerList().remove(beaten[0]);
			helper.succeed();
		});
	}
}

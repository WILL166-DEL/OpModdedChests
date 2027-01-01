package com.opmoddedchests.test;

import com.opmoddedchests.OpModdedChests;
import com.opmoddedchests.config.OpChestsConfig;
import com.opmoddedchests.deathmatch.Deathmatch;
import com.opmoddedchests.deathmatch.DeathmatchConfig;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

	@GameTest(maxTicks = 2500)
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
		ServerPlayer[] late = {null};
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
			check(helper, server.overworld().getBlockState(new BlockPos(10000, 259, 10000)).is(Blocks.BEACON)
					&& server.overworld().getBlockState(new BlockPos(10000, 261, 10000)).is(Blocks.RED_STAINED_GLASS), "altar was built");
			check(helper, server.overworld().getBlockState(new BlockPos(10019, 267, 9981)).is(Blocks.LAVA)
					&& server.overworld().getBlockState(new BlockPos(9981, 263, 10019)).is(Blocks.DARK_OAK_WOOD), "volcano and tree were built");
			check(helper, server.overworld().getBlockState(first.blockPosition()).isAir(), "player is not inside a wall");
			check(helper, !first.hurtServer(server.overworld(), first.damageSources().generic(), 4), "no damage in grace period");
		});
		helper.runAtTickTime(400, () -> {
			check(helper, border.getSize() < 75 && border.getSize() > 20, "border is closing: " + border.getSize());
			first.teleportTo(0, 100, 0);
			late[0] = helper.makeMockServerPlayerInLevel();
			late[0].teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
		});
		helper.runAtTickTime(415, () -> {
			check(helper, late[0].gameMode.getGameModeForPlayer() == GameType.SPECTATOR && inArena(late[0]), "late player watches");
			check(helper, inArena(first), "a player who escaped was brought back");
			long lava = BlockPos.betweenClosedStream(10000, 261, 9960, 10040, 275, 10000).filter(p -> server.overworld().getBlockState(p).is(Blocks.LAVA)).count();
			check(helper, lava > 5 && lava < 30, "lava stays in the volcano: " + lava);
			leaver.connection.disconnect(Component.literal("test"));
			server.getPlayerList().remove(leaver);
		});
		helper.runAtTickTime(560, () -> check(helper, Math.abs(border.getSize() - 6) < 0.5, "border closed to: " + border.getSize()));
		helper.runAtTickTime(565, () -> second.kill(server.overworld()));
		helper.runAtTickTime(570, () -> {
			check(helper, Deathmatch.get().phase() == Deathmatch.Phase.CELEBRATION, "last player standing won");
			second.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
			beaten[0] = server.getPlayerList().getPlayer(second.getUUID());
			check(helper, beaten[0] != second, "beaten player respawned");
		});
		helper.runAtTickTime(575, () -> {
			check(helper, beaten[0].getY() > 268, "beaten player is above the arena: " + beaten[0].getY());
			check(helper, beaten[0].gameMode.getGameModeForPlayer() == GameType.SPECTATOR && inArena(beaten[0]), "beaten player watches");
		});
		helper.runAtTickTime(785, () -> {
			check(helper, Deathmatch.get().phase() == Deathmatch.Phase.WAITING, "match is over");
			for (ServerPlayer player : new ServerPlayer[] {first, beaten[0], late[0]}) {
				check(helper, player.blockPosition().closerThan(home, 4), "player is back home: " + player.blockPosition() + " / " + home);
				check(helper, player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR, "game mode is back");
			}
			check(helper, border.getSize() == oldSize && border.getCenterX() == oldCenter, "world border is back to " + border.getSize());
			check(helper, Deathmatch.get().status().startsWith("No deathmatch planned"), "it does not repeat by itself");
			server.getPlayerList().remove(late[0]);
			server.getPlayerList().remove(beaten[0]);
			config.minutesUntilStart = 0.5;
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "opchests deathmatch timer");
		});
		helper.runAtTickTime(800, () -> {
			check(helper, Deathmatch.get().status().contains("waiting"), "one player alone waits: " + Deathmatch.get().status());
			late[0] = helper.makeMockServerPlayerInLevel();
			late[0].setGameMode(GameType.SURVIVAL);
		});
		helper.runAtTickTime(1100, () -> check(helper, Deathmatch.get().status().startsWith("Deathmatch in 0:4"),
				"second player restarts the countdown: " + Deathmatch.get().status()));
		helper.runAtTickTime(2020, () -> {
			check(helper, Deathmatch.get().phase() == Deathmatch.Phase.FIGHT && inArena(first) && inArena(late[0]), "timer starts the match by itself");
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "opchests deathmatch stop");
			check(helper, border.getSize() == oldSize && !inArena(first) && !inArena(late[0]), "stopping puts everything back");
			server.getPlayerList().remove(first);
			server.getPlayerList().remove(late[0]);
			helper.succeed();
		});
	}
}

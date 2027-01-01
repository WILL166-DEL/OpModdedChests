package com.opmoddedchests.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

/** Takes pictures of the arena in the real game. */
@SuppressWarnings("UnstableApiUsage")
public final class ArenaScreenshots implements FabricClientGameTest {
	private static void picture(ClientGameTestContext context, TestSingleplayerContext game, String name, String from, String to) {
		game.getServer().runCommand("tp @a " + from + " facing " + to);
		context.waitTicks(240); // fixed wait: software rendering is too slow for the "everything is drawn" check
		context.takeScreenshot(TestScreenshotOptions.of("arena-" + name).disableCounterPrefix().withSize(1280, 720));
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(client -> client.options.renderDistance().set(10));
		try (TestSingleplayerContext game = context.worldBuilder().create()) {
			game.getServer().runCommand("gamemode spectator @a");
			game.getServer().runCommand("execute as @a at @s run opchests deathmatch arena");
			context.waitTicks(300); // chunks arrive and chat messages fade
			picture(context, game, "1-overview", "10066 318 10076", "10000 262 10000");
			picture(context, game, "2-road", "10040 264 10003", "9990 271 9994");
			picture(context, game, "3-forest-and-void", "9998 265 10041", "10004 271 9990");
			picture(context, game, "4-fire-and-ice", "10002 268 9962", "10001 268 10000");
			picture(context, game, "5-from-the-stands", "10032 288 10036", "9990 264 9988");
			picture(context, game, "6-from-below", "9905 236 10060", "10000 262 10000");
			game.getServer().runCommand("worldborder center 10000.5 10000.5");
			game.getServer().runCommand("worldborder set 44");
			picture(context, game, "7-border", "10014 266 10017", "9985 264 9988");
		}
	}
}

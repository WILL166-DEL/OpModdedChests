package com.opmoddedchests;

import com.opmoddedchests.command.OpChestsCommand;
import com.opmoddedchests.config.OpChestsConfig;
import com.opmoddedchests.deathmatch.Deathmatch;
import com.opmoddedchests.loot.ChestLootHandler;
import com.opmoddedchests.scan.OpItemPool;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class OpModdedChests implements ModInitializer {
	public static final String MOD_ID = "opmoddedchests";
	public static final Logger LOGGER = LoggerFactory.getLogger("OpModdedChests");

	@Override
	public void onInitialize() {
		OpChestsConfig.load();

		// Item tags and default item components are only bound once data packs have loaded,
		// so the scan runs after start-up and after each /reload, never during registration.
		ServerLifecycleEvents.SERVER_STARTED.register(server -> OpItemPool.rebuild());
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> reload());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OpItemPool.clear());

		// MODIFY_DROPS fires as loot is generated and hands us the seeded loot context.
		// Lootr calls LootTable.fill too, so each player's Lootr copy goes through here as well.
		LootTableEvents.MODIFY_DROPS.register(ChestLootHandler::modifyDrops);

		Deathmatch.register();

		CommandRegistrationCallback.EVENT.register(
				(dispatcher, buildContext, selection) -> OpChestsCommand.register(dispatcher));
	}

	/** Re-reads the config file and rebuilds the item pool. Returns false if the config file was invalid. */
	public static boolean reload() {
		boolean ok = OpChestsConfig.load();
		OpItemPool.rebuild();
		return ok;
	}
}

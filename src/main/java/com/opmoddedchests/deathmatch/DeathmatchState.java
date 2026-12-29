package com.opmoddedchests.deathmatch;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.opmoddedchests.OpModdedChests;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Saved inside the world folder, so a crash mid-match never strands players or leaves the border small. */
final class DeathmatchState {
	/** Where a player was, and in which game mode, before the match. */
	record ReturnPoint(String dimension, double x, double y, double z, float yaw, float pitch, String gameMode) {}

	record SavedWorld(double centerX, double centerZ, double size, double damage, double safeZone, int warningBlocks, boolean pvp) {}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	long ticksPlayed;
	boolean finished;
	/** Not null while the border and PvP rule are changed for a match. */
	SavedWorld world;
	Map<String, ReturnPoint> returns = new HashMap<>();

	private static Path path(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("opmoddedchests-deathmatch.json");
	}

	static DeathmatchState load(MinecraftServer server) {
		Path path = path(server);
		try {
			if (Files.exists(path)) {
				DeathmatchState state = GSON.fromJson(Files.readString(path), DeathmatchState.class);
				if (state != null) {
					if (state.returns == null) state.returns = new HashMap<>();
					return state;
				}
			}
		} catch (IOException | JsonParseException e) {
			OpModdedChests.LOGGER.error("Could not read {}, so the deathmatch timer starts again", path, e);
		}
		return new DeathmatchState();
	}

	void save(MinecraftServer server) {
		Path path = path(server);
		Path temp = path.resolveSibling(path.getFileName() + ".tmp");
		try {
			Files.writeString(temp, GSON.toJson(this));
			Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			OpModdedChests.LOGGER.error("Could not save {}", path, e);
		}
	}
}

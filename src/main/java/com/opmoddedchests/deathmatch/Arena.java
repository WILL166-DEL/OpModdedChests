package com.opmoddedchests.deathmatch;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Builds the arena, one chunk per tick during the countdown so the server does not freeze. */
final class Arena {
	private static final int CLEAR_HEIGHT = 8;

	private final ServerLevel level;
	private final DeathmatchConfig config;
	private final int radius;
	private final Colosseum colosseum; // null = the plain platform
	private final Deque<int[]> unbuilt = new ArrayDeque<>();
	private boolean loaded;

	Arena(ServerLevel level, DeathmatchConfig config) {
		this.level = level;
		this.config = config;
		this.colosseum = usesColosseum(config) ? new Colosseum(config.startSize) : null;
		// The plain platform is a little wider than the border, so nobody falls off.
		this.radius = colosseum != null ? colosseum.radius() : config.startSize / 2 + 6;
		setForced(true);
		forEachChunk((x, z) -> unbuilt.add(new int[] {x, z}));
	}

	/** The colosseum needs room, so small arenas are always plain. */
	private static boolean usesColosseum(DeathmatchConfig config) {
		return !config.simpleArena && config.startSize >= 80;
	}

	/** Height at which a player stands in the exact middle. */
	static int middleY(DeathmatchConfig config) {
		return config.arenaY + (usesColosseum(config) ? 2 : 1);
	}

	private interface ChunkAction {
		void run(int x, int z);
	}

	private void forEachChunk(ChunkAction action) {
		for (int x = (config.arenaX - radius) >> 4; x <= (config.arenaX + radius) >> 4; x++) {
			for (int z = (config.arenaZ - radius) >> 4; z <= (config.arenaZ + radius) >> 4; z++) action.run(x, z);
		}
	}

	private void setForced(boolean forced) {
		if (loaded == forced) return;
		loaded = forced;
		forEachChunk((x, z) -> level.setChunkForced(x, z, forced));
	}

	void tick() {
		if (!unbuilt.isEmpty()) buildNext();
	}

	void finish() {
		while (!unbuilt.isEmpty()) buildNext();
	}

	void release() {
		setForced(false);
	}

	private void buildNext() {
		int[] chunk = unbuilt.poll();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = chunk[0] << 4; x < (chunk[0] + 1) << 4; x++) {
			for (int z = chunk[1] << 4; z < (chunk[1] + 1) << 4; z++) {
				int dx = x - config.arenaX;
				int dz = z - config.arenaZ;
				if (Math.abs(dx) > radius || Math.abs(dz) > radius) continue;
				if (colosseum != null) {
					for (int y = Colosseum.BOTTOM; y <= Colosseum.TOP; y++) {
						BlockState state = colosseum.at(dx, y, dz);
						if (state == null && y < 0) continue;
						set(pos.set(x, config.arenaY + y, z), state != null ? state : Blocks.AIR.defaultBlockState());
					}
					continue;
				}
				set(pos.set(x, config.arenaY - 1, z), Blocks.BEDROCK.defaultBlockState()); // explosions cannot make holes
				boolean light = Math.floorMod(dx, 6) == 3 && Math.floorMod(dz, 6) == 3; // lit, so no monsters spawn
				set(pos.set(x, config.arenaY, z), (light ? Blocks.SEA_LANTERN : Blocks.SMOOTH_STONE).defaultBlockState());
				for (int up = 1; up <= CLEAR_HEIGHT; up++) {
					Block block = up <= 2 && isCover(dx, dz) ? Blocks.STONE_BRICKS : Blocks.AIR;
					set(pos.set(x, config.arenaY + up, z), block.defaultBlockState());
				}
			}
		}
	}

	private void set(BlockPos pos, BlockState state) {
		if (level.getBlockState(pos) != state) level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
	}

	/** Short walls to hide behind, alternating direction, with the middle left open. */
	private static boolean isCover(int dx, int dz) {
		if (Math.abs(dx) < 6 && Math.abs(dz) < 6) return false;
		int cellX = Math.floorDiv(dx, 14);
		int cellZ = Math.floorDiv(dz, 14);
		int inX = Math.floorMod(dx, 14);
		int inZ = Math.floorMod(dz, 14);
		return Math.floorMod(cellX + cellZ, 2) == 0 ? inX == 7 && inZ >= 5 && inZ <= 9 : inZ == 7 && inX >= 5 && inX <= 9;
	}

	/** Makes sure a player arriving here is not inside a wall. */
	void clearSpot(int x, int z) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				for (int up = 1; up <= 3; up++) {
					set(new BlockPos(x + dx, config.arenaY + up, z + dz), Blocks.AIR.defaultBlockState());
				}
			}
		}
	}
}

package com.opmoddedchests.deathmatch;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The design of the deathmatch arena: a colosseum on a floating island. It has a fire, ice, forest and void quarter,
 * a raised altar with a light beam in the middle, stands with banners of light, and eight towers.
 *
 * <p>This is only a description: {@link #at} says which block belongs at a position measured from the middle of the
 * floor. The same position always gives the same block, so rebuilding also repairs damage from the last match.
 */
final class Colosseum {
	static final int TOP = 46;
	static final int BOTTOM = -38;
	/** Radius around the middle, and the circle players start on, that are kept free of obstacles. */
	static final double ALTAR = 7.5;

	private static final int FIRE = 0, ICE = 1, FOREST = 2, VOID = 3;

	private final double r; // inner radius of the fighting area
	private final double quarter; // distance of each quarter's landmark from the middle, along x and z

	Colosseum(int startSize) {
		this.r = startSize / 2.0 - 2;
		this.quarter = r * 0.4;
	}

	/** Distance from the middle to the outermost block. */
	int radius() {
		return (int) Math.ceil(r) + 24;
	}

	/** null means nothing belongs here. */
	BlockState at(int x, int y, int z) {
		double d = Math.hypot(x, z);
		if (y < 0) return y == -1 && d < r + 2 ? foundation(x, z) : island(x, y, z, d);
		if (y == 0) return d <= r + 20 ? floor(x, z, d) : tower(x, y, z, d);

		BlockState block = null;
		if (d < r - 1) {
			block = altar(x, y, z, d);
			if (block == null) block = arches(x, y, z);
			if (block == null) block = ruins(x, y, z, d);
			if (block == null) block = landmark(x, y, z);
		} else {
			block = tower(x, y, z, d);
			if (block == null) block = stands(x, y, z, d);
		}
		if (block == null) block = halo(x, y, z, d);
		if (block == null && d < r + 20 && Math.floorMod(x, 8) == 4 && Math.floorMod(z, 8) == 4 && y % 8 == 5) {
			return state(Blocks.LIGHT); // invisible: keeps the whole place bright enough that no monsters appear
		}
		return block;
	}

	// ---- Ground ------------------------------------------------------------------------------

	private static BlockState foundation(int x, int z) {
		return state(x == 0 && z == 0 ? Blocks.BEACON : Blocks.BEDROCK);
	}

	/** Hanging rock under the arena, with glowing crystal veins. */
	private BlockState island(int x, int y, int z, double d) {
		if (y == -2 && Math.abs(x) <= 1 && Math.abs(z) <= 1) return state(Blocks.IRON_BLOCK); // powers the beam
		double edge = d / (r + 20);
		if (edge > 1) return null;
		double depth = 26 * (1 - edge * edge) + 9 * smooth(x / 6.0, z / 6.0, 11) * (1.1 - edge) + 2;
		if (-y > depth) return null;
		boolean skin = -y > depth - 1.6;
		if (skin && smooth(x / 5.0, z / 5.0, 23) > 0.68) return state(Blocks.AMETHYST_BLOCK);
		if (skin && noise(x, y, z) < 0.012) return state(Blocks.PEARLESCENT_FROGLIGHT);
		if (y >= -3) return state(Blocks.DEEPSLATE_BRICKS);
		return pick(noise(x, y, z), Blocks.DEEPSLATE, Blocks.DEEPSLATE, Blocks.BLACKSTONE, Blocks.TUFF);
	}

	private BlockState floor(int x, int z, double d) {
		if (d > r + 1) return state(Blocks.DEEPSLATE_BRICKS);
		if (x == 0 && z == 0) return state(Blocks.RED_STAINED_GLASS); // lets the beam through and colours it
		if (d < ALTAR + 2.5) return state(Blocks.POLISHED_BLACKSTONE);

		int nearAxis = Math.min(Math.abs(x), Math.abs(z));
		int along = Math.max(Math.abs(x), Math.abs(z));
		double track = d / r;

		// The four roads to the altar.
		if (nearAxis <= 2) {
			if (nearAxis == 0 && along % 6 == 0) return state(Blocks.SHROOMLIGHT);
			return state(nearAxis == 0 ? Blocks.CHISELED_DEEPSLATE : Blocks.POLISHED_DEEPSLATE);
		}
		if (nearAxis == 3) return state(along % 4 == 0 ? Blocks.GILDED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE_BRICKS);

		// The ring road that players start on.
		if (Math.abs(track - 0.75) < 0.5 / r + 0.001 || Math.abs(track - 0.95) < 0.5 / r + 0.001) {
			return state(along % 5 == 0 ? Blocks.GILDED_BLACKSTONE : Blocks.RED_NETHER_BRICKS);
		}
		if (track > 0.75) {
			double angle = Math.toDegrees(Math.atan2(z, x));
			boolean light = Math.abs(track - 0.85) < 0.5 / r && Math.abs(angle - Math.round(angle / 15) * 15) < 0.75;
			if (light) return lamp(quarterOf(x, z));
			return state(Math.floorMod((int) Math.floor(angle / 5) + (int) d, 2) == 0 ? Blocks.DEEPSLATE_TILES : Blocks.POLISHED_DEEPSLATE);
		}

		double n = noise(x, 0, z);
		double patch = smooth(x / 4.0, z / 4.0, 5);
		return switch (quarterOf(x, z)) {
			case FIRE -> patch > 0.66 ? pick(n, Blocks.MAGMA_BLOCK, Blocks.NETHERRACK, Blocks.BLACKSTONE)
					: patch > 0.45 ? pick(n, Blocks.BLACKSTONE, Blocks.SMOOTH_BASALT) : pick(n, Blocks.SMOOTH_BASALT, Blocks.BASALT, Blocks.BLACKSTONE);
			case ICE -> patch > 0.68 ? state(Blocks.BLUE_ICE) : patch > 0.52 ? state(Blocks.PACKED_ICE)
					: pick(n, Blocks.SNOW_BLOCK, Blocks.SNOW_BLOCK, Blocks.SNOW_BLOCK, Blocks.CALCITE);
			case FOREST -> patch > 0.64 ? pick(n, Blocks.PODZOL, Blocks.ROOTED_DIRT, Blocks.MOSS_BLOCK)
					: patch > 0.3 ? state(Blocks.MOSS_BLOCK) : pick(n, Blocks.MOSSY_COBBLESTONE, Blocks.MOSS_BLOCK, Blocks.MOSSY_STONE_BRICKS);
			default -> patch > 0.64 ? pick(n, Blocks.CRYING_OBSIDIAN, Blocks.OBSIDIAN, Blocks.OBSIDIAN)
					: patch > 0.45 ? pick(n, Blocks.PURPUR_BLOCK, Blocks.END_STONE_BRICKS) : pick(n, Blocks.END_STONE, Blocks.END_STONE, Blocks.END_STONE_BRICKS);
		};
	}

	// ---- Middle ------------------------------------------------------------------------------

	/** One block high with a slab rim, so it can be walked onto. The final fight happens here. */
	private static BlockState altar(int x, int y, int z, double d) {
		if (y != 1 || d > ALTAR + 1.3) return null;
		if (d > ALTAR) return state(Blocks.POLISHED_BLACKSTONE_SLAB);
		if (x == 0 && z == 0) return state(Blocks.RED_STAINED_GLASS);
		if (d < 1.5) return state(Blocks.CHISELED_POLISHED_BLACKSTONE);
		if (Math.abs(x) == Math.abs(z) && Math.abs(x) == 4) return state(Blocks.SHROOMLIGHT);
		if (Math.abs(d - 5.6) < 0.6) return state(Blocks.RED_NETHER_BRICKS);
		if (x == 0 || z == 0 || Math.abs(x) == Math.abs(z)) return state(Blocks.GILDED_BLACKSTONE);
		return state(Blocks.POLISHED_BLACKSTONE_BRICKS);
	}

	/** Gateways over the four roads, each with a hanging lantern. */
	private BlockState arches(int x, int y, int z) {
		int place = (int) Math.round(r * 0.36);
		boolean alongX = Math.abs(Math.abs(x) - place) <= 1;
		int across = alongX ? Math.abs(z) : Math.abs(x);
		int depth = Math.abs((alongX ? Math.abs(x) : Math.abs(z)) - place);
		if (depth > 1 || across > 7 || (alongX && Math.abs(z) > 7)) return null;
		if (across >= 4 && across <= 5 && y <= 7) {
			if (depth == 1 && y > 1 && y < 7) return null;
			if (y == 1 || y == 7) return state(Blocks.CHISELED_POLISHED_BLACKSTONE);
			return state(y == 4 ? Blocks.GILDED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE_BRICKS);
		}
		if (depth == 0 && y == 8) return state(Blocks.RED_NETHER_BRICKS);
		if (y == 9 && across <= 6) return state(depth == 0 ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.POLISHED_BLACKSTONE_SLAB);
		if (depth == 0 && y == 10 && across >= 6 || depth == 0 && y == 9 && across == 7) return state(Blocks.RED_NETHER_BRICKS);
		if (depth == 0 && across == 0 && y == 7) return state(Blocks.LANTERN).setValue(LanternBlock.HANGING, true);
		return null;
	}

	/** Broken pillars around the altar, and curved broken walls further out, to take cover behind. */
	private BlockState ruins(int x, int y, int z, double d) {
		double angle = Math.toDegrees(Math.atan2(z, x));
		for (int i = 0; i < 8; i++) {
			double a = Math.toRadians(22.5 + 45 * i);
			int px = (int) Math.round(Math.cos(a) * 13);
			int pz = (int) Math.round(Math.sin(a) * 13);
			if (x >= px && x <= px + 1 && z >= pz && z <= pz + 1) {
				int height = 3 + (i * 5) % 4;
				if (y == height + 1 && x == px && z == pz) return lamp(quarterOf(x, z));
				if (y <= height - ((x - px + z - pz) == 2 ? 1 : 0)) return y == 1 ? state(Blocks.CHISELED_DEEPSLATE) : bricks(x, y, z);
				return null;
			}
		}
		if (Math.abs(d - r * 0.68) < 0.75) {
			double from = Math.abs(Math.floorMod((int) Math.round(angle * 10), 450) / 10.0 - 22.5);
			double blocks = Math.toRadians(from) * d;
			if (blocks < 4.5 && y <= 1 + 2.6 * noise(x, 7, z) + (blocks < 2 ? 1 : 0)) return bricks(x, y, z);
		}
		return null;
	}

	/** Three slowly tilting rings of light floating over the altar. */
	private static BlockState halo(int x, int y, int z, double d) {
		if (d > 14 || y < 18) return null;
		if (ring(d, 12) && y == 22 + Math.round(x * 0.25)) return glow(x, z, Blocks.GILDED_BLACKSTONE, Blocks.SHROOMLIGHT);
		if (ring(d, 8) && y == 30 + Math.round(z * 0.3)) return glow(x, z, Blocks.CRYING_OBSIDIAN, Blocks.PEARLESCENT_FROGLIGHT);
		if (ring(d, 4.5) && y == 37 - Math.round(x * 0.3)) return glow(x, z, Blocks.GILDED_BLACKSTONE, Blocks.SHROOMLIGHT);
		return null;
	}

	private static boolean ring(double d, double size) {
		return Math.abs(d - size) < 0.7;
	}

	private static BlockState glow(int x, int z, Block stone, Block light) {
		return state(Math.floorMod(x + 2 * z, 4) == 0 ? light : stone);
	}

	// ---- The four quarters -------------------------------------------------------------------

	private BlockState landmark(int x, int y, int z) {
		double lx = Math.abs(x) - quarter;
		double lz = Math.abs(z) - quarter;
		if (Math.hypot(lx, lz) > 10) return null;
		return switch (quarterOf(x, z)) {
			case FIRE -> volcano(lx, y, lz, x, z);
			case ICE -> crystals(lx, y, lz, x, z);
			case FOREST -> tree(lx, y, lz, x, z);
			default -> portal(lx, y, lz, x, z);
		};
	}

	private static BlockState volcano(double lx, int y, double lz, int x, int z) {
		double d = Math.hypot(lx, lz);
		if (d < 2.2) return y <= 6 ? state(Blocks.MAGMA_BLOCK) : y == 7 ? state(Blocks.LAVA) : null;
		double height = d < 3.6 ? 9 + 1.5 * (noise(x, 3, z) - 0.5) : 11.5 * Math.pow(Math.max(0, 1 - d / 9.2), 0.85) + 1.5 * (noise(x, 3, z) - 0.5);
		if (y > height) return null;
		// Glowing cracks that run down the sides.
		double angle = Math.atan2(lz, lx);
		if (Math.abs(Math.sin(angle * 3 + y * 0.35)) < 0.13 + 0.25 / Math.max(1, d)) return state(noise(x, y, z) < 0.45 ? Blocks.SHROOMLIGHT : Blocks.MAGMA_BLOCK);
		return pick(noise(x, y, z), Blocks.BLACKSTONE, Blocks.BASALT, Blocks.SMOOTH_BASALT, Blocks.BLACKSTONE);
	}

	private static final double[][] SPIRES = { // x, z, lean x, lean z, height, width
			{0, 0, 0.05, -0.05, 17, 2.6}, {3.5, 1, 0.33, 0.1, 11, 1.8}, {-3, 2.5, -0.3, 0.25, 12, 1.9},
			{-1, -3.8, -0.1, -0.4, 10, 1.7}, {2.5, -3, 0.35, -0.3, 7, 1.4}, {1, 4.5, 0.1, 0.4, 7, 1.4}, {-5, -1.5, -0.45, -0.1, 6, 1.3}};

	private static BlockState crystals(double lx, int y, double lz, int x, int z) {
		for (double[] spire : SPIRES) {
			double width = spire[5] * (1 - (y - 1) / spire[4]);
			if (width <= 0) continue;
			double dx = Math.abs(lx - spire[0] - spire[2] * y);
			double dz = Math.abs(lz - spire[1] - spire[3] * y);
			if (Math.max(dx, dz) + 0.45 * Math.min(dx, dz) > Math.max(width, 0.55)) continue;
			double n = noise(x, y, z);
			if (n < 0.07) return state(Blocks.SEA_LANTERN);
			return y > spire[4] * 0.7 ? state(n < 0.5 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.PACKED_ICE) : pick(n, Blocks.BLUE_ICE, Blocks.PACKED_ICE, Blocks.PACKED_ICE);
		}
		return null;
	}

	private static final double[][] CANOPY = { // x, y, z, width, height
			{0, 15, 0, 6, 4}, {4, 12.5, 2.5, 4, 2.7}, {-4, 13, 2, 4, 2.8}, {1, 12.5, -4.5, 4, 2.7}, {-1, 18.5, 0.5, 3.6, 2.6}};

	private static BlockState tree(double lx, int y, double lz, int x, int z) {
		double d = Math.hypot(lx, lz);
		double angle = Math.atan2(lz, lx);
		double trunk = 1.9 + Math.max(0, 3.6 - y) * (0.55 + 0.9 * Math.max(0, Math.cos(angle * 5))); // spreading roots
		if (y <= 14 && d < trunk) {
			return state(noise(x, y, z) < 0.15 && y < 5 ? Blocks.MOSS_BLOCK : Blocks.DARK_OAK_WOOD);
		}
		for (double[] ball : CANOPY) {
			double dx = (lx - ball[0]) / ball[3];
			double dy = (y - ball[1]) / ball[4];
			double dz = (lz - ball[2]) / ball[3];
			double inside = dx * dx + dy * dy + dz * dz;
			double n = noise(x, y, z);
			if (inside < 0.35 && Math.abs(dy) < 0.25 && n < 0.5) return state(Blocks.DARK_OAK_WOOD);
			if (inside < 0.85 + 0.3 * n) {
				if (n > 0.96) return state(Blocks.SHROOMLIGHT);
				Block leaves = n < 0.22 ? Blocks.FLOWERING_AZALEA_LEAVES : n < 0.5 ? Blocks.AZALEA_LEAVES : Blocks.OAK_LEAVES;
				return leaves.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
			}
		}
		return null;
	}

	/** A shattered portal ring that faces the altar, with pieces still floating inside it. */
	private static BlockState portal(double lx, int y, double lz, int x, int z) {
		double across = (lx - lz) / Math.sqrt(2);
		double depth = (lx + lz) / Math.sqrt(2);
		double n = noise(x, y, z);
		double circle = Math.hypot(across, y - 8);
		if (y <= 2 && Math.abs(depth) < 3.2 - y && Math.abs(across) < 7.5 - y) return state(n < 0.3 ? Blocks.PURPUR_BLOCK : Blocks.END_STONE_BRICKS);
		if (Math.abs(circle - 7) < 1.15 && Math.abs(depth) < 1.3) {
			double angle = Math.toDegrees(Math.atan2(y - 8, across));
			if (angle > 50 && angle < 78) return null; // the broken part
			return pick(n, Blocks.OBSIDIAN, Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN);
		}
		if (circle < 5.9 && Math.abs(depth) < 0.75) {
			double swirl = Math.sin(circle * 1.3 + Math.atan2(y - 8, across) * 3);
			if (swirl > 0.35) return state(swirl > 0.85 ? Blocks.PEARLESCENT_FROGLIGHT : n < 0.5 ? Blocks.PURPLE_STAINED_GLASS : Blocks.MAGENTA_STAINED_GLASS);
			return null;
		}
		if (y > 12 && y < 18 && n < 0.015) return state(Blocks.CRYING_OBSIDIAN);
		return null;
	}

	// ---- Walls, stands and towers ------------------------------------------------------------

	private BlockState stands(int x, int y, int z, double d) {
		double out = d - (r - 1);
		double angle = Math.toDegrees(Math.atan2(z, x));
		int q = quarterOf(x, z);
		int nearAxis = Math.min(Math.abs(x), Math.abs(z));
		double bay = Math.abs(angle / 11.25 - Math.round(angle / 11.25)) * Math.toRadians(11.25) * d; // blocks from the nearest pillar

		// Four great gates at the ends of the roads.
		if (out < 5 && nearAxis <= 5 && y <= 12) {
			double top = 9 - nearAxis * nearAxis * 0.22;
			if (nearAxis <= 4 && y <= top) {
				if (out < 2.5) return null;
				return state(out < 3.5 ? Blocks.IRON_BARS : nearAxis == 0 || y % 4 == 0 ? Blocks.CRYING_OBSIDIAN : Blocks.BLACK_CONCRETE);
			}
			return state(y == 12 || nearAxis == 5 && y % 4 == 1 ? Blocks.GILDED_BLACKSTONE : y > top + 1 ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.RED_NETHER_BRICKS);
		}

		if (out < 4) {
			if (y > 11) return null;
			if (y == 11) return out < 1.2 ? state(bay < 1.2 ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.POLISHED_BLACKSTONE_BRICK_WALL) : state(Blocks.DEEPSLATE_TILES);
			if (y >= 9) return state(y == 9 ? Blocks.CHISELED_DEEPSLATE : Blocks.POLISHED_BLACKSTONE_BRICKS);
			if (bay < 1.3) return state(y == 1 || y == 8 ? Blocks.CHISELED_POLISHED_BLACKSTONE : Blocks.POLISHED_DEEPSLATE);
			if (out < 1.5 && y <= 7) return null; // alcoves between the pillars
			if (y >= 2 && y <= 7 && bay > 2.3 + Math.max(0, y - 5)) return y % 3 == 0 ? lamp(q) : glass(q); // glowing windows
			return bricks(x, y, z);
		}

		if (out < 17) {
			int height = 11 + (int) ((out - 4) / 2);
			if (y > height) return null;
			if (y < height) return state(Blocks.DEEPSLATE_BRICKS);
			double aisle = Math.abs(angle / 22.5 - Math.round(angle / 22.5)) * Math.toRadians(22.5) * d;
			if (aisle < 1.2) return state(Blocks.POLISHED_BLACKSTONE);
			if (noise(x, 9, z) < 0.35) return seat(q, noise(x, 13, z)); // coloured seats that look like a crowd
			return state((int) (out - 4) % 2 == 0 ? Blocks.DEEPSLATE_TILES : Blocks.POLISHED_DEEPSLATE);
		}

		if (out < 20) {
			if (bay < 1.5) return y > 27 ? null : y == 27 ? lamp(q) : state(y % 6 == 0 ? Blocks.GILDED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE_BRICKS);
			if (y > 24 || y == 24 && Math.floorMod((int) Math.round(angle * d / 57.3), 4) < 2) return null;
			if (y >= 19 && y <= 22 && bay > 2.5) return out < 18 || out > 19 ? null : glass(q);
			if (y == 18 || y == 23) return state(Blocks.RED_NETHER_BRICKS);
			return bricks(x, y, z);
		}
		return null;
	}

	/** Eight towers, in the colours of their quarter, with pointed roofs and a light on top. */
	private BlockState tower(int x, int y, int z, double d) {
		if (d < r + 9) return null;
		for (int i = 0; i < 8; i++) {
			double a = Math.toRadians(22.5 + 45 * i);
			double cx = Math.cos(a) * (r + 17);
			double cz = Math.sin(a) * (r + 17);
			double t = Math.hypot(x - cx, z - cz);
			if (t > 6.6) continue;
			int q = quarterOf((int) cx, (int) cz);
			double edge = Math.toDegrees(Math.atan2(z - cz, x - cx));
			double rib = Math.abs(edge / 45 - Math.round(edge / 45)) * Math.toRadians(45) * t;
			if (y >= 33) {
				double roof = 6.4 * (1 - (y - 33) / 11.0);
				if (y == 44 && t < 0.8) return lamp(q);
				if (t > roof) return null;
				return y == 33 ? state(Blocks.POLISHED_BLACKSTONE_BRICKS) : roof(q, noise(x, y, z));
			}
			if (t > 5.2) return y == 32 || y == 28 && rib < 0.8 ? state(Blocks.RED_NETHER_BRICKS) : null;
			if (t < 3.6 && y > 20) return y == 30 && t < 1 ? lamp(q) : null; // hollow at the top, lit from inside
			if (y >= 24 && y <= 29 && rib > 0.9 && t > 3.6) return y == 24 || y == 29 ? state(Blocks.GILDED_BLACKSTONE) : glass(q);
			if (y % 8 == 0) return state(Blocks.POLISHED_BLACKSTONE);
			return rib < 0.8 && t > 4.2 ? state(Blocks.POLISHED_BLACKSTONE_BRICKS) : bricks(x, y, z);
		}
		return null;
	}

	// ---- Palette -----------------------------------------------------------------------------

	private static int quarterOf(int x, int z) {
		return z < 0 ? (x >= 0 ? FIRE : ICE) : (x < 0 ? FOREST : VOID);
	}

	private static BlockState lamp(int quarter) {
		return state(switch (quarter) {
			case FIRE -> Blocks.SHROOMLIGHT;
			case ICE -> Blocks.SEA_LANTERN;
			case FOREST -> Blocks.VERDANT_FROGLIGHT;
			default -> Blocks.PEARLESCENT_FROGLIGHT;
		});
	}

	private static BlockState glass(int quarter) {
		return state(switch (quarter) {
			case FIRE -> Blocks.ORANGE_STAINED_GLASS;
			case ICE -> Blocks.LIGHT_BLUE_STAINED_GLASS;
			case FOREST -> Blocks.LIME_STAINED_GLASS;
			default -> Blocks.PURPLE_STAINED_GLASS;
		});
	}

	private static BlockState roof(int quarter, double n) {
		return switch (quarter) {
			case FIRE -> pick(n, Blocks.RED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.NETHER_BRICKS);
			case ICE -> pick(n, Blocks.PRISMARINE_BRICKS, Blocks.DARK_PRISMARINE);
			case FOREST -> pick(n, Blocks.MOSS_BLOCK, Blocks.GREEN_CONCRETE, Blocks.GREEN_TERRACOTTA);
			default -> pick(n, Blocks.PURPUR_BLOCK, Blocks.PURPLE_CONCRETE);
		};
	}

	private static BlockState seat(int quarter, double n) {
		return switch (quarter) {
			case FIRE -> pick(n, Blocks.RED_WOOL, Blocks.ORANGE_WOOL, Blocks.YELLOW_WOOL);
			case ICE -> pick(n, Blocks.WHITE_WOOL, Blocks.LIGHT_BLUE_WOOL, Blocks.BLUE_WOOL);
			case FOREST -> pick(n, Blocks.LIME_WOOL, Blocks.GREEN_WOOL, Blocks.BROWN_WOOL);
			default -> pick(n, Blocks.PURPLE_WOOL, Blocks.MAGENTA_WOOL, Blocks.BLACK_WOOL);
		};
	}

	private static BlockState bricks(int x, int y, int z) {
		return pick(noise(x, y, z), Blocks.DEEPSLATE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES);
	}

	private static BlockState state(Block block) {
		return block.defaultBlockState();
	}

	private static BlockState pick(double n, Block... blocks) {
		return state(blocks[Math.min(blocks.length - 1, (int) (n * blocks.length))]);
	}

	/** A random-looking number from 0 to 1 that is always the same for the same position. */
	private static double noise(int x, int y, int z) {
		long h = x * 73428767L ^ y * 9122569L ^ z * 438289L;
		h = (h ^ h >>> 13) * 0x5DEECE66DL;
		h ^= h >>> 17;
		h *= 0x9E3779B97F4A7C15L;
		return (h >>> 40) / (double) (1 << 24);
	}

	/** Like noise, but changing gradually, for patches of ground. */
	private static double smooth(double x, double z, int seed) {
		int x0 = (int) Math.floor(x);
		int z0 = (int) Math.floor(z);
		double fx = x - x0;
		double fz = z - z0;
		fx = fx * fx * (3 - 2 * fx);
		fz = fz * fz * (3 - 2 * fz);
		double a = noise(x0, seed, z0) * (1 - fx) + noise(x0 + 1, seed, z0) * fx;
		double b = noise(x0, seed, z0 + 1) * (1 - fx) + noise(x0 + 1, seed, z0 + 1) * fx;
		return a * (1 - fz) + b * fz;
	}
}

package com.opmoddedchests.scan;

import com.opmoddedchests.OpModdedChests;
import com.opmoddedchests.config.OpChestsConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Immutable snapshot of every item that may appear in chests. Built once per reload, then only read. */
public final class OpItemPool {
	public record Entry(Identifier id, ItemStack prototype, ItemCategory category, double score, List<ItemStack> ammo) {}

	/** One row for /opchests dump. */
	public record Scanned(Identifier id, ItemScorer.Result result) {}

	private static volatile OpItemPool current;

	private final List<Entry> entries;
	private final double[] cumulativeWeights;
	private final List<Scanned> scanned;

	private OpItemPool(List<Entry> entries, double[] cumulativeWeights, List<Scanned> scanned) {
		this.entries = entries;
		this.cumulativeWeights = cumulativeWeights;
		this.scanned = scanned;
	}

	public static OpItemPool get() {
		OpItemPool pool = current;
		return pool != null ? pool : rebuild();
	}

	public static void clear() {
		current = null;
	}

	public static synchronized OpItemPool rebuild() {
		long start = System.nanoTime();
		OpChestsConfig config = OpChestsConfig.get();
		GunCatalog guns = GunCatalog.load(config.gunMods);
		ItemScorer scorer = new ItemScorer(config, guns);

		Map<Identifier, ItemStack> stacks = new HashMap<>();
		List<Scanned> scanned = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			if (!config.isNamespaceAllowed(id.getNamespace())) continue;
			try {
				ItemStack stack = item.getDefaultInstance();
				if (stack.isEmpty()) continue;
				stacks.put(id, stack);
				scanned.add(new Scanned(id, scorer.score(id, stack)));
			} catch (RuntimeException | LinkageError e) {
				// One badly behaved item from another mod must not break the whole scan.
				OpModdedChests.LOGGER.warn("Skipping {}: it failed while being scanned", id, e);
			}
		}
		// Sorting by ID keeps the same seed giving the same loot, whatever order mods load in.
		scanned.sort(Comparator.comparing(row -> row.id().toString()));

		Map<String, List<ItemStack>> ammoByMod = new HashMap<>();
		for (Scanned row : scanned) {
			if (row.result().accepted() && row.result().category() == ItemCategory.AMMO) {
				ammoByMod.computeIfAbsent(row.id().getNamespace(), key -> new ArrayList<>()).add(stacks.get(row.id()));
			}
		}

		List<Entry> entries = new ArrayList<>();
		for (Scanned row : scanned) {
			ItemScorer.Result result = row.result();
			if (!result.accepted() || result.category() == ItemCategory.AMMO) continue;
			List<ItemStack> ammo = result.category() == ItemCategory.GUN
					? findAmmo(row.id(), guns, stacks, ammoByMod, config) : List.of();
			entries.add(new Entry(row.id(), stacks.get(row.id()), result.category(), result.score(), ammo));
		}

		OpItemPool pool = new OpItemPool(List.copyOf(entries), weigh(entries, config), List.copyOf(scanned));
		current = pool;
		OpModdedChests.LOGGER.info("Found {} OP items in {} mods ({} items scanned, {} gun files read) in {} ms: {}",
				entries.size(), pool.countByMod().size(), scanned.size(), guns.gunCount(),
				(System.nanoTime() - start) / 1_000_000, pool.countByMod());
		for (String mod : config.gunMods) {
			boolean guessed = entries.stream().anyMatch(entry -> entry.id().getNamespace().equals(mod)
					&& entry.category() == ItemCategory.GUN && guns.gun(entry.id()) == null);
			if (guessed || (guns.gunCount() == 0 && ammoByMod.containsKey(mod))) {
				OpModdedChests.LOGGER.warn("Could not read some gun files for '{}', so ammo for those guns is a guess", mod);
			}
		}
		if (entries.isEmpty()) {
			OpModdedChests.LOGGER.warn("No OP modded items found, so chests keep their normal loot. "
					+ "Install some item mods, or set onlyIncludeRareOrHighTier to false.");
		}
		return pool;
	}

	private static List<ItemStack> findAmmo(Identifier gunId, GunCatalog guns, Map<Identifier, ItemStack> stacks,
			Map<String, List<ItemStack>> ammoByMod, OpChestsConfig config) {
		GunCatalog.Gun gun = guns.gun(gunId);
		if (gun == null) {
			// No definition file to read: fall back to any ammo from the same mod.
			return List.copyOf(ammoByMod.getOrDefault(gunId.getNamespace(), List.of()));
		}
		List<ItemStack> exact = new ArrayList<>();
		for (Identifier ammoId : gun.ammo()) {
			ItemStack stack = stacks.get(ammoId);
			if (stack != null && !config.isItemBlacklisted(ammoId.toString())) exact.add(stack);
		}
		return List.copyOf(exact);
	}

	private static double[] weigh(List<Entry> entries, OpChestsConfig config) {
		Map<String, Integer> counts = new HashMap<>();
		Map<String, Double> totals = new HashMap<>();
		for (Entry entry : entries) {
			counts.merge(entry.id().getNamespace(), 1, Integer::sum);
			totals.merge(entry.id().getNamespace(), entry.score(), Double::sum);
		}
		double[] cumulative = new double[entries.size()];
		double sum = 0;
		for (int i = 0; i < cumulative.length; i++) {
			Entry entry = entries.get(i);
			String mod = entry.id().getNamespace();
			double weight = entry.score();
			// Balanced: a mod's total share grows with the square root of its item count, not the count itself.
			if (config.balanceMods) weight *= Math.sqrt(counts.get(mod)) / totals.get(mod);
			Double priority = config.modPriority.get(mod);
			if (priority != null) weight *= Math.max(0, priority);
			cumulative[i] = sum += weight;
		}
		return cumulative;
	}

	/** Picks a random entry, better items being more likely. Uses the chest's own random source. */
	public Entry pick(RandomSource random) {
		double roll = random.nextDouble() * cumulativeWeights[cumulativeWeights.length - 1];
		int low = 0;
		int high = cumulativeWeights.length - 1;
		while (low < high) {
			int middle = (low + high) >>> 1;
			if (cumulativeWeights[middle] > roll) high = middle;
			else low = middle + 1;
		}
		return entries.get(low);
	}

	public boolean isEmpty() {
		return entries.isEmpty() || cumulativeWeights[cumulativeWeights.length - 1] <= 0;
	}

	public List<Entry> entries() {
		return entries;
	}

	public List<Scanned> scanned() {
		return scanned;
	}

	public Map<String, Integer> countByMod() {
		Map<String, Integer> counts = new TreeMap<>();
		for (Entry entry : entries) counts.merge(entry.id().getNamespace(), 1, Integer::sum);
		return Collections.unmodifiableMap(counts);
	}
}

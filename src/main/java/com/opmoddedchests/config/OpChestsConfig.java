package com.opmoddedchests.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.opmoddedchests.OpModdedChests;
import com.opmoddedchests.deathmatch.DeathmatchConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;

/** Settings stored in config/opmoddedchests.json. Read once per reload, then treated as immutable. */
public final class OpChestsConfig {
	public enum Mode { REPLACE, INJECT }

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static volatile OpChestsConfig instance = new OpChestsConfig().prepare();

	// ---- Rolls -------------------------------------------------------------------------------
	/** REPLACE wipes the original loot first. INJECT keeps it and adds modded loot on top. */
	public Mode mode = Mode.INJECT;
	public int minRolls = 6;
	public int maxRolls = 15;
	/** Most stacks in one container, original loot included. A single chest holds 27. */
	public int maxStacksPerContainer = 27;

	// ---- Which items -------------------------------------------------------------------------
	/** If not empty, only these namespaces are used. Empty means auto-detect every mod. */
	public List<String> modWhitelist = new ArrayList<>();
	public List<String> modBlacklist = new ArrayList<>(List.of("minecraft", "c", "fabric", "opmoddedchests"));
	/** Exact item IDs, or regex patterns matched against the full "namespace:path" ID. */
	public List<String> itemBlacklist = new ArrayList<>(List.of(
			".*spawn_egg.*",
			".*creative.*",
			".*(command_block|structure_block|structure_void|jigsaw).*",
			".*:(.*_)?(debug|debugger|dev|test|admin|operator|barrier|infinite|unobtainable|placeholder|dummy|icon)(_.*)?",
			".*:bedrock",
			".*(horse|nautilus|wolf)_armor",
			"spell_engine:.*",
			"tacz:(modern_kinetic_gun|ammo|ammo_box|attachment)"));
	/** Same format as itemBlacklist. For good items whose power is an ability the scorer cannot see. The blacklist still wins. */
	public List<String> alwaysInclude = new ArrayList<>(List.of("moreswordsmod:(bone_scythe|diamond_katana)"));
	public boolean onlyIncludeRareOrHighTier = true;
	/** Score an item needs to count as high tier. Roughly: iron gear 12-19, diamond gear 20-28. */
	public double highTierScore = 20;
	/** Minimum score when onlyIncludeRareOrHighTier is false. */
	public double minimumScore = 8;
	/** Items above these limits are treated as dev or game-breaking items. */
	public double maxAttackDamage = 200;
	public double maxArmorPerPiece = 40;
	public boolean allowUnbreakableItems = false;
	/** Stops a mod with hundreds of items from crowding out the smaller ones. */
	public boolean balanceMods = true;
	/** Namespace -> weight multiplier, e.g. "pointblank": 2.0 doubles how often its items appear. */
	public Map<String, Double> modPriority = new LinkedHashMap<>(Map.of("pointblank", 1.0));
	/** Mixes the mods in each chest: at most this many main items from one mod while others are available. 0 = no limit. */
	public int maxItemsPerModPerChest = 4;

	// ---- Enchanting --------------------------------------------------------------------------
	public boolean autoEnchantGear = true;
	/** Extra levels above the vanilla maximum, never more than double it: Sharpness V-X, Protection IV-VIII. */
	public int enchantLevelBoost = 5;
	public int maxEnchantsPerItem = 6;
	/** Hard caps for enchantments that stop working properly at high levels. */
	public Map<String, Integer> enchantLevelCaps = new LinkedHashMap<>(Map.of(
			"minecraft:quick_charge", 5,
			"minecraft:lure", 5,
			"minecraft:wind_burst", 3));

	// ---- Guns and ammo -----------------------------------------------------------------------
	public boolean pairAmmoWithGuns = true;
	public int ammoStacksPerGun = 2;
	/** Gun mods. Point Blank style gun files are read from these mods and from their content pack folders. */
	public List<String> gunMods = new ArrayList<>(List.of("pointblank", "tacz"));

	// ---- Which containers --------------------------------------------------------------------
	/** false = only loot tables in the minecraft namespace. */
	public boolean allowModdedStructureChests = true;
	/** Regex patterns searched for in the loot table path. */
	public List<String> chestTablePatterns = new ArrayList<>(List.of("^chests/", "(^|/)(chests?|barrels?|crates?)/"));
	/** Regex patterns for loot tables to leave alone, matched against the full "namespace:path" ID. */
	public List<String> tableBlacklist = new ArrayList<>(List.of(
			"[^:]+:(blocks|entities|archaeology|gameplay|shearing|equipment|spawners)/.*",
			".*dispenser.*",
			"minecraft:chests/trial_chambers/reward.*"));

	// ---- Deathmatch --------------------------------------------------------------------------
	public DeathmatchConfig deathmatch = new DeathmatchConfig();

	// ---- Derived, not saved ------------------------------------------------------------------
	private transient List<Pattern> itemPatterns = List.of();
	private transient List<Pattern> includePatterns = List.of();
	private transient List<Pattern> tablePatterns = List.of();
	private transient List<Pattern> tableBlockPatterns = List.of();
	private final transient Map<Identifier, Boolean> tableCache = new ConcurrentHashMap<>();

	public static OpChestsConfig get() {
		return instance;
	}

	public static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("opmoddedchests.json");
	}

	/** Loads the file, creating it if missing. A broken file is left untouched and the previous settings stay active. */
	public static boolean load() {
		Path path = path();
		try {
			OpChestsConfig loaded = null;
			if (Files.exists(path)) {
				loaded = GSON.fromJson(Files.readString(path), OpChestsConfig.class);
			}
			if (loaded == null) {
				loaded = new OpChestsConfig();
			}
			loaded.prepare();
			instance = loaded;
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(loaded)); // adds settings introduced by newer versions
			return true;
		} catch (IOException | JsonParseException e) {
			OpModdedChests.LOGGER.error("Could not read {}. Keeping the previous settings.", path, e);
			return false;
		}
	}

	private OpChestsConfig prepare() {
		if (mode == null) mode = Mode.INJECT;
		if (modWhitelist == null) modWhitelist = new ArrayList<>();
		if (modBlacklist == null) modBlacklist = new ArrayList<>();
		if (itemBlacklist == null) itemBlacklist = new ArrayList<>();
		if (deathmatch == null) deathmatch = new DeathmatchConfig();
		deathmatch.clamp();
		if (alwaysInclude == null) alwaysInclude = new ArrayList<>();
		if (modPriority == null) modPriority = new LinkedHashMap<>();
		if (enchantLevelCaps == null) enchantLevelCaps = new LinkedHashMap<>();
		if (gunMods == null) gunMods = new ArrayList<>();
		if (chestTablePatterns == null) chestTablePatterns = new ArrayList<>();
		if (tableBlacklist == null) tableBlacklist = new ArrayList<>();
		minRolls = Math.max(0, minRolls);
		maxRolls = Math.max(minRolls, maxRolls);
		maxStacksPerContainer = Math.max(1, maxStacksPerContainer);
		enchantLevelBoost = Math.max(0, enchantLevelBoost);
		maxEnchantsPerItem = Math.max(0, maxEnchantsPerItem);
		maxItemsPerModPerChest = Math.max(0, maxItemsPerModPerChest);
		ammoStacksPerGun = Math.max(0, ammoStacksPerGun);
		itemPatterns = compile(itemBlacklist);
		includePatterns = compile(alwaysInclude);
		tablePatterns = compile(chestTablePatterns);
		tableBlockPatterns = compile(tableBlacklist);
		return this;
	}

	private static List<Pattern> compile(List<String> sources) {
		List<Pattern> out = new ArrayList<>();
		for (String source : sources) {
			if (source == null || source.isBlank()) continue;
			try {
				out.add(Pattern.compile(source.trim()));
			} catch (PatternSyntaxException e) {
				OpModdedChests.LOGGER.warn("'{}' is not a valid regex, so it is matched as plain text", source);
				out.add(Pattern.compile(Pattern.quote(source.trim())));
			}
		}
		return List.copyOf(out);
	}

	public boolean isNamespaceAllowed(String namespace) {
		if (namespace.equals("minecraft") || modBlacklist.contains(namespace)) return false;
		return modWhitelist.isEmpty() || modWhitelist.contains(namespace);
	}

	public boolean isItemBlacklisted(String id) {
		return matchesAny(itemPatterns, id);
	}

	public boolean isAlwaysIncluded(String id) {
		return matchesAny(includePatterns, id);
	}

	private static boolean matchesAny(List<Pattern> patterns, String id) {
		for (Pattern pattern : patterns) {
			if (pattern.matcher(id).matches()) return true;
		}
		return false;
	}

	/** Runs for every loot table used, including block drops, so each answer is remembered. */
	public boolean isChestTable(Identifier table) {
		return tableCache.computeIfAbsent(table, this::computeIsChestTable);
	}

	private boolean computeIsChestTable(Identifier table) {
		if (!allowModdedStructureChests && !table.getNamespace().equals("minecraft")) return false;
		for (Pattern pattern : tableBlockPatterns) {
			if (pattern.matcher(table.toString()).matches()) return false;
		}
		for (Pattern pattern : tablePatterns) {
			if (pattern.matcher(table.getPath()).find()) return true;
		}
		return false;
	}
}

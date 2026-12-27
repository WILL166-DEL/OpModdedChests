package com.opmoddedchests.scan;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.opmoddedchests.OpModdedChests;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;

/**
 * Reads gun definition files so that each gun is paired with ammo it really accepts.
 *
 * <p>Vic's Point Blank describes each item in assets/pointblank/items/NAME.json, with "type", "damage"
 * and "compatibleAmmo". Content packs use the same layout inside zips or folders in .minecraft/pointblank.
 * Other JSON files in those folders have no "name" and "type", so they are ignored.
 */
public final class GunCatalog {
	public record Gun(double damage, List<Identifier> ammo) {}

	private static final Pattern ITEM_FILE = Pattern.compile("(?:.*/)?(?:assets|data)/([a-z0-9_.-]+)/(?:.*/)?(?:items|guns?|ammo|weapons)/.*\\.json");
	private static final long MAX_FILE_SIZE = 2_000_000;

	private final Map<Identifier, Gun> guns = new HashMap<>();
	private final Set<Identifier> ammo = new HashSet<>();

	public static GunCatalog load(Collection<String> gunMods) {
		GunCatalog catalog = new GunCatalog();
		FabricLoader loader = FabricLoader.getInstance();
		for (String mod : gunMods) {
			loader.getModContainer(mod).ifPresent(container -> {
				for (Path root : container.getRootPaths()) {
					catalog.readFolder(root, root.resolve("assets").resolve(mod));
					catalog.readFolder(root, root.resolve("data").resolve(mod));
				}
				catalog.readPacks(loader.getGameDir().resolve(mod));
			});
		}
		return catalog;
	}

	private void readPacks(Path packFolder) {
		if (!Files.isDirectory(packFolder)) return;
		List<Path> children;
		try (Stream<Path> list = Files.list(packFolder)) {
			children = list.sorted().toList();
		} catch (IOException e) {
			OpModdedChests.LOGGER.warn("Could not list content packs in {}", packFolder, e);
			return;
		}
		for (Path child : children) {
			if (Files.isDirectory(child)) {
				readFolder(packFolder, child);
			} else if (child.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
				readZip(child);
			}
		}
	}

	private void readFolder(Path root, Path folder) {
		if (!Files.isDirectory(folder)) return;
		try (Stream<Path> files = Files.walk(folder)) {
			for (Path file : files.sorted().toList()) {
				Matcher matcher = ITEM_FILE.matcher(root.relativize(file).toString().replace('\\', '/'));
				if (matcher.matches() && Files.isRegularFile(file) && Files.size(file) <= MAX_FILE_SIZE) {
					readDefinition(matcher.group(1), Files.readString(file), file.toString());
				}
			}
		} catch (IOException | RuntimeException e) {
			OpModdedChests.LOGGER.warn("Could not read gun files in {}", folder, e);
		}
	}

	private void readZip(Path path) {
		try (ZipFile zip = new ZipFile(path.toFile())) {
			Enumeration<? extends ZipEntry> entries = zip.entries();
			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				Matcher matcher = ITEM_FILE.matcher(entry.getName().replace('\\', '/'));
				if (entry.isDirectory() || entry.getSize() > MAX_FILE_SIZE || !matcher.matches()) continue;
				try (InputStream in = zip.getInputStream(entry)) {
					readDefinition(matcher.group(1), new String(in.readAllBytes(), StandardCharsets.UTF_8), entry.getName());
				}
			}
		} catch (IOException | RuntimeException e) {
			OpModdedChests.LOGGER.warn("Could not read content pack {}", path, e);
		}
	}

	private void readDefinition(String namespace, String text, String source) {
		try {
			JsonElement root = JsonParser.parseString(text);
			if (!root.isJsonObject()) return;
			JsonObject json = root.getAsJsonObject();
			if (!json.has("name") || !json.has("type")) return;
			Identifier id = toId(namespace, json.get("name").getAsString());
			if (id == null) return;

			String type = json.get("type").getAsString();
			if (type.equalsIgnoreCase("ammo")) {
				ammo.add(id);
			} else if (type.equalsIgnoreCase("gun")) {
				List<Identifier> accepted = new ArrayList<>();
				if (json.has("compatibleAmmo") && json.get("compatibleAmmo").isJsonArray()) {
					for (JsonElement element : json.getAsJsonArray("compatibleAmmo")) {
						Identifier ammoId = toId(namespace, element.getAsString());
						if (ammoId != null) accepted.add(ammoId);
					}
				}
				ammo.addAll(accepted);
				double pellets = Math.max(1, number(json, "pelletCount", 1));
				guns.put(id, new Gun(number(json, "damage", 5) * pellets, List.copyOf(accepted)));
			}
		} catch (RuntimeException e) {
			OpModdedChests.LOGGER.debug("Skipping unreadable gun file {}", source, e);
		}
	}

	private static double number(JsonObject json, String key, double fallback) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsDouble() : fallback;
	}

	private static Identifier toId(String namespace, String name) {
		return Identifier.tryParse(name.indexOf(':') >= 0 ? name : namespace + ":" + name);
	}

	public Gun gun(Identifier id) {
		return guns.get(id);
	}

	public boolean isAmmo(Identifier id) {
		return ammo.contains(id);
	}

	public int gunCount() {
		return guns.size();
	}
}

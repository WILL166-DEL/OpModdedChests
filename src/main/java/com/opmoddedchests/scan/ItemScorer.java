package com.opmoddedchests.scan;

import com.opmoddedchests.config.OpChestsConfig;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/** Decides whether an item is worth putting in a chest, and how good it is. */
public final class ItemScorer {
	/** reason is null for accepted items, otherwise it says why the item was left out. */
	public record Result(ItemCategory category, double score, String reason) {
		public boolean accepted() {
			return reason == null;
		}
	}

	private static final Set<String> TOOL_WORDS = Set.of("pickaxe", "shovel", "hoe", "drill", "hammer", "excavator", "paxel", "chainsaw");
	private static final Set<String> MAGIC_WORDS = Set.of("staff", "wand", "spell", "spellbook", "grimoire", "tome", "scroll",
			"amulet", "ring", "necklace", "talisman", "charm", "relic", "artifact", "rune", "totem", "orb", "scepter", "sceptre");
	private static final Set<String> TIER_WORDS = Set.of("netherite", "adamantite", "adamantium", "mythril", "mithril", "orichalcum",
			"titanium", "tungsten", "vibranium", "dragon", "dragonsteel", "ender", "void", "celestial", "divine", "legendary",
			"mythic", "ancient", "infernal", "demonic", "refined", "obsidian", "nether", "star", "unobtainium");
	private static final Set<String> AMMO_WORDS = Set.of("ammo", "bullet", "bullets", "cartridge", "magazine", "mag", "shell", "shells",
			"round", "rounds", "rocket", "missile", "grenade");
	private static final Pattern AMMO_CLASS = Pattern.compile(".*(Ammo|Bullet|Magazine|Cartridge)(Item)?");
	private static final Pattern GUN_CLASS = Pattern.compile(".*(Gun|Firearm|Rifle|Pistol)(Item)?");
	private static final Pattern BONUS_TAG = Pattern.compile(
			"(^|.*[/_])(op|rare|epic|legendary|mythic|treasure|boss|relics?|artifacts?|loot|high_tier)([/_].*|$)");

	private final OpChestsConfig config;
	private final GunCatalog guns;

	public ItemScorer(OpChestsConfig config, GunCatalog guns) {
		this.config = config;
		this.guns = guns;
	}

	public Result score(Identifier id, ItemStack stack) {
		Item item = stack.getItem();
		if (item instanceof SpawnEggItem || config.isItemBlacklisted(id.toString())) return reject("blacklisted");
		if (!config.allowUnbreakableItems && stack.has(DataComponents.UNBREAKABLE)) return reject("unbreakable");

		List<String> words = List.of(id.getPath().split("[/_.-]"));
		boolean gunMod = config.gunMods.contains(id.getNamespace());

		// Ammo is checked first: it is only handed out next to a gun, never as a main roll.
		if (guns.isAmmo(id) || classMatches(item, AMMO_CLASS)
				|| (gunMod && guns.gun(id) == null && (id.getPath().startsWith("ammo") || containsAny(words, AMMO_WORDS)))) {
			return new Result(ItemCategory.AMMO, 0, null);
		}

		GunCatalog.Gun gun = guns.gun(id);
		if (gun != null) return new Result(ItemCategory.GUN, 30 + Math.min(30, gun.damage() * 1.5) + rarityBonus(stack), null);
		if (classMatches(item, GUN_CLASS)) return new Result(ItemCategory.GUN, 35 + rarityBonus(stack), null);

		// ---- Combat stats, read from the item's own attributes ----
		double damage = 1, speed = 4, armor = 0, toughness = 0, special = 0; // 1 and 4 are the player's base values
		ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
			AttributeModifier modifier = entry.modifier();
			boolean flat = modifier.operation() == AttributeModifier.Operation.ADD_VALUE;
			// Attributes added by mods, such as spell power on staffs and robes. Only the strongest one counts.
			if (entry.attribute().unwrapKey().map(key -> !key.identifier().getNamespace().equals("minecraft")).orElse(false)) {
				special = Math.max(special, Math.min(20, modifier.amount() * (flat ? 2.5 : 50)));
				continue;
			}
			if (!flat) continue;
			if (entry.attribute().equals(Attributes.ATTACK_DAMAGE)) damage += modifier.amount();
			else if (entry.attribute().equals(Attributes.ATTACK_SPEED)) speed += modifier.amount();
			else if (entry.attribute().equals(Attributes.ARMOR)) armor += modifier.amount();
			else if (entry.attribute().equals(Attributes.ARMOR_TOUGHNESS)) toughness += modifier.amount();
		}
		if (damage > config.maxAttackDamage || armor > config.maxArmorPerPiece) return reject("over the stat limit");

		int durability = stack.getOrDefault(DataComponents.MAX_DAMAGE, 0);
		boolean isTool = containsAny(words, TOOL_WORDS);
		ItemCategory category;
		double score;

		if (armor > 0 || toughness > 0) {
			category = ItemCategory.ARMOR;
			score = 8 + armor * 1.5 + toughness * 4;
		} else if (isTool && durability > 0) {
			category = ItemCategory.TOOL;
			score = 10 + Math.min(30, durability / 100.0);
		} else if (damage > 1) {
			category = ItemCategory.WEAPON;
			score = damage * Math.max(0.5, speed) + damage * 1.5;
		} else if (item instanceof BlockItem) {
			boolean valuable = hasCommonTag(stack, "storage_blocks");
			if (!valuable && stack.getRarity().ordinal() < Rarity.RARE.ordinal()) return reject("ordinary block");
			category = ItemCategory.BLOCK;
			score = 8;
		} else if (containsAny(words, MAGIC_WORDS)) {
			category = ItemCategory.MAGIC;
			// Single items (a staff or amulet) are proper gear. Stackable ones (runes, scrolls) are usually supplies.
			score = stack.getMaxStackSize() == 1 ? 20 : 12;
		} else if (hasCommonTag(stack, "ingots") || hasCommonTag(stack, "gems")) {
			category = ItemCategory.MATERIAL;
			score = 8;
		} else if (durability > 0) {
			category = ItemCategory.TOOL; // bows, shields, gadgets and other gear without attributes
			score = 8 + Math.min(20, durability / 100.0);
		} else {
			category = ItemCategory.OTHER;
			score = 2;
		}

		score += special + rarityBonus(stack);
		if (containsAny(words, TIER_WORDS)) score += 6;
		if (stack.hasFoil()) score += 5;
		if (stack.has(DataComponents.DAMAGE_RESISTANT)) score += 4; // fireproof, like netherite
		if (stack.has(DataComponents.DEATH_PROTECTION)) score += 20;
		if (stack.has(DataComponents.GLIDER)) score += 15;
		if (stack.tags().anyMatch(tag -> BONUS_TAG.matcher(tag.location().getPath()).matches())) score += 8;

		if (config.isAlwaysIncluded(id.toString())) {
			return new Result(category, Math.max(score, config.highTierScore + 5), null);
		}
		boolean highTier = score >= config.highTierScore || stack.getRarity().ordinal() >= Rarity.RARE.ordinal();
		if (config.onlyIncludeRareOrHighTier ? !highTier : score < config.minimumScore) {
			return new Result(category, score, "score too low");
		}
		return new Result(category, score, null);
	}

	private static Result reject(String reason) {
		return new Result(ItemCategory.OTHER, 0, reason);
	}

	private static double rarityBonus(ItemStack stack) {
		return switch (stack.getRarity()) {
			case COMMON -> 0;
			case UNCOMMON -> 4;
			case RARE -> 12;
			case EPIC -> 22;
		};
	}

	private static boolean hasCommonTag(ItemStack stack, String root) {
		return stack.tags().anyMatch(tag -> tag.location().getNamespace().equals("c")
				&& (tag.location().getPath().equals(root) || tag.location().getPath().startsWith(root + "/")));
	}

	private static boolean containsAny(List<String> words, Set<String> wanted) {
		for (String word : words) {
			if (wanted.contains(word)) return true;
		}
		return false;
	}

	/** Checks the item's class and its parents, so MyRifle extends GunItem is recognised as a gun. */
	private static boolean classMatches(Item item, Pattern pattern) {
		for (Class<?> type = item.getClass(); type != null && type != Item.class; type = type.getSuperclass()) {
			if (pattern.matcher(type.getSimpleName()).matches()) return true;
		}
		return false;
	}
}

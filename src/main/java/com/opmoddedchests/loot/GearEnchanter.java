package com.opmoddedchests.loot;

import com.opmoddedchests.config.OpChestsConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** Applies valid, compatible, over-levelled enchantments. Works with enchantments from other mods too. */
final class GearEnchanter {
	/** Tried first, in this order. Everything else is shuffled in afterwards. */
	private static final List<String> FAVOURITES = List.of(
			"minecraft:sharpness", "minecraft:protection", "minecraft:efficiency", "minecraft:power",
			"minecraft:unbreaking", "minecraft:mending");

	private final OpChestsConfig config;
	private final List<Holder<Enchantment>> enchantments = new ArrayList<>();

	GearEnchanter(OpChestsConfig config, RegistryAccess registries) {
		this.config = config;
		registries.lookupOrThrow(Registries.ENCHANTMENT).listElements()
				.filter(enchantment -> !enchantment.is(EnchantmentTags.CURSE))
				.forEach(enchantments::add);
	}

	void enchant(ItemStack stack, RandomSource random) {
		List<Holder<Enchantment>> valid = new ArrayList<>();
		for (Holder<Enchantment> enchantment : enchantments) {
			if (enchantment.value().canEnchant(stack)) valid.add(enchantment);
		}
		for (int i = valid.size() - 1; i > 0; i--) {
			int other = random.nextInt(i + 1);
			Holder<Enchantment> swap = valid.get(i);
			valid.set(i, valid.get(other));
			valid.set(other, swap);
		}
		valid.sort((a, b) -> Integer.compare(rank(a), rank(b))); // stable, so the rest stays shuffled

		List<Holder<Enchantment>> chosen = new ArrayList<>();
		for (Holder<Enchantment> enchantment : valid) {
			if (chosen.size() >= config.maxEnchantsPerItem) break;
			if (chosen.stream().allMatch(other -> compatible(enchantment, other))) {
				chosen.add(enchantment);
				stack.enchant(enchantment, rollLevel(enchantment, random));
			}
		}
	}

	private int rollLevel(Holder<Enchantment> enchantment, RandomSource random) {
		int max = enchantment.value().getMaxLevel();
		if (max <= 1) return 1; // Mending, Silk Touch and similar gain nothing from extra levels
		int top = Math.min(max * 2, max + config.enchantLevelBoost);
		Integer cap = config.enchantLevelCaps.get(id(enchantment));
		if (cap != null) top = Math.min(top, cap);
		top = Math.clamp(top, 1, 255);
		int bottom = Math.min(max, top);
		return bottom + random.nextInt(top - bottom + 1);
	}

	private static boolean compatible(Holder<Enchantment> a, Holder<Enchantment> b) {
		return !a.value().exclusiveSet().contains(b) && !b.value().exclusiveSet().contains(a);
	}

	private static int rank(Holder<Enchantment> enchantment) {
		int index = FAVOURITES.indexOf(id(enchantment));
		return index < 0 ? FAVOURITES.size() : index;
	}

	private static String id(Holder<Enchantment> enchantment) {
		return enchantment.unwrapKey().map(key -> key.identifier().toString()).orElse("");
	}
}

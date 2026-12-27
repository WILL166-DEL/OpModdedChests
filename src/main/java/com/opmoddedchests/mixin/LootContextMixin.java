package com.opmoddedchests.mixin;

import com.opmoddedchests.loot.RootTableHolder;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LootContext.class)
public abstract class LootContextMixin implements RootTableHolder {
	@Unique
	private LootTable opmoddedchests$root;

	@Override
	public void opmoddedchests$startTable(LootTable table) {
		if (opmoddedchests$root == null) opmoddedchests$root = table;
	}

	@Override
	public LootTable opmoddedchests$rootTable() {
		return opmoddedchests$root;
	}
}

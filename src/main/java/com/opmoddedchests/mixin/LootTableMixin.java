package com.opmoddedchests.mixin;

import com.opmoddedchests.loot.RootTableHolder;
import java.util.function.Consumer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LootTable.class)
public abstract class LootTableMixin {
	@Inject(
			method = "getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V",
			at = @At("HEAD"))
	private void opmoddedchests$rememberRoot(LootContext context, Consumer<ItemStack> output, CallbackInfo ci) {
		((RootTableHolder) (Object) context).opmoddedchests$startTable((LootTable) (Object) this);
	}
}

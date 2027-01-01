package com.opmoddedchests.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.opmoddedchests.OpModdedChests;
import com.opmoddedchests.config.OpChestsConfig;
import com.opmoddedchests.deathmatch.Deathmatch;
import com.opmoddedchests.scan.OpItemPool;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/** /opchests reload | test [loot_table] | dump | deathmatch start, stop, arena, timer or status. Needs operator level 2, or cheats in single player. */
public final class OpChestsCommand {
	private static final Identifier DEFAULT_TABLE = Identifier.withDefaultNamespace("chests/simple_dungeon");

	private OpChestsCommand() {}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("opchests")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("reload").executes(OpChestsCommand::reload))
				.then(Commands.literal("test")
						.executes(context -> test(context, DEFAULT_TABLE))
						.then(Commands.argument("loot_table", IdentifierArgument.id())
								.executes(context -> test(context, IdentifierArgument.getId(context, "loot_table")))))
				.then(Commands.literal("dump").executes(OpChestsCommand::dump))
				.then(Commands.literal("deathmatch")
						.then(Commands.literal("start").executes(context -> deathmatch(context,
								Deathmatch.get().startSoon(), "The deathmatch starts in 10 seconds!", "A deathmatch is already running.")))
						.then(Commands.literal("stop").executes(context -> deathmatch(context,
								Deathmatch.get().stop(), "Deathmatch stopped.", "There is no deathmatch to stop.")))
						.then(Commands.literal("timer").executes(context -> {
							Deathmatch.get().restartTimer();
							return deathmatch(context, true, Deathmatch.get().status(), "");
						}))
						.then(Commands.literal("arena").executes(context -> deathmatch(context, true,
								Deathmatch.get().visitArena(context.getSource().getPlayerOrException()), "")))
						.then(Commands.literal("status").executes(context ->
								deathmatch(context, true, Deathmatch.get().status(), "")))));
	}

	private static int deathmatch(CommandContext<CommandSourceStack> context, boolean ok, String success, String failure) {
		if (ok) context.getSource().sendSuccess(() -> Component.literal(success), false);
		else context.getSource().sendFailure(Component.literal(failure));
		return ok ? 1 : 0;
	}

	private static int reload(CommandContext<CommandSourceStack> context) {
		if (!OpModdedChests.reload()) {
			context.getSource().sendFailure(Component.literal(
					"config/opmoddedchests.json has a mistake in it. Kept the old settings; see the log for the line."));
			return 0;
		}
		OpItemPool pool = OpItemPool.get();
		context.getSource().sendSuccess(() -> Component.literal(
				"Reloaded: " + pool.entries().size() + " OP items from " + pool.countByMod()), true);
		return pool.entries().size();
	}

	/** Places a real, unopened loot chest, so opening it exercises the same path as a structure chest. */
	private static int test(CommandContext<CommandSourceStack> context, Identifier table) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		ServerLevel level = context.getSource().getLevel();
		BlockPos pos = player.blockPosition().relative(player.getDirection(), 2);
		if (!level.getBlockState(pos).isAir()) {
			context.getSource().sendFailure(Component.literal("There is a block in the way. Face an open space and try again."));
			return 0;
		}
		level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState()
				.setValue(ChestBlock.FACING, player.getDirection().getOpposite()));
		if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity chest)) return 0;
		chest.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, table), level.getRandom().nextLong());

		String note = OpChestsConfig.get().isChestTable(table) ? "" : " (your config leaves this table alone)";
		context.getSource().sendSuccess(() -> Component.literal("Placed a test chest using " + table + note + ". Open it!"), false);
		return 1;
	}

	/** Writes every scanned item, including the rejected ones and why, to a file that opens in Excel. */
	private static int dump(CommandContext<CommandSourceStack> context) {
		OpItemPool pool = OpItemPool.get();
		List<String> lines = new ArrayList<>();
		lines.add("item,category,score,status");
		for (OpItemPool.Scanned row : pool.scanned()) {
			String status = row.result().accepted() ? "INCLUDED" : row.result().reason();
			lines.add(String.format(Locale.ROOT, "%s,%s,%.1f,%s", row.id(), row.result().category(), row.result().score(), status));
		}
		Path file = FabricLoader.getInstance().getGameDir().resolve("opmoddedchests-dump.csv");
		try {
			Files.write(file, lines);
		} catch (IOException e) {
			OpModdedChests.LOGGER.error("Could not write {}", file, e);
			context.getSource().sendFailure(Component.literal("Could not write the dump file. See the log."));
			return 0;
		}
		for (OpItemPool.Entry entry : pool.entries()) {
			OpModdedChests.LOGGER.info("[{}] {} score={}", entry.category(), entry.id(), Math.round(entry.score()));
		}
		context.getSource().sendSuccess(() -> Component.literal(
				pool.entries().size() + " OP items from " + pool.countByMod() + ". Full list: " + file.getFileName()), false);
		return pool.entries().size();
	}
}

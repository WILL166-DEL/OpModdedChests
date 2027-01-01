package com.opmoddedchests.deathmatch;

import com.opmoddedchests.OpModdedChests;
import com.opmoddedchests.config.OpChestsConfig;
import com.opmoddedchests.deathmatch.DeathmatchState.ReturnPoint;
import com.opmoddedchests.deathmatch.DeathmatchState.SavedWorld;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * After a set play time, moves everyone to an arena whose border closes in until one player is left.
 * Afterwards everybody goes back to where they were, and the world border and PvP rule are put back.
 */
public final class Deathmatch {
	public enum Phase { WAITING, FIGHT, CELEBRATION }

	private static final int ONE_MINUTE = 1200;
	private static final int BAR_FROM = 5 * ONE_MINUTE;
	private static final int CELEBRATION_TICKS = 200;
	private static final Set<Integer> ANNOUNCE_SECONDS = Set.of(900, 600, 300, 60, 30, 10, 5, 4, 3, 2, 1);

	private static Deathmatch current;

	private final MinecraftServer server;
	private final DeathmatchState state;
	private final Set<UUID> alive = new LinkedHashSet<>();
	/** Joined or respawned this tick. Handled a tick later, because the game is still placing them now. */
	private final Set<UUID> arrivals = new LinkedHashSet<>();
	private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), Component.literal("Deathmatch"),
			BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
	private DeathmatchConfig config;
	private Phase phase = Phase.WAITING;
	private Arena arena;
	private boolean forced;
	private boolean toldToWait;
	private int startingPlayers;
	private int phaseTicks;

	private Deathmatch(MinecraftServer server) {
		this.server = server;
		this.state = DeathmatchState.load(server);
		this.config = OpChestsConfig.get().deathmatch;
		if (state.world != null) restoreWorld(); // the server stopped in the middle of a match
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> current = new Deathmatch(server));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (current == null) return;
			if (current.phase != Phase.WAITING) current.sendEveryoneBack();
			if (current.arena != null) current.arena.release();
			current.state.save(server);
			current = null;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (current != null) current.tick();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (current != null) current.arrivals.add(handler.player.getUUID());
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			if (current != null) current.onLeave(handler.player);
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, keptEverything) -> {
			if (current != null && !keptEverything) current.arrivals.add(newPlayer.getUUID());
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (current != null && entity instanceof ServerPlayer player) current.eliminate(player, " is out!");
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
				current == null || !(entity instanceof ServerPlayer player) || !current.isProtected(player));
	}

	public static Deathmatch get() {
		return current;
	}

	// ---- Commands ----------------------------------------------------------------------------

	/** Starts in ten seconds, even with one player, so the arena can be tried out alone. */
	public boolean startSoon() {
		if (phase != Phase.WAITING) return false;
		config = OpChestsConfig.get().deathmatch;
		forced = true;
		state.finished = false;
		state.ticksPlayed = Math.max(0, totalTicks() - 200L);
		return true;
	}

	public boolean stop() {
		if (phase == Phase.WAITING) {
			boolean counting = forced || !state.finished;
			finishRound();
			state.finished = true;
			state.save(server);
			return counting;
		}
		broadcast(Component.literal("The deathmatch was stopped.").withStyle(ChatFormatting.YELLOW));
		sendEveryoneBack();
		return true;
	}

	/** Takes a player to look around the arena, or back again if they are already visiting. */
	public String visitArena(ServerPlayer player) {
		if (phase != Phase.WAITING) return "You can't visit while a deathmatch is running.";
		if (state.returns.containsKey(player.getStringUUID())) {
			sendBack(player);
			state.save(server);
			return "Welcome back.";
		}
		config = OpChestsConfig.get().deathmatch;
		Arena toVisit = arena != null ? arena : new Arena(server.overworld(), config);
		long start = System.nanoTime();
		toVisit.finish();
		OpModdedChests.LOGGER.info("Arena ready in {} ms", (System.nanoTime() - start) / 1_000_000);
		remember(player);
		state.save(server);
		move(player, server.overworld(), config.arenaX + 0.5, Arena.middleY(config), config.arenaZ + 0.5, 0, 0);
		if (arena == null) toVisit.release();
		return "Welcome to the arena! Use the same command to go back.";
	}

	public void restartTimer() {
		if (phase != Phase.WAITING) return;
		finishRound();
		state.finished = false;
		state.save(server);
	}

	public String status() {
		return switch (phase) {
			case FIGHT -> "Deathmatch running: " + alive.size() + " players left";
			case CELEBRATION -> "The deathmatch has just finished";
			case WAITING -> {
				if (state.finished) yield "No deathmatch planned. Use /opchests deathmatch start or timer";
				if (!config.enabled && !forced) yield "The deathmatch is turned off in the config";
				yield "Deathmatch in " + clock(remaining()) + (toldToWait ? " (waiting for more players)" : "");
			}
		};
	}

	public Phase phase() {
		return phase;
	}

	// ---- Every tick --------------------------------------------------------------------------

	private void tick() {
		if (!arrivals.isEmpty()) {
			List<UUID> arrived = List.copyOf(arrivals);
			arrivals.clear();
			for (UUID id : arrived) {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player != null && player.isAlive()) onArrival(player);
			}
		}
		switch (phase) {
			case WAITING -> tickCountdown();
			case FIGHT -> tickFight();
			case CELEBRATION -> {
				if (++phaseTicks >= CELEBRATION_TICKS) sendEveryoneBack();
			}
		}
	}

	private void tickCountdown() {
		config = OpChestsConfig.get().deathmatch;
		if (state.finished || !(config.enabled || forced) || server.getPlayerList().getPlayerCount() == 0) {
			if (!bar.getPlayers().isEmpty()) bar.removeAllPlayers();
			return;
		}

		int needed = forced ? 1 : config.minPlayers;
		if (remaining() <= ONE_MINUTE && fighters().size() < needed) {
			state.ticksPlayed = totalTicks() - ONE_MINUTE;
			if (!toldToWait) {
				toldToWait = true;
				bar.removeAllPlayers();
				broadcast(Component.literal("The deathmatch is ready! It needs at least " + needed
						+ " players and starts one minute after they are here.").withStyle(ChatFormatting.GOLD));
			}
			return;
		}
		toldToWait = false;

		if (remaining() <= ONE_MINUTE && arena == null) arena = new Arena(server.overworld(), config);
		// Give the chunks a moment to load in the background before building on them.
		if (arena != null && remaining() < ONE_MINUTE - 200) arena.tick();

		int left = remaining();
		if (left <= 0) {
			startFight();
			return;
		}
		if (left % 20 == 0) {
			int seconds = left / 20;
			if (ANNOUNCE_SECONDS.contains(seconds)) {
				broadcast(Component.literal("Deathmatch in " + words(seconds) + "!")
						.withStyle(seconds <= 60 ? ChatFormatting.RED : ChatFormatting.GOLD));
			}
			if (left <= BAR_FROM) {
				showBar("Deathmatch in " + clock(left), left / (float) Math.min(BAR_FROM, totalTicks()));
			}
		}
		state.ticksPlayed++;
		if (state.ticksPlayed % 600 == 0) state.save(server);
	}

	private void startFight() {
		List<ServerPlayer> players = new ArrayList<>(fighters());
		if (arena == null) arena = new Arena(server.overworld(), config);
		arena.finish();

		ServerLevel level = server.overworld();
		WorldBorder border = level.getWorldBorder();
		state.world = new SavedWorld(border.getCenterX(), border.getCenterZ(), border.getSize(), border.getDamagePerBlock(),
				border.getSafeZone(), border.getWarningBlocks(), level.getGameRules().get(GameRules.PVP));
		for (ServerPlayer player : players) remember(player);
		state.save(server); // written before anything changes, so a crash can be undone

		border.setCenter(config.arenaX + 0.5, config.arenaZ + 0.5);
		border.setSize(config.startSize);
		border.setDamagePerBlock(config.borderDamage);
		border.setSafeZone(0);
		border.setWarningBlocks(4);
		level.getGameRules().set(GameRules.PVP, true, server);

		phase = Phase.FIGHT;
		phaseTicks = 0;
		alive.clear();
		startingPlayers = players.size();
		Collections.shuffle(players);
		double ring = config.startSize * 0.4;
		for (int i = 0; i < players.size(); i++) {
			ServerPlayer player = players.get(i);
			double angle = 2 * Math.PI * i / players.size();
			int x = config.arenaX + (int) Math.round(Math.cos(angle) * ring);
			int z = config.arenaZ + (int) Math.round(Math.sin(angle) * ring);
			arena.clearSpot(x, z);
			alive.add(player.getUUID());
			player.setGameMode(GameType.SURVIVAL);
			player.setHealth(player.getMaxHealth());
			player.getFoodData().setFoodLevel(20);
			float facingMiddle = (float) Math.toDegrees(Math.atan2(-(config.arenaX - x), config.arenaZ - z));
			move(player, level, x + 0.5, config.arenaY + 1, z + 0.5, facingMiddle, 0);
		}
		title(Component.literal("DEATHMATCH").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
		broadcast(Component.literal("Last player standing wins. The border starts closing in "
				+ words(config.graceSeconds) + "!").withStyle(ChatFormatting.RED));
	}

	private void tickFight() {
		ServerLevel level = server.overworld();
		WorldBorder border = level.getWorldBorder();
		int grace = config.graceSeconds * 20;
		int shrink = DeathmatchConfig.ticks(config.shrinkMinutes);

		if (phaseTicks == grace) {
			border.lerpSizeBetween(config.startSize, config.endSize, shrink, level.getGameTime());
			title(Component.literal("FIGHT!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
		}
		phaseTicks++;

		if (alive.isEmpty() || (startingPlayers > 1 && alive.size() == 1)) {
			endFight();
			return;
		}
		if (phaseTicks > grace + shrink + DeathmatchConfig.ticks(config.overtimeMinutes)) {
			alive.clear();
			endFight();
			return;
		}
		if (phaseTicks % 10 == 0) {
			for (UUID id : alive) keepInArena(level, server.getPlayerList().getPlayer(id));
			int size = (int) Math.round(border.getSize());
			String text = phaseTicks < grace ? "Get ready! " + (grace - phaseTicks) / 20
					: "Border: " + size + " blocks wide  |  " + alive.size() + " left";
			showBar(text, size / (float) config.startSize);
		}
	}

	/** Ender pearls, portals and teleport items cannot be used to sit out the match. */
	private void keepInArena(ServerLevel level, ServerPlayer player) {
		if (player == null || !player.isAlive()) return;
		double limit = config.startSize / 2.0 + 16;
		boolean inside = player.level() == level && player.getY() > config.arenaY - 4
				&& Math.abs(player.getX() - config.arenaX) < limit && Math.abs(player.getZ() - config.arenaZ) < limit;
		if (inside) return;
		move(player, level, config.arenaX + 0.5, Arena.middleY(config), config.arenaZ + 0.5, player.getYRot(), 0);
		player.sendSystemMessage(Component.literal("You can't leave the deathmatch!").withStyle(ChatFormatting.RED));
	}

	private void endFight() {
		ServerPlayer winner = alive.isEmpty() ? null : server.getPlayerList().getPlayer(alive.iterator().next());
		Component text = winner == null ? Component.literal("Nobody wins the deathmatch!")
				: Component.literal(winner.getPlainTextName() + " WINS!");
		title(text.copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		broadcast(text.copy().append(" Everyone goes back in 10 seconds.").withStyle(ChatFormatting.GOLD));
		OpModdedChests.LOGGER.info("Deathmatch over: {}", text.getString());
		WorldBorder border = server.overworld().getWorldBorder();
		border.setSize(border.getSize()); // stop closing in
		bar.removeAllPlayers();
		phase = Phase.CELEBRATION;
		phaseTicks = 0;
	}

	private void sendEveryoneBack() {
		restoreWorld();
		phase = Phase.WAITING;
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			if (player.isAlive()) sendBack(player); // anyone on the death screen is sent back when they respawn
		}
		finishRound();
		state.finished = !config.repeat;
		state.save(server);
	}

	private void finishRound() {
		alive.clear();
		bar.removeAllPlayers();
		if (arena != null) arena.release();
		arena = null;
		forced = false;
		toldToWait = false;
		phaseTicks = 0;
		state.ticksPlayed = 0;
	}

	// ---- Players -----------------------------------------------------------------------------

	/** Also used after a respawn: during a match late or beaten players watch, otherwise they are put back. */
	private void onArrival(ServerPlayer player) {
		if (alive.contains(player.getUUID())) return;
		if (phase == Phase.WAITING) {
			if (state.returns.containsKey(player.getStringUUID())) {
				sendBack(player);
				state.save(server);
			}
			return;
		}
		remember(player);
		state.save(server);
		player.setGameMode(GameType.SPECTATOR);
		move(player, server.overworld(), config.arenaX + 0.5, config.arenaY + 12, config.arenaZ + 0.5, 0, 45);
		player.sendSystemMessage(Component.literal("You are watching the deathmatch. You go back when it ends.")
				.withStyle(ChatFormatting.GRAY));
	}

	private void onLeave(ServerPlayer player) {
		bar.removePlayer(player);
		eliminate(player, " left the deathmatch!");
	}

	private void eliminate(ServerPlayer player, String what) {
		if (phase != Phase.FIGHT || !alive.remove(player.getUUID())) return;
		broadcast(Component.literal(player.getPlainTextName() + what + " " + alive.size() + " left.")
				.withStyle(ChatFormatting.YELLOW));
	}

	private boolean isProtected(ServerPlayer player) {
		if (phase == Phase.CELEBRATION) return state.returns.containsKey(player.getStringUUID());
		return phase == Phase.FIGHT && phaseTicks < config.graceSeconds * 20 && alive.contains(player.getUUID());
	}

	private List<ServerPlayer> fighters() {
		return server.getPlayerList().getPlayers().stream()
				.filter(player -> player.isAlive() && player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR).toList();
	}

	private void remember(ServerPlayer player) {
		state.returns.putIfAbsent(player.getStringUUID(), new ReturnPoint(player.level().dimension().identifier().toString(),
				player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(),
				player.gameMode.getGameModeForPlayer().getName()));
	}

	private void sendBack(ServerPlayer player) {
		ReturnPoint point = state.returns.remove(player.getStringUUID());
		if (point == null) return;
		Identifier dimension = Identifier.tryParse(point.dimension());
		ServerLevel level = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
		player.setGameMode(GameType.byName(point.gameMode(), GameType.SURVIVAL));
		move(player, level != null ? level : server.overworld(), point.x(), point.y(), point.z(), point.yaw(), point.pitch());
	}

	private static void move(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
		if (player.isSleeping()) player.stopSleepInBed(true, true);
		player.stopRiding();
		player.closeContainer();
		player.teleportTo(level, x, y, z, Set.of(), yaw, pitch, true);
		player.resetFallDistance();
	}

	// ---- World and messages ------------------------------------------------------------------

	private void restoreWorld() {
		SavedWorld saved = state.world;
		if (saved == null) return;
		ServerLevel level = server.overworld();
		WorldBorder border = level.getWorldBorder();
		border.setCenter(saved.centerX(), saved.centerZ());
		border.setSize(saved.size());
		border.setDamagePerBlock(saved.damage());
		border.setSafeZone(saved.safeZone());
		border.setWarningBlocks(saved.warningBlocks());
		level.getGameRules().set(GameRules.PVP, saved.pvp(), server);
		state.world = null;
	}

	private int totalTicks() {
		return DeathmatchConfig.ticks(config.minutesUntilStart);
	}

	private int remaining() {
		return (int) Math.max(0, totalTicks() - state.ticksPlayed);
	}

	private void showBar(String text, float progress) {
		bar.setName(Component.literal(text));
		bar.setProgress(Math.clamp(progress, 0f, 1f));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) bar.addPlayer(player);
	}

	private void broadcast(Component message) {
		server.getPlayerList().broadcastSystemMessage(message, false);
	}

	private void title(Component text) {
		server.getPlayerList().broadcastAll(new ClientboundSetTitleTextPacket(text));
	}

	private static String clock(int ticks) {
		int seconds = (ticks + 19) / 20;
		return String.format("%d:%02d", seconds / 60, seconds % 60);
	}

	private static String words(int seconds) {
		if (seconds >= 60) return seconds / 60 + (seconds < 120 ? " minute" : " minutes");
		return seconds + (seconds == 1 ? " second" : " seconds");
	}
}

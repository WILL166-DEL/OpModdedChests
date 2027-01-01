package com.opmoddedchests.deathmatch;

/** The "deathmatch" section of config/opmoddedchests.json. */
public final class DeathmatchConfig {
	public boolean enabled = true;
	/** Counts only while someone is online, and carries on after a server restart. */
	public double minutesUntilStart = 30;
	/** The countdown waits at one minute until this many players are online. */
	public int minPlayers = 2;
	/** true = the timer starts again after each deathmatch. false = one per world, or use the start command. */
	public boolean repeat = false;

	/** Middle of the arena floor, in the sky of the Overworld, far from where people play. */
	public int arenaX = 10000;
	public int arenaY = 260;
	public int arenaZ = 10000;

	/** true = a plain stone platform instead of the colosseum, for phones or PCs that struggle. */
	public boolean simpleArena = false;

	/** Width in blocks when the fight starts, and when the border stops closing in. */
	public int startSize = 100;
	public int endSize = 6;
	public double shrinkMinutes = 5;
	/** Nobody can be hurt, and the border stays still, for this long at the start. */
	public int graceSeconds = 10;
	/** After the border has fully closed, the match is a draw if there is no winner by then. */
	public double overtimeMinutes = 2;
	/** Damage per second for each block a player is outside the border. */
	public double borderDamage = 1;

	public void clamp() {
		minutesUntilStart = Math.max(0.1, minutesUntilStart);
		minPlayers = Math.max(1, minPlayers);
		arenaX = Math.clamp(arenaX, -29_000_000, 29_000_000);
		arenaZ = Math.clamp(arenaZ, -29_000_000, 29_000_000);
		arenaY = Math.clamp(arenaY, -20, 270);
		startSize = Math.clamp(startSize, 16, 300);
		endSize = Math.clamp(endSize, 1, startSize);
		shrinkMinutes = Math.max(0.02, shrinkMinutes);
		graceSeconds = Math.max(0, graceSeconds);
		overtimeMinutes = Math.max(0, overtimeMinutes);
		borderDamage = Math.max(0, borderDamage);
	}

	static int ticks(double minutes) {
		return (int) Math.round(minutes * 60 * 20);
	}
}

package dev.uhc;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;

public class Settings {

    private final UHCPlugin plugin;

    public String worldName = "world";
    public int teamSize = 2;
    public int maxHealth = 40;
    public int borderSize = 20000;
    public int spawnMinRadius = 5000;
    public int spawnMaxRadius = 9000;
    public int minPlayerDistance = 200;
    public boolean friendlyFire = false;
    public boolean spawnTogether = false;
    public int minPlayers = 2;
    public double borderSpeed = 4.317;
    public int finalRadius = 2000;
    public int finalWarnSize = 500;
    public int finalBossSize = 400;
    public int finalPvpDelay = 60;
    public List<String> kit = new ArrayList<>();
    public int barrierMinutes = 60;
    public int graceSeconds = 120;
    public int rescueDepth = 100;
    public int damagePace = 1;               // 0 lento, 1 normal, 2 rapido
    public final int[] daySizes = {16000, 12000, 8000, 4000, 2000};

    private static final List<List<Integer>> PACES = List.of(
            List.of(60, 60, 20, 20, 10, 10, 6, 6, 4, 4, 2),
            List.of(30, 30, 10, 10, 5, 5, 3, 3, 2, 2, 1),
            List.of(15, 15, 5, 5, 3, 3, 2, 2, 1));

    /** Segundos de espera antes de cada corazon perdido; el ultimo se repite. */
    public List<Integer> damageSteps() { return PACES.get(damagePace); }

    public int daySize(int day) { return daySizes[Math.max(1, Math.min(5, day)) - 1]; }

    public Settings(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        FileConfiguration c = plugin.getConfig();
        worldName = c.getString("world", "world");
        teamSize = c.getInt("team-size", 2);
        maxHealth = c.getInt("max-health", 40);
        borderSize = c.getInt("border-size", 20000);
        spawnMinRadius = c.getInt("spawn-min-radius", 5000);
        spawnMaxRadius = c.getInt("spawn-max-radius", 9000);
        minPlayerDistance = c.getInt("min-player-distance", 200);
        friendlyFire = c.getBoolean("friendly-fire", false);
        spawnTogether = c.getBoolean("spawn-together", false);
        minPlayers = c.getInt("min-players", 2);
        borderSpeed = c.getDouble("border-speed", 4.317);
        finalRadius = c.getInt("final-teleport-radius", 2000);
        finalWarnSize = c.getInt("final-warn-size", 500);
        finalBossSize = c.getInt("final-boss-size", 400);
        finalPvpDelay = c.getInt("final-pvp-delay-seconds", 60);
        kit = new ArrayList<>(c.getStringList("starter-kit"));
        barrierMinutes = c.getInt("barrier.minutes-per-day", 60);
        graceSeconds = c.getInt("barrier.grace-seconds", 120);
        rescueDepth = c.getInt("barrier.rescue-depth", 100);
        damagePace = c.getInt("barrier.damage-pace", 1);
        for (int d = 1; d <= 5; d++) daySizes[d - 1] = c.getInt("barrier.size-by-day." + d, daySizes[d - 1]);
        clamp();
    }

    public void save() {
        clamp();
        FileConfiguration c = plugin.getConfig();
        c.set("world", worldName);
        c.set("team-size", teamSize);
        c.set("max-health", maxHealth);
        c.set("border-size", borderSize);
        c.set("spawn-min-radius", spawnMinRadius);
        c.set("spawn-max-radius", spawnMaxRadius);
        c.set("min-player-distance", minPlayerDistance);
        c.set("friendly-fire", friendlyFire);
        c.set("spawn-together", spawnTogether);
        c.set("min-players", minPlayers);
        c.set("border-speed", borderSpeed);
        c.set("final-teleport-radius", finalRadius);
        c.set("final-warn-size", finalWarnSize);
        c.set("final-boss-size", finalBossSize);
        c.set("final-pvp-delay-seconds", finalPvpDelay);
        c.set("starter-kit", kit);
        c.set("barrier.minutes-per-day", barrierMinutes);
        c.set("barrier.grace-seconds", graceSeconds);
        c.set("barrier.rescue-depth", rescueDepth);
        c.set("barrier.damage-pace", damagePace);
        for (int d = 1; d <= 5; d++) c.set("barrier.size-by-day." + d, daySizes[d - 1]);
        plugin.saveConfig();
    }

    public void clamp() {
        teamSize = Math.max(2, Math.min(5, teamSize));
        maxHealth = Math.max(2, Math.min(200, maxHealth));
        if (maxHealth % 2 != 0) maxHealth++;
        borderSize = Math.max(1000, borderSize);
        spawnMinRadius = Math.max(0, spawnMinRadius);
        spawnMaxRadius = Math.max(spawnMinRadius + 100, spawnMaxRadius);
        minPlayerDistance = Math.max(0, Math.min(2000, minPlayerDistance));
        minPlayers = Math.max(1, minPlayers);
        borderSpeed = Math.max(0.5, borderSpeed);
        finalRadius = Math.max(100, finalRadius);
        finalBossSize = Math.max(50, finalBossSize);
        finalWarnSize = Math.max(finalBossSize + 10, finalWarnSize);
        finalPvpDelay = Math.max(0, finalPvpDelay);
        barrierMinutes = Math.max(1, Math.min(600, barrierMinutes));
        graceSeconds = Math.max(10, Math.min(600, graceSeconds));
        rescueDepth = Math.max(10, rescueDepth);
        damagePace = Math.max(0, Math.min(2, damagePace));
        for (int d = 0; d < 5; d++) daySizes[d] = Math.max(100, daySizes[d]);
    }
}

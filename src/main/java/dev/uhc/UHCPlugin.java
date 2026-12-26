package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class UHCPlugin extends JavaPlugin {

    private Settings settings;
    private GameManager game;
    private ScoreboardService scoreboards;
    private SettingsGui settingsGui;
    private TempleRegistry temples;
    private DayManager days;
    private FinalManager finalManager;
    private CustomItems items;
    private CustomMobs mobs;
    private Hallucinations hallucinations;
    private NetherPortals portals;
    private Loot loot;
    private MobModels mobModels;
    private Barrier barrier;
    private Spectators spectators;
    private Gems gems;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = new Settings(this);
        settings.load();

        game = new GameManager(this);
        game.loadState();

        barrier = new Barrier(this);
        barrier.load();

        spectators = new Spectators(this);

        gems = new Gems(this);

        temples = new TempleRegistry(this);
        temples.load();
        days = new DayManager(this);
        days.load();
        finalManager = new FinalManager(this);
        finalManager.load();

        scoreboards = new ScoreboardService(this);
        scoreboards.start();

        settingsGui = new SettingsGui(this);

        items = new CustomItems(this);
        items.registerRecipes();
        mobs = new CustomMobs(this);
        hallucinations = new Hallucinations(this);
        portals = new NetherPortals(this);
        loot = new Loot(this);
        mobModels = new MobModels(this, mobs);

        Bukkit.getPluginManager().registerEvents(new GameListener(this), this);
        Bukkit.getPluginManager().registerEvents(new ItemListener(this), this);
        Bukkit.getPluginManager().registerEvents(new RulesListener(this), this);
        Bukkit.getPluginManager().registerEvents(new MobListener(this, mobs, hallucinations), this);
        Bukkit.getPluginManager().registerEvents(portals, this);
        Bukkit.getPluginManager().registerEvents(loot, this);
        Bukkit.getPluginManager().registerEvents(settingsGui, this);
        Bukkit.getPluginManager().registerEvents(barrier, this);
        barrier.start();
        Bukkit.getPluginManager().registerEvents(spectators, this);
        spectators.start();
        Bukkit.getPluginManager().registerEvents(gems, this);
        gems.start();

        UhcCommand executor = new UhcCommand(this);
        for (String name : new String[]{"start", "uhcstop", "uhcrestart", "ajustes", "coords", "tc", "dia", "pvp", "templo", "borde", "final", "uhcgive", "uhcmob"}) {
            PluginCommand pc = getCommand(name);
            if (pc != null) pc.setExecutor(executor);
        }

        // Guardado periodico (30 s)
        Bukkit.getScheduler().runTaskTimer(this, () -> game.saveState(), 600L, 600L);
        getLogger().info("UHCAlcantarillas listo. Estado: " + game.getState());
    }

    @Override
    public void onDisable() {
        if (items != null) items.unregisterRecipes();
        if (portals != null) portals.removeAll();
        if (mobModels != null) mobModels.removeAll();
        if (loot != null) loot.unregisterRecipes();
        if (hallucinations != null) hallucinations.clearAll();
        if (barrier != null) { barrier.save(); barrier.clearVisuals(); }
        if (game != null) game.saveState();
        if (scoreboards != null) scoreboards.stop();
    }

    public Settings getSettings() { return settings; }
    public GameManager getGame() { return game; }
    public ScoreboardService getScoreboards() { return scoreboards; }
    public SettingsGui getSettingsGui() { return settingsGui; }
    public TempleRegistry getTemples() { return temples; }
    public DayManager getDays() { return days; }
    public FinalManager getFinalManager() { return finalManager; }
    public CustomItems getItems() { return items; }
    public CustomMobs getMobs() { return mobs; }
    public Hallucinations getHallucinations() { return hallucinations; }
    public NetherPortals getPortals() { return portals; }
    public Barrier getBarrier() { return barrier; }
    public Spectators getSpectators() { return spectators; }
    public Gems getGems() { return gems; }
    public Loot getLoot() { return loot; }
    public MobModels getMobModels() { return mobModels; }

    public static Component msg(String text, NamedTextColor color) {
        return Component.text("[UHC] ", NamedTextColor.GOLD).append(Component.text(text, color));
    }
}

package dev.uhc;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

/** Coordenadas de los 5 templos. Se guardan en temples.yml y se conservan entre partidas. */
public class TempleRegistry {

    public static final int COUNT = 5;

    public record Temple(String world, int x, int y, int z) {
        public String describe() {
            return x + ", " + y + ", " + z;
        }
    }

    private final UHCPlugin plugin;
    private final Map<Integer, Temple> temples = new TreeMap<>();

    public TempleRegistry(UHCPlugin plugin) {
        this.plugin = plugin;
    }

    private File file() {
        return new File(plugin.getDataFolder(), "temples.yml");
    }

    public Temple get(int n) { return temples.get(n); }
    public void set(int n, Temple t) { temples.put(n, t); }
    public void remove(int n) { temples.remove(n); }

    public void load() {
        File f = file();
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection s = y.getConfigurationSection("temples");
        if (s == null) return;
        for (String k : s.getKeys(false)) {
            try {
                int n = Integer.parseInt(k);
                temples.put(n, new Temple(s.getString(k + ".world", "world"),
                        s.getInt(k + ".x"), s.getInt(k + ".y"), s.getInt(k + ".z")));
            } catch (NumberFormatException ignored) { }
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (var e : temples.entrySet()) {
            String k = "temples." + e.getKey();
            y.set(k + ".world", e.getValue().world());
            y.set(k + ".x", e.getValue().x());
            y.set(k + ".y", e.getValue().y());
            y.set(k + ".z", e.getValue().z());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file());
        } catch (IOException ex) {
            plugin.getLogger().warning("No se pudo guardar temples.yml: " + ex.getMessage());
        }
    }
}

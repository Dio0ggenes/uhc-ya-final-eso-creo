package dev.uhc;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.meta.ItemMeta;

/** Aplica los modelos de item del resource pack (assets/uhc/items/*.json) si estan activados. */
public final class Models {

    private Models() { }

    public static void apply(UHCPlugin plugin, ItemMeta meta, String model) {
        if (model == null) return;
        if (!plugin.getConfig().getBoolean("resource-pack.use-item-models", true)) return;
        meta.setItemModel(new NamespacedKey("uhc", model));
    }
}

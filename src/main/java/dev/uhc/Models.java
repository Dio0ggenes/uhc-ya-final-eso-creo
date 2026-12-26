package dev.uhc;

import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;

import java.util.List;

/**
 * Marca los objetos con custom_model_data. Sin resource pack se ven como el objeto vanilla;
 * con el pack, assets/minecraft/items/<material>.json elige la textura propia.
 */
public final class Models {

    private Models() { }

    public static void apply(ItemMeta meta, String model) {
        if (model == null) return;
        CustomModelDataComponent data = meta.getCustomModelDataComponent();
        data.setStrings(List.of("uhc:" + model));
        meta.setCustomModelDataComponent(data);
    }

    /** Modelos 3D de mobs: activados salvo que se apague en config.yml (el pack lo manda el servidor). */
    public static boolean mobModels(UHCPlugin plugin) {
        return plugin.getConfig().getBoolean("resource-pack.use-mob-models", true);
    }
}

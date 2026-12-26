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

    /** Los modelos 3D de mobs solo valen si todos tienen el pack. */
    public static boolean mobModels(UHCPlugin plugin) {
        var c = plugin.getConfig();
        boolean sent = c.getBoolean("resource-pack.force", true) && !c.getString("resource-pack.url", "").isBlank();
        return c.getBoolean("resource-pack.use-mob-models", true)
                && (sent || c.getBoolean("resource-pack.everyone-has-it", false));
    }
}

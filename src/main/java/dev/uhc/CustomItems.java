package dev.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.components.FoodComponent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/** Items custom (identificados por un tag interno) y sus recetas. */
public class CustomItems {

    public static final String GOLDEN_HEAD = "cabeza_dorada";
    public static final String NUGGET_APPLE = "manzana_pepitas";
    public static final String GOLDEN_BREAD = "pan_dorado";
    public static final String GOLDEN_FLESH = "carne_dorada";
    public static final String REVIVER = "revividor";
    public static final List<String> IDS = List.of(GOLDEN_HEAD, NUGGET_APPLE, GOLDEN_BREAD, GOLDEN_FLESH, REVIVER);

    private final UHCPlugin plugin;
    private final NamespacedKey key;
    private final List<NamespacedKey> recipeKeys = new ArrayList<>();

    public CustomItems(UHCPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "uhc_item");
    }

    public String idOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    public ItemStack create(String id) {
        return switch (id) {
            case GOLDEN_HEAD -> make(Material.PLAYER_HEAD, id, "Cabeza dorada", NamedTextColor.GOLD,
                    "Clic derecho para usar.", "Cura 2 corazones al instante.");
            case NUGGET_APPLE -> edible(make(Material.APPLE, id, "Manzana de pepitas", NamedTextColor.YELLOW,
                    "Una manzana bañada en pepitas de oro.", "Cura 2 corazones al instante."), 4, 2.4f);
            case GOLDEN_BREAD -> edible(make(Material.BREAD, id, "Pan dorado", NamedTextColor.GOLD,
                    "Cura 2 corazones al instante y sacia mucho."), 5, 6.0f);
            case GOLDEN_FLESH -> edible(make(Material.ROTTEN_FLESH, id, "Carne podrida dorada", NamedTextColor.DARK_GREEN,
                    "Cura 2 corazones al instante."), 4, 0.8f);
            case REVIVER -> make(Material.HEART_OF_THE_SEA, id, "Revividor", NamedTextColor.AQUA,
                    "Clic derecho para revivir a un compañero caído.");
            default -> null;
        };
    }

    /**
     * Permite comer el item aunque la barra de hambre este llena (si no, en un UHC sin
     * regeneracion natural no se podrian usar estos items curativos con la comida al maximo).
     */
    private ItemStack edible(ItemStack it, int nutrition, float saturation) {
        ItemMeta meta = it.getItemMeta();
        FoodComponent food = meta.getFood();
        food.setNutrition(nutrition);
        food.setSaturation(saturation);
        food.setCanAlwaysEat(true);
        meta.setFood(food);
        it.setItemMeta(meta);
        return it;
    }

    public ItemStack goldenHead() { return create(GOLDEN_HEAD); }
    public ItemStack reviver() { return create(REVIVER); }

    private ItemStack make(Material m, String id, String name, NamedTextColor color, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(Component.text(s, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(l);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        Models.apply(plugin, meta, modelOf(id));
        it.setItemMeta(meta);
        return it;
    }

    /** Nombre del modelo de item en el resource pack (assets/uhc/items/<nombre>.json). */
    private static String modelOf(String id) {
        return switch (id) {
            case GOLDEN_HEAD -> "golden_head";
            case NUGGET_APPLE -> "nugget_apple";
            case GOLDEN_BREAD -> "golden_bread";
            case GOLDEN_FLESH -> "golden_flesh";
            case REVIVER -> "reviver";
            default -> null;
        };
    }

    public ItemStack playerHead(OfflinePlayer owner) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta m = (SkullMeta) head.getItemMeta();
        m.setOwningPlayer(owner);
        String name = owner.getName() != null ? owner.getName() : "?";
        m.displayName(Component.text("Cabeza de " + name, NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        head.setItemMeta(m);
        return head;
    }

    // ------------------------------------------------------------------ recetas

    private NamespacedKey recipeKey(String name) {
        NamespacedKey k = new NamespacedKey(plugin, name);
        Bukkit.removeRecipe(k);
        recipeKeys.add(k);
        return k;
    }

    public void registerRecipes() {
        // Cabeza dorada: 8 lingotes de oro alrededor de una cabeza de jugador
        ShapedRecipe head = new ShapedRecipe(recipeKey("cabeza_dorada"), create(GOLDEN_HEAD));
        head.shape("GGG", "GHG", "GGG");
        head.setIngredient('G', Material.GOLD_INGOT);
        head.setIngredient('H', new RecipeChoice.MaterialChoice(Material.PLAYER_HEAD));
        Bukkit.addRecipe(head);

        // Manzana de pepitas: manzana rodeada de 8 pepitas
        ShapedRecipe apple = new ShapedRecipe(recipeKey("manzana_pepitas"), create(NUGGET_APPLE));
        apple.shape("NNN", "NAN", "NNN");
        apple.setIngredient('N', Material.GOLD_NUGGET);
        apple.setIngredient('A', Material.APPLE);
        Bukkit.addRecipe(apple);

        // Pan dorado: pan + lingote de oro
        ShapelessRecipe bread = new ShapelessRecipe(recipeKey("pan_dorado"), create(GOLDEN_BREAD));
        bread.addIngredient(Material.BREAD);
        bread.addIngredient(Material.GOLD_INGOT);
        Bukkit.addRecipe(bread);

        // Carne podrida dorada: carne podrida + 4 pepitas
        ShapelessRecipe flesh = new ShapelessRecipe(recipeKey("carne_dorada"), create(GOLDEN_FLESH));
        flesh.addIngredient(Material.ROTTEN_FLESH);
        flesh.addIngredient(4, Material.GOLD_NUGGET);
        Bukkit.addRecipe(flesh);

        // Revividor: bloque de diamante en el centro y 4 bloques de hierro en las esquinas
        ShapedRecipe rev = new ShapedRecipe(recipeKey("revividor"), create(REVIVER));
        rev.shape("I I", " D ", "I I");
        rev.setIngredient('I', Material.IRON_BLOCK);
        rev.setIngredient('D', Material.DIAMOND_BLOCK);
        Bukkit.addRecipe(rev);
    }

    public void unregisterRecipes() {
        for (NamespacedKey k : recipeKeys) Bukkit.removeRecipe(k);
        recipeKeys.clear();
    }
}

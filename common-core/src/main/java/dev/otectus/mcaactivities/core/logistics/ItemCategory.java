package dev.otectus.mcaactivities.core.logistics;

import java.util.Locale;

/**
 * Semantic classification categories for autonomous villager item sorting and routing.
 *
 * <p>Preservation invariant: {@link #EXPLICIT_WASTE} is NEVER assigned by fallback. Any item whose
 * purpose is uncertain or unrecognized resolves to {@link #UNCLASSIFIED_PRESERVE} and is stored safely.
 */
public enum ItemCategory {
    VALUABLES_AND_CURRENCY(100, true, false, false),
    EQUIPMENT_WEAPONS_AND_ARMOR(90, true, false, false),
    FOOD_READY(85, false, true, false),
    FOOD_RAW_AND_INGREDIENTS(80, false, true, false),
    AGRICULTURE_SEEDS_AND_CROPS(75, false, true, false),
    ORES_AND_METALS(70, true, false, false),
    TOOLS_AND_UTILITY(65, false, false, false),
    CRAFTING_AND_PROFESSION_SUPPLIES(55, false, false, false),
    BUILDING_MATERIALS(45, false, false, false),
    COMPOSTABLE_SURPLUS(30, false, false, false),
    EXPLICIT_WASTE(10, false, false, true),
    UNCLASSIFIED_PRESERVE(40, false, false, false);

    private final int defaultPriority;
    private final boolean securePreferred;
    private final boolean foodOrAgriculture;
    private final boolean disposable;

    ItemCategory(int defaultPriority, boolean securePreferred, boolean foodOrAgriculture, boolean disposable) {
        this.defaultPriority = defaultPriority;
        this.securePreferred = securePreferred;
        this.foodOrAgriculture = foodOrAgriculture;
        this.disposable = disposable;
    }

    public int defaultPriority() {
        return defaultPriority;
    }

    public boolean prefersSecureStorage() {
        return securePreferred;
    }

    public boolean isFoodOrAgriculture() {
        return foodOrAgriculture;
    }

    public boolean isDisposableCategory() {
        return disposable;
    }

    public static ItemCategory parseOrNull(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        for (ItemCategory c : values()) {
            if (c.name().equals(norm)) return c;
        }
        return switch (norm) {
            case "VALUABLES", "CURRENCY", "TREASURE" -> VALUABLES_AND_CURRENCY;
            case "EQUIPMENT", "WEAPONS", "ARMOR", "GEAR" -> EQUIPMENT_WEAPONS_AND_ARMOR;
            case "FOOD", "MEALS", "PREPARED_FOOD" -> FOOD_READY;
            case "RAW_FOOD", "INGREDIENTS" -> FOOD_RAW_AND_INGREDIENTS;
            case "AGRICULTURE", "SEEDS", "CROPS", "FARM" -> AGRICULTURE_SEEDS_AND_CROPS;
            case "ORES", "METALS", "INGOTS" -> ORES_AND_METALS;
            case "TOOLS", "UTILITY" -> TOOLS_AND_UTILITY;
            case "SUPPLIES", "CRAFTING", "PROFESSION", "MATERIALS_AND_SUPPLIES" -> CRAFTING_AND_PROFESSION_SUPPLIES;
            case "BUILDING", "BLOCKS", "CONSTRUCTION" -> BUILDING_MATERIALS;
            case "COMPOST", "COMPOSTABLE" -> COMPOSTABLE_SURPLUS;
            case "WASTE", "TRASH", "DISPOSAL" -> EXPLICIT_WASTE;
            case "PRESERVE", "GENERAL", "UNCLASSIFIED" -> UNCLASSIFIED_PRESERVE;
            default -> null;
        };
    }
}

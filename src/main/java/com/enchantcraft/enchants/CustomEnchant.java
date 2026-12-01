package com.enchantcraft.enchants;

import org.bukkit.Material;

import java.util.List;

public class CustomEnchant {

    public enum TargetType {
        ALL("Tất cả trang bị"),
        WEAPON("Vũ khí (Kiếm / Rìu / Cung / Nỏ / Đinh ba / Chùy)"),
        SWORD("Kiếm"),
        AXE("Rìu"),
        MACE("Chùy (Mace)"),
        SWORD_AXE("Kiếm & Rìu"),
        AXE_MACE("Rìu & Chùy (Mace)"),
        WEAPON_BOW("Vũ khí cận chiến & Cung/Nỏ"),
        WEAPON_TOOL("Vũ khí & Công cụ đào"),
        SWORD_PICKAXE("Kiếm & Cúp"),
        BOW("Cung & Nỏ"),
        TRIDENT("Đinh ba"),
        TOOL("Công cụ đào (Cúp / Rìu / Xẻng / Cuốc)"),
        PICKAXE("Cúp"),
        PICKAXE_SHOVEL("Cúp & Xẻng"),
        HOE("Cuốc"),
        FISHING_ROD("Cần câu"),
        SHIELD("Khiên"),
        ARMOR("Tất cả Giáp"),
        HELMET("Mũ giáp"),
        CHESTPLATE("Áo giáp"),
        HELMET_CHESTPLATE("Mũ & Áo giáp"),
        LEGGINGS("Quần giáp"),
        BOOTS("Giày"),
        LEGGINGS_BOOTS("Quần & Giày");

        private final String label;

        TargetType(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public boolean matches(Material mat) {
            String name = mat.name();
            boolean isSword = name.endsWith("_SWORD");
            boolean isAxe = name.endsWith("_AXE");
            boolean isPickaxe = name.endsWith("_PICKAXE");
            boolean isShovel = name.endsWith("_SHOVEL");
            boolean isHoe = name.endsWith("_HOE");
            boolean isBow = mat == Material.BOW || mat == Material.CROSSBOW;
            boolean isMace = mat == Material.MACE;
            boolean isTrident = mat == Material.TRIDENT;

            return switch (this) {
                case ALL -> isSword || isAxe || isPickaxe || isShovel || isHoe
                        || name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                        || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")
                        || isBow || isTrident || mat == Material.FISHING_ROD
                        || mat == Material.SHIELD || isMace;
                case WEAPON -> isSword || isAxe || isBow || isTrident || isMace;
                case SWORD -> isSword;
                case AXE -> isAxe;
                case MACE -> isMace;
                case SWORD_AXE -> isSword || isAxe;
                case AXE_MACE -> isAxe || isMace;
                case WEAPON_BOW -> isSword || isAxe || isBow || isTrident || isMace;
                case WEAPON_TOOL -> isSword || isAxe || isPickaxe || isShovel || isHoe || isMace || isTrident;
                case SWORD_PICKAXE -> isSword || isPickaxe;
                case BOW -> isBow;
                case TRIDENT -> isTrident;
                case TOOL -> isPickaxe || isAxe || isShovel || isHoe;
                case PICKAXE -> isPickaxe;
                case PICKAXE_SHOVEL -> isPickaxe || isShovel;
                case HOE -> isHoe;
                case FISHING_ROD -> mat == Material.FISHING_ROD;
                case SHIELD -> mat == Material.SHIELD;
                case ARMOR -> name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
                case HELMET -> name.endsWith("_HELMET");
                case CHESTPLATE -> name.endsWith("_CHESTPLATE");
                case HELMET_CHESTPLATE -> name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE");
                case LEGGINGS -> name.endsWith("_LEGGINGS");
                case BOOTS -> name.endsWith("_BOOTS");
                case LEGGINGS_BOOTS -> name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
            };
        }
    }

    public enum TriggerType {
        ATTACK,
        DEFEND,
        KILL,
        MINE,
        SHOOT,
        INTERACT,
        SNEAK,
        SNEAK_INTERACT,
        PASSIVE,
        FATAL_DAMAGE,
        FISH_REEL
    }

    private final String id;
    private final String displayName;
    private final TargetType targetType;
    private final String description;
    private final TriggerType triggerType;
    private final double chance;
    private final int cooldownSeconds;
    private final int maxLevel;
    private final boolean activeSkill;
    private final List<String> actions;

    public CustomEnchant(String id, String displayName, TargetType targetType, String description,
                         TriggerType triggerType, double chance, int cooldownSeconds,
                         int maxLevel, boolean activeSkill, List<String> actions) {
        this.id = id.toLowerCase();
        this.displayName = displayName;
        this.targetType = targetType;
        this.description = description;
        this.triggerType = triggerType;
        this.chance = chance;
        this.cooldownSeconds = cooldownSeconds;
        this.maxLevel = Math.max(1, maxLevel);
        this.activeSkill = activeSkill;
        this.actions = actions;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public TargetType getTargetType() { return targetType; }
    public String getDescription() { return description; }
    public TriggerType getTriggerType() { return triggerType; }
    public double getChance() { return chance; }
    public int getCooldownSeconds() { return cooldownSeconds; }
    public int getMaxLevel() { return maxLevel; }
    public boolean isActiveSkill() { return activeSkill; }
    public List<String> getActions() { return actions; }
}

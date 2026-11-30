package com.enchantcraft.enchants;

import org.bukkit.Material;

import java.util.List;

public class CustomEnchant {

    public enum TargetType {
        ALL("Tất cả trang bị"),
        WEAPON("Vũ khí (Kiếm / Rìu / Cung / Nỏ / Đinh ba)"),
        SWORD("Kiếm"),
        AXE("Rìu"),
        SWORD_AXE("Kiếm & Rìu"),
        BOW("Cung & Nỏ"),
        TRIDENT("Đinh ba"),
        TOOL("Công cụ đào (Cúp / Rìu / Xẻng / Cuốc)"),
        PICKAXE("Cúp"),
        HOE("Cuốc"),
        FISHING_ROD("Cần câu"),
        ARMOR("Tất cả Giáp"),
        HELMET("Mũ giáp"),
        CHESTPLATE("Áo giáp"),
        HELMET_CHESTPLATE("Mũ & Áo giáp"),
        LEGGINGS("Quần giáp"),
        BOOTS("Giày");

        private final String label;

        TargetType(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public boolean matches(Material mat) {
            String name = mat.name();
            return switch (this) {
                case ALL -> name.endsWith("_SWORD") || name.endsWith("_AXE") || name.endsWith("_PICKAXE")
                        || name.endsWith("_SHOVEL") || name.endsWith("_HOE") || name.endsWith("_HELMET")
                        || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")
                        || mat == Material.BOW || mat == Material.CROSSBOW || mat == Material.TRIDENT
                        || mat == Material.FISHING_ROD || mat == Material.SHIELD || mat == Material.MACE;
                case WEAPON -> name.endsWith("_SWORD") || name.endsWith("_AXE") || mat == Material.BOW
                        || mat == Material.CROSSBOW || mat == Material.TRIDENT || mat == Material.MACE;
                case SWORD -> name.endsWith("_SWORD");
                case AXE -> name.endsWith("_AXE");
                case SWORD_AXE -> name.endsWith("_SWORD") || name.endsWith("_AXE");
                case BOW -> mat == Material.BOW || mat == Material.CROSSBOW;
                case TRIDENT -> mat == Material.TRIDENT;
                case TOOL -> name.endsWith("_PICKAXE") || name.endsWith("_AXE") || name.endsWith("_SHOVEL") || name.endsWith("_HOE");
                case PICKAXE -> name.endsWith("_PICKAXE");
                case HOE -> name.endsWith("_HOE");
                case FISHING_ROD -> mat == Material.FISHING_ROD;
                case ARMOR -> name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
                case HELMET -> name.endsWith("_HELMET");
                case CHESTPLATE -> name.endsWith("_CHESTPLATE");
                case HELMET_CHESTPLATE -> name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE");
                case LEGGINGS -> name.endsWith("_LEGGINGS");
                case BOOTS -> name.endsWith("_BOOTS");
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

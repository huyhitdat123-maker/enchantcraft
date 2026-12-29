package com.enchantcraft.enchants;

import org.bukkit.Material;

import java.util.List;
import java.util.Locale;

public class CustomEnchant {

    public enum TargetType {
        ALL("Tất Cả Trang Bị & Vũ Khí"),
        ARMOR("Giáp (Mũ, Áo, Quần, Giày)"),
        HELMET("Mũ"),
        CHESTPLATE("Áo Giáp"),
        LEGGINGS("Quần Giáp"),
        BOOTS("Giày"),
        HELMET_CHESTPLATE("Mũ & Áo Giáp"),
        LEGGINGS_BOOTS("Quần & Giày"),
        SWORD("Kiếm"),
        AXE_MACE("Rìu & Chùy"),
        MACE("Chùy"),
        SWORD_AXE("Kiếm & Rìu"),
        SWORD_PICKAXE("Kiếm & Cúp"),
        WEAPON("Vũ Khí Cận Chiến (Kiếm, Rìu, Chùy, Đinh Ba)"),
        WEAPON_BOW("Vũ Khí & Cung"),
        WEAPON_TOOL("Vũ Khí & Công Cụ"),
        BOW("Cung"),
        TRIDENT("Đinh Ba"),
        FISHING_ROD("Cần Câu"),
        PICKAXE("Cúp"),
        PICKAXE_SHOVEL("Cúp & Xẻng"),
        HOE("Cuốc"),
        TOOL("Công Cụ (Cúp, Rìu, Xẻng, Cuốc)");

        private final String label;

        TargetType(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public static TargetType fromString(String raw) {
            if (raw == null || raw.isBlank()) return ALL;
            try {
                return TargetType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return ALL;
            }
        }

        public boolean matches(Material mat) {
            if (mat == null || mat.isAir()) return false;
            String n = mat.name();
            boolean isHelmet = n.endsWith("_HELMET") || mat == Material.TURTLE_HELMET || mat == Material.CARVED_PUMPKIN;
            boolean isChest = n.endsWith("_CHESTPLATE") || mat == Material.ELYTRA;
            boolean isLegs = n.endsWith("_LEGGINGS");
            boolean isBoots = n.endsWith("_BOOTS");
            boolean isArmor = isHelmet || isChest || isLegs || isBoots;

            boolean isSword = n.endsWith("_SWORD");
            boolean isAxe = n.endsWith("_AXE");
            boolean isMace = mat == Material.MACE;
            boolean isTrident = mat == Material.TRIDENT;
            boolean isBow = mat == Material.BOW || mat == Material.CROSSBOW;
            boolean isRod = mat == Material.FISHING_ROD;

            boolean isPickaxe = n.endsWith("_PICKAXE");
            boolean isShovel = n.endsWith("_SHOVEL");
            boolean isHoe = n.endsWith("_HOE");
            boolean isTool = isPickaxe || isAxe || isShovel || isHoe || mat == Material.SHEARS;
            boolean isWeapon = isSword || isAxe || isMace || isTrident;

            return switch (this) {
                case ALL -> isArmor || isWeapon || isBow || isRod || isTool || mat == Material.SHIELD;
                case ARMOR -> isArmor;
                case HELMET -> isHelmet;
                case CHESTPLATE -> isChest;
                case LEGGINGS -> isLegs;
                case BOOTS -> isBoots;
                case HELMET_CHESTPLATE -> isHelmet || isChest;
                case LEGGINGS_BOOTS -> isLegs || isBoots;
                case SWORD -> isSword;
                case AXE_MACE -> isAxe || isMace;
                case MACE -> isMace;
                case SWORD_AXE -> isSword || isAxe;
                case SWORD_PICKAXE -> isSword || isPickaxe;
                case WEAPON -> isWeapon;
                case WEAPON_BOW -> isWeapon || isBow;
                case WEAPON_TOOL -> isWeapon || isTool;
                case BOW -> isBow;
                case TRIDENT -> isTrident;
                case FISHING_ROD -> isRod;
                case PICKAXE -> isPickaxe;
                case PICKAXE_SHOVEL -> isPickaxe || isShovel;
                case HOE -> isHoe;
                case TOOL -> isTool;
            };
        }
    }

    private final String id;
    private final String displayName;
    private final TargetType targetType;
    private final String description;
    private final String trigger;
    private final double chance;
    private final int cooldown;
    private final int maxLevel;
    private final boolean activeSkill;
    private final List<String> actions;

    public CustomEnchant(String id,
                         String displayName,
                         String targetRaw,
                         String description,
                         String trigger,
                         double chance,
                         int cooldown,
                         int maxLevel,
                         boolean activeSkill,
                         List<String> actions) {
        this.id = id;
        this.displayName = displayName;
        this.targetType = TargetType.fromString(targetRaw);
        this.description = description;
        this.trigger = trigger;
        this.chance = Double.isFinite(chance) ? Math.max(0, Math.min(1, chance)) : 0;
        this.cooldown = Math.max(0, cooldown);
        this.maxLevel = Math.max(1, Math.min(10, maxLevel));
        this.activeSkill = activeSkill;
        this.actions = actions == null ? List.of() : List.copyOf(actions);
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public TargetType getTargetType() {
        return targetType;
    }

    public String getDescription() {
        return description;
    }

    public String getTrigger() {
        return trigger;
    }

    public double getChance() {
        return chance;
    }

    public int getCooldown() {
        return cooldown;
    }

    public int getMaxLevel() {
        return maxLevel;
    }

    public boolean isActiveSkill() {
        return activeSkill;
    }

    public List<String> getActions() {
        return actions;
    }
}

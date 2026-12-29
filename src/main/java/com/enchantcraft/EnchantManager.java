package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;

import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class EnchantManager extends RestoredEffects implements Listener {

    public final Expansion150 extra;
    private final Map<String, Map<UUID, Long>> externalClocks = new HashMap<>();
    private final Map<UUID, Long> skillProtection = new HashMap<>();

    private final EnchantCraftPlugin plugin;
    private final Map<String, CustomEnchant> enchants = new LinkedHashMap<>();
    private final Map<String, RandomTierConfig> randomTiers = new LinkedHashMap<>();
    private final Map<String, String> enchantToTierMap = new HashMap<>();
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, Integer> selectedRollCount = new HashMap<>();

    // Các ID đã được CombatAndToolEnchantListener xử lý chuyên biệt (tránh kích hoạt kép)
    private static final Set<String> LISTENER_INTERACT_IDS = Set.of(
            "boc_pha", "sau_nong", "hut_mau",
            "tu_long", "doan_lang", "tung_hoanh", "kiem_chi_cuc_tieu_thien"
    );

    private final Set<UUID> activeClouds = new HashSet<>();
    private final Set<UUID> noFallTemp = new HashSet<>();
    // veinMiningLock được quản lý bởi RestoredEffects.
    private final Set<UUID> damageRecursionGuard = new HashSet<>();

    // Định Thân Thuật
    private final Map<UUID, Long> immobilizedUntil = new HashMap<>();

    // Thái Cực (phản lại tất cả skill với 60% sát thương)
    private final Map<UUID, Long> thaiCucUntil = new HashMap<>();

    // Ảo Ảnh Trảm (tích 4 ấn đánh thường -> lướt chém 5 nhát bất tử)
    private final Map<UUID, Integer> aoAnhStacks = new HashMap<>();
    private final Map<UUID, Long> aoAnhExpire = new HashMap<>();
    private final Map<UUID, Long> aoAnhInvulnUntil = new HashMap<>();

    // Bạch Long Mã
    private final Map<UUID, UUID> activeHorses = new HashMap<>();

    // Thức Thần (Ma Hư La Già - Warden Hộ Vệ vô hạn tới khi giết mục tiêu)
    private final Map<UUID, WardenGuardData> wardenGuards = new HashMap<>();

    // Sinh Tử (Kết giới đường kính 40 block nhốt vĩnh viễn tới khi 1 người chết)
    private final List<LifeDeathArena> activeArenas = new ArrayList<>();

    // Hét Giá (lưu công thức giao dịch gốc của dân làng)
    private final Map<UUID, List<MerchantRecipe>> originalMerchantRecipes = new HashMap<>();

    // Trạng thái 18 phù phép Đợt 2 (126/126 hoạt động đầy đủ)
    private final Map<UUID, Long> silenceUntil = new HashMap<>();
    private final List<SilenceZone> activeSilenceZones = new ArrayList<>();
    private final List<SonicSphere> activeSonicSpheres = new ArrayList<>();
    private final List<SwampTrapZone> activeSwampTraps = new ArrayList<>();
    private final Map<UUID, PrisonTrap> activePrisons = new HashMap<>();
    private final Map<UUID, Long> medusaAuraUntil = new HashMap<>();
    private final Map<UUID, Long> petrifiedUntil = new HashMap<>();
    private final Map<UUID, Integer> longNoStacks = new HashMap<>();
    private final Map<UUID, Long> longNoExpire = new HashMap<>();
    private final Map<UUID, BloodDebtData> bloodDebts = new HashMap<>();
    private final Map<UUID, PendingChainHit> pendingChainHits = new HashMap<>();
    private final List<MeteorChainLink> activeMeteorChains = new ArrayList<>();
    private final Map<UUID, MirrorCloneData> activeMirrorClones = new HashMap<>();
    private final Map<UUID, CopiedSkillData> copiedSkills = new HashMap<>();
    private final Map<UUID, TimeAnchorData> timeAnchors = new HashMap<>();
    private final Set<UUID> spiritWolves = new HashSet<>();
    private final Map<UUID, UUID> parasiteHosts = new HashMap<>();
    private final Set<UUID> gravityFlipActive = new HashSet<>();

    // === V2.0.1+: Xác nhận đổi sách kỹ năng (1 trang bị = 1 kỹ năng) ===
    private final Map<String, Long> pendingSkillReplace = new ConcurrentHashMap<>();

    private final NamespacedKey sniperArrowKey;
    private final NamespacedKey sniperOriginKey;
    private final NamespacedKey tsarArrowKey;
    private final NamespacedKey mirrorCloneKey;
    private final NamespacedKey spiritWolfKey;

    private final NamespacedKey bookDataKey;
    private final NamespacedKey itemEnchantsKey;
    private final NamespacedKey skillProjectileKey;
    private final NamespacedKey arrowEnchantsKey;
    private final NamespacedKey gaiaHealthKey;
    private final NamespacedKey cuuNguHealthKey;
    private final NamespacedKey atomicTntKey;
    private final NamespacedKey bachLongMaKey;
    private final NamespacedKey thucThanOwnerKey;
    private final NamespacedKey thucThanTargetKey;

    private static final int MAX_CUSTOM_ENCHANTS = 6;
    private static final String TITLE_GACHA = "§8§lKHO BÁU PHÙ PHÉP";

    public record SalvageReward(int levels, List<ItemStack> items) {}

    private static class WardenGuardData {
        final UUID ownerUuid;
        UUID targetUuid;
        final Map<String, Integer> adaptHits = new HashMap<>();

        WardenGuardData(UUID ownerUuid, UUID targetUuid) {
            this.ownerUuid = ownerUuid;
            this.targetUuid = targetUuid;
        }
    }

    private static class LifeDeathArena {
        final UUID casterUuid;
        final UUID targetUuid;
        final Location center;
        final double radius;

        LifeDeathArena(UUID casterUuid, UUID targetUuid, Location center, double radius) {
            this.casterUuid = casterUuid;
            this.targetUuid = targetUuid;
            this.center = center;
            this.radius = radius;
        }

        boolean involves(UUID uid) {
            return casterUuid.equals(uid) || targetUuid.equals(uid);
        }
    }

    private static class RandomTierConfig {
        String id;
        String displayName;
        Material icon;
        int slot;
        int costLevels;
        int salvageLevels;
        List<ItemStack> salvageItems;
        boolean broadcast;
        List<String> lore;
        List<String> pool;
    }

    private static class SilenceZone {
        final Location center;
        final double radius;
        final long expireAt;
        SilenceZone(Location center, double radius, long expireAt) {
            this.center = center;
            this.radius = radius;
            this.expireAt = expireAt;
        }
    }

    private static class SonicSphere {
        final UUID casterUuid;
        final Location center;
        final double radius;
        final long expireAt;
        final int level;
        SonicSphere(UUID casterUuid, Location center, double radius, long expireAt, int level) {
            this.casterUuid = casterUuid;
            this.center = center;
            this.radius = radius;
            this.expireAt = expireAt;
            this.level = level;
        }
    }

    private static class SwampTrapZone {
        final UUID casterUuid;
        final Location center;
        final long expireAt;
        final List<Location> changedBlocks;
        SwampTrapZone(UUID casterUuid, Location center, long expireAt, List<Location> changedBlocks) {
            this.casterUuid = casterUuid;
            this.center = center;
            this.expireAt = expireAt;
            this.changedBlocks = changedBlocks;
        }
    }

    private static class PrisonTrap {
        final Location center;
        final double radius;
        final long expireAt;
        PrisonTrap(Location center, double radius, long expireAt) {
            this.center = center;
            this.radius = radius;
            this.expireAt = expireAt;
        }
    }

    private static class BloodDebtData {
        final UUID casterUuid;
        double accumulated;
        final Location startLoc;
        final long expireAt;
        BloodDebtData(UUID casterUuid, double initial, Location startLoc, long expireAt) {
            this.casterUuid = casterUuid;
            this.accumulated = initial;
            this.startLoc = startLoc;
            this.expireAt = expireAt;
        }
    }

    private static class PendingChainHit {
        final UUID firstTargetUuid;
        final long expireAt;
        PendingChainHit(UUID firstTargetUuid, long expireAt) {
            this.firstTargetUuid = firstTargetUuid;
            this.expireAt = expireAt;
        }
    }

    private static class MeteorChainLink {
        final UUID a;
        final UUID b;
        final long expireAt;
        MeteorChainLink(UUID a, UUID b, long expireAt) {
            this.a = a;
            this.b = b;
            this.expireAt = expireAt;
        }
        boolean involves(UUID u) {
            return a.equals(u) || b.equals(u);
        }
        UUID other(UUID u) {
            return a.equals(u) ? b : a;
        }
    }

    private static class MirrorCloneData {
        final UUID ownerUuid;
        final long expireAt;
        MirrorCloneData(UUID ownerUuid, long expireAt) {
            this.ownerUuid = ownerUuid;
            this.expireAt = expireAt;
        }
    }

    private static class CopiedSkillData {
        final String enchantId;
        final int level;
        final long expireAt;
        CopiedSkillData(String enchantId, int level, long expireAt) {
            this.enchantId = enchantId;
            this.level = level;
            this.expireAt = expireAt;
        }
    }

    private static class TimeAnchorData {
        final Location loc;
        final double health;
        final long expireAt;
        TimeAnchorData(Location loc, double health, long expireAt) {
            this.loc = loc;
            this.health = health;
            this.expireAt = expireAt;
        }
    }

    public EnchantManager(EnchantCraftPlugin plugin) {
        super(plugin);
        this.plugin = plugin;
        this.extra = new Expansion150(plugin, this);
        this.bookDataKey = new NamespacedKey(plugin, "ec_book_data");
        this.itemEnchantsKey = new NamespacedKey(plugin, "ec_item_enchants");
        this.skillProjectileKey = new NamespacedKey(plugin, "ec_skill_proj");
        this.arrowEnchantsKey = new NamespacedKey(plugin, "ec_arrow_enchants");
        this.gaiaHealthKey = new NamespacedKey(plugin, "gaia_max_health");
        this.cuuNguHealthKey = new NamespacedKey(plugin, "cuu_ngu_max_health");
        this.atomicTntKey = new NamespacedKey(plugin, "atomic_dance_owner");
        this.bachLongMaKey = new NamespacedKey(plugin, "bach_long_ma_owner");
        this.thucThanOwnerKey = new NamespacedKey(plugin, "thuc_than_owner");
        this.thucThanTargetKey = new NamespacedKey(plugin, "thuc_than_target");
        this.sniperArrowKey = new NamespacedKey(plugin, "ec_sniper_lvl");
        this.sniperOriginKey = new NamespacedKey(plugin, "ec_sniper_origin");
        this.tsarArrowKey = new NamespacedKey(plugin, "ec_tsar_arrow");
        this.mirrorCloneKey = new NamespacedKey(plugin, "ec_mirror_clone");
        this.spiritWolfKey = new NamespacedKey(plugin, "ec_spirit_wolf");
    }

    public void loadEnchants() {
        // Chỉ xóa danh mục đang chạy sau khi xác thực thành công.

        File file = new File(plugin.getDataFolder(), "enchants.yml");
        if (!file.exists()) {
            plugin.getLogger().warning("Khong tim thay enchants.yml trong thu muc plugin!");
            return;
        }
        YamlConfiguration cfg = Catalog150.read(file);
        Catalog150.validate(cfg);
        enchants.clear();
        randomTiers.clear();
        enchantToTierMap.clear();

        ConfigurationSection enchSec = cfg.getConfigurationSection("enchants");
        if (enchSec != null) {
            for (String key : enchSec.getKeys(false)) {
                ConfigurationSection s = enchSec.getConfigurationSection(key);
                if (s == null) continue;
                enchants.put(key.toLowerCase(Locale.ROOT), new CustomEnchant(
                        key.toLowerCase(Locale.ROOT),
                        s.getString("display_name", key),
                        s.getString("target", "ALL"),
                        s.getString("description", ""),
                        s.getString("trigger", "PASSIVE"),
                        s.getDouble("chance", 1.0),
                        s.getInt("cooldown", 0),
                        s.getInt("max_level", 1),
                        s.getBoolean("active_skill", false),
                        s.getStringList("actions")
                ));
            }
        }

        ConfigurationSection tierSec = cfg.getConfigurationSection("random_tiers");
        if (tierSec != null) {
            for (String key : tierSec.getKeys(false)) {
                ConfigurationSection s = tierSec.getConfigurationSection(key);
                if (s == null) continue;
                RandomTierConfig tier = new RandomTierConfig();
                tier.id = key.toLowerCase(Locale.ROOT);
                tier.displayName = s.getString("display_name", key);
                tier.icon = Material.matchMaterial(s.getString("icon", "BOOK"));
                if (tier.icon == null) tier.icon = Material.BOOK;
                tier.slot = s.getInt("slot", 0);
                tier.costLevels = s.getInt("cost_levels", 30);
                tier.salvageLevels = s.getInt("salvage_levels", 10);
                tier.salvageItems = parseSalvageItems(s.getStringList("salvage_items"));
                tier.broadcast = s.getBoolean("broadcast", false);
                tier.lore = s.getStringList("lore");
                tier.pool = s.getStringList("pool");
                randomTiers.put(tier.id, tier);

                if (!tier.id.equals("bi_an")) {
                    for (String poolEntry : tier.pool) {
                        if (!poolEntry.startsWith("TIER:")) {
                            enchantToTierMap.put(poolEntry.toLowerCase(Locale.ROOT), tier.id);
                        }
                    }
                }
            }
        }
        plugin.getLogger().info("Da tai " + enchants.size() + " phu phep va " + randomTiers.size() + " goi quay sach!");
    }

    private List<ItemStack> parseSalvageItems(List<String> rawList) {
        List<ItemStack> list = new ArrayList<>();
        for (String line : rawList) {
            String[] parts = line.split(":");
            Material mat = Material.matchMaterial(parts[0].trim());
            int amt = parts.length > 1 ? parseInt(parts[1].trim(), 1) : 1;
            if (mat != null && amt > 0) {
                list.add(new ItemStack(mat, amt));
            }
        }
        return list;
    }

    public SalvageReward getSalvageRewardForEnchant(String enchantId) {
        String tierId = enchantToTierMap.getOrDefault(enchantId.toLowerCase(Locale.ROOT), "thuong");
        RandomTierConfig tier = randomTiers.get(tierId);
        if (tier == null) {
            return new SalvageReward(5, List.of());
        }
        List<ItemStack> cloned = new ArrayList<>();
        for (ItemStack it : tier.salvageItems) {
            cloned.add(it.clone());
        }
        return new SalvageReward(tier.salvageLevels, cloned);
    }

    public CustomEnchant getEnchant(String id) {
        if (id == null) return null;
        return enchants.get(id.toLowerCase(Locale.ROOT));
    }

    public Collection<CustomEnchant> getAllEnchants() {
        return Collections.unmodifiableCollection(enchants.values());
    }

    public boolean isForbiddenEnchant(String id) {
        if (id == null) return false;
        return plugin.getForbiddenManager().isForbidden(id.toLowerCase(Locale.ROOT));
    }

    public boolean isSilenced(UUID uuid) {
        long now = System.currentTimeMillis();
        if (now < silenceUntil.getOrDefault(uuid, 0L)) return true;
        Player p = Bukkit.getPlayer(uuid);
        if (p == null || !p.isOnline()) return false;
        Location loc = p.getLocation();
        for (SilenceZone z : activeSilenceZones) {
            if (now <= z.expireAt && loc.getWorld().equals(z.center.getWorld())
                    && loc.distanceSquared(z.center) <= z.radius * z.radius) {
                return true;
            }
        }
        return false;
    }

    public String getForbiddenKeyOnItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();

        if (pdc.has(bookDataKey, PersistentDataType.STRING)) {
            String raw = pdc.get(bookDataKey, PersistentDataType.STRING);
            if (raw != null && raw.contains(":")) {
                String id = raw.split(":")[0];
                if (isForbiddenEnchant(id)) return id;
            }
        }

        for (String id : getItemEnchants(item).keySet()) {
            if (isForbiddenEnchant(id)) return id;
        }
        return null;
    }

    public String[] getBookData(ItemStack book) {
        if (book == null || book.getType() != Material.ENCHANTED_BOOK || !book.hasItemMeta()) return null;
        String raw = book.getItemMeta().getPersistentDataContainer().get(bookDataKey, PersistentDataType.STRING);
        if (raw == null || !raw.contains(":")) return null;
        String[] tokens = raw.split(":");
        if (tokens.length != 2 || getEnchant(tokens[0]) == null) return null;
        if (!plugin.getForbiddenManager().isCurrent(book, tokens[0])) return null;
        return tokens;
    }

    public boolean isInLifeDeathArena(UUID playerUuid) {
        for (LifeDeathArena arena : activeArenas) {
            if (arena.involves(playerUuid)) return true;
        }
        return false;
    }

    public void cleanupOnDisable() {
        extra.cleanup();
        hits.clear();
        cooldowns.clear();
        externalClocks.clear();
        skillProtection.clear();
        for (UUID uuid : new HashSet<>(activeClouds)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline() && p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) {
                p.setAllowFlight(false);
                p.setFlying(false);
            }
        }
        activeClouds.clear();

        for (UUID horseUid : activeHorses.values()) {
            Entity e = Bukkit.getEntity(horseUid);
            if (e != null) e.remove();
        }
        activeHorses.clear();

        for (UUID wardenUid : wardenGuards.keySet()) {
            Entity e = Bukkit.getEntity(wardenUid);
            if (e != null) e.remove();
        }
        wardenGuards.clear();
        activeArenas.clear();

        for (SwampTrapZone z : activeSwampTraps) {
            restoreSwampVisuals(z);
        }
        activeSwampTraps.clear();
        activeSilenceZones.clear();
        activeSonicSpheres.clear();
        activePrisons.clear();
        medusaAuraUntil.clear();
        petrifiedUntil.clear();
        longNoStacks.clear();
        longNoExpire.clear();
        bloodDebts.clear();
        pendingChainHits.clear();
        activeMeteorChains.clear();
        copiedSkills.clear();
        timeAnchors.clear();
        silenceUntil.clear();
        parasiteHosts.clear();
        gravityFlipActive.clear();
        pendingSkillReplace.clear();

        for (UUID cloneUid : activeMirrorClones.keySet()) {
            Entity e = Bukkit.getEntity(cloneUid);
            if (e != null) e.remove();
        }
        activeMirrorClones.clear();

        for (UUID wolfUid : spiritWolves) {
            Entity e = Bukkit.getEntity(wolfUid);
            if (e != null) e.remove();
        }
        spiritWolves.clear();

        for (Player p : Bukkit.getOnlinePlayers()) {
            AttributeInstance gaiaAttr = p.getAttribute(Attribute.MAX_HEALTH);
            if (gaiaAttr != null) {
                gaiaAttr.removeModifier(gaiaHealthKey);
                gaiaAttr.removeModifier(cuuNguHealthKey);
            }
        }
    }

    // =========================================================================
    // TẠO SÁCH & ĐỌC/GHI PHÙ PHÉP TRÊN VẬT PHẨM
    // =========================================================================

    public ItemStack createEnchantBook(String id, int level) {
        CustomEnchant ce = getEnchant(id);
        if (ce == null) return null;
        int safeLevel = Math.min(ce.getMaxLevel(), Math.max(1, level));

        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta != null) {
            boolean forbidden = isForbiddenEnchant(ce.getId());
            String prefixColor = forbidden ? "§4§l" : "§d§l";
            meta.setDisplayName(prefixColor + "Sách Phù Phép: " + ce.getDisplayName() + " " + toRoman(safeLevel));
            List<String> lore = new ArrayList<>();
            lore.add("§7Loại trang bị: §e" + ce.getTargetType().getLabel());
            lore.add("§7Cấp độ: §b" + safeLevel + "§7/§b" + ce.getMaxLevel());
            lore.add("§7Công dụng: §f" + ce.getDescription());
            lore.add("");
            if (forbidden) {
                lore.add("§4✦ TUYỆT HỌC CẤM KỴ ĐỘC BẢN TOÀN SERVER ✦");
                lore.add("§a• Tỉ lệ ép thành công: 100% (Không bao giờ nổ)");
            } else {
                lore.add("§e▶ Cầm sách và Chuột Phải vào trang bị trong túi đồ");
                lore.add("§8Tỉ lệ: 50% Thành công | 30% Mất sách | 20% Nổ đồ");
            }
            meta.setLore(lore);

            if (meta instanceof EnchantmentStorageMeta storageMeta) {
                storageMeta.addStoredEnchant(Enchantment.UNBREAKING, 1, true);
            }
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            meta.getPersistentDataContainer().set(bookDataKey, PersistentDataType.STRING, ce.getId() + ":" + safeLevel);
            if (forbidden) plugin.getForbiddenManager().stamp(meta, ce.getId());
            book.setItemMeta(meta);
        }
        return book;
    }

    /**
     * Gắn trực tiếp phù phép EC vào trang bị (dùng cho Combo Đề Xuất /ce).
     * Trả về true nếu tồn tại trong enchants.yml và đã gắn thành công.
     */
    public boolean applyEnchant(ItemStack item, String id, int level) {
        if (item == null || item.getType().isAir() || id == null) return false;
        CustomEnchant ce = getEnchant(id);
        if (ce == null) return false;
        int safeLevel = Math.min(ce.getMaxLevel(), Math.max(1, level));
        Map<String, Integer> map = getItemEnchants(item);
        map.put(ce.getId(), safeLevel);
        if (!validSet(item.getType(), map)) return false;
        saveItemEnchants(item, map);
        return true;
    }

    public Map<String, Integer> getItemEnchants(ItemStack item) {
        Map<String, Integer> map = new LinkedHashMap<>();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return map;
        String raw = item.getItemMeta().getPersistentDataContainer().get(itemEnchantsKey, PersistentDataType.STRING);
        if (raw == null || raw.isEmpty()) return map;
        for (String pair : raw.split(";")) {
            String[] parts = pair.split(":");
            if (parts.length == 2) {
                String id = parts[0].trim().toLowerCase(Locale.ROOT);
                if (!plugin.getForbiddenManager().isCurrent(item, id)) continue;
                CustomEnchant c = getEnchant(id);
                int lv = parseInt(parts[1].trim(), 1);
                if (c != null && lv > 0) map.put(id, Math.min(lv, c.getMaxLevel()));
            }
        }
        return map;
    }

    public int countCustomEnchants(ItemStack item) {
        return getItemEnchants(item).size();
    }

    public int getEnchantLevel(ItemStack item, String id) {
        if (id == null) return 0;
        return getItemEnchants(item).getOrDefault(id.toLowerCase(Locale.ROOT), 0);
    }

    public boolean hasArmorEnchant(Player player, String id) {
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (getEnchantLevel(armor, id) > 0) return true;
        }
        return false;
    }

    private void saveItemEnchants(ItemStack item, Map<String, Integer> map) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        List<String> serialized = new ArrayList<>();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            serialized.add(e.getKey() + ":" + e.getValue());
        }
        if (serialized.isEmpty()) {
            meta.getPersistentDataContainer().remove(itemEnchantsKey);
        } else {
            meta.getPersistentDataContainer().set(itemEnchantsKey, PersistentDataType.STRING, String.join(";", serialized));
        }

        List<String> lore = meta.hasLore() && meta.getLore() != null ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.removeIf(line -> line.startsWith("§7[EC] ") || line.startsWith("§4[Cấm Kỵ] "));

        for (Map.Entry<String, Integer> e : map.entrySet()) {
            CustomEnchant ce = getEnchant(e.getKey());
            if (ce != null) {
                if (isForbiddenEnchant(ce.getId())) {
                    plugin.getForbiddenManager().stamp(meta, ce.getId());
                    lore.add("§4[Cấm Kỵ] §c§l" + ce.getDisplayName() + " " + toRoman(e.getValue()));
                } else {
                    lore.add("§7[EC] §d" + ce.getDisplayName() + " " + toRoman(e.getValue()));
                }
            }
        }
        meta.setLore(lore);

        if (meta.getEnchants().isEmpty()) meta.setEnchantmentGlintOverride(map.isEmpty() ? null : Boolean.TRUE);

        if (map.containsKey("kiem_than")) {
            meta.setUnbreakable(true);
        } else if (meta.isUnbreakable() && !map.isEmpty()) {
            meta.setUnbreakable(false);
        }

        item.setItemMeta(meta);
    }

    public void removeEnchant(ItemStack item, String id) {
        Map<String, Integer> map = getItemEnchants(item);
        map.remove(id.toLowerCase(Locale.ROOT));
        saveItemEnchants(item, map);
        if (id.equalsIgnoreCase("kiem_than") && item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            meta.setUnbreakable(false);
            item.setItemMeta(meta);
        }
    }

    public void clearAllCustomEnchants(ItemStack item) {
        saveItemEnchants(item, new LinkedHashMap<>());
        if (item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            meta.setUnbreakable(false);
            item.setItemMeta(meta);
        }
    }

    // =========================================================================
    // ÉP SÁCH TRỰC TIẾP TRONG TÚI ĐỒ (KÉO THẢ CHUỘT PHẢI)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onApplyBookInInventory(InventoryClickEvent event) {
        if (event.getClick() != ClickType.RIGHT || !(event.getClickedInventory() instanceof PlayerInventory)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack cursor = event.getCursor();
        ItemStack target = event.getCurrentItem();

        if (cursor == null || cursor.getType() != Material.ENCHANTED_BOOK || !cursor.hasItemMeta()) return;
        if (target == null || target.getType().isAir() || target.getType() == Material.ENCHANTED_BOOK) return;

        String rawData = cursor.getItemMeta().getPersistentDataContainer().get(bookDataKey, PersistentDataType.STRING);
        if (rawData == null || !rawData.contains(":")) return;

        String[] split = getBookData(cursor);
        if (split == null) { event.setCancelled(true); player.sendMessage("§cSách không còn hợp lệ!"); return; }
        String id = split[0];
        int bookLevel = Math.min(getEnchant(id).getMaxLevel(), Math.max(1, parseInt(split[1], 1)));
        CustomEnchant ce = getEnchant(id);
        if (ce == null) return;

        event.setCancelled(true);

        boolean forbidden = isForbiddenEnchant(id);
        if (forbidden && (!plugin.getForbiddenManager().canHoldForbidden(player, id) || !player.getUniqueId().equals(plugin.getForbiddenManager().getOwner(id)))) {
            player.sendMessage("§4§l[Cấm Kỵ] §cBạn không đủ tư cách hoặc đang sở hữu một tuyệt học Cấm Kỵ khác!");
            return;
        }

        if (!ce.getTargetType().matches(target.getType())) {
            player.sendMessage("§cSách §e" + ce.getDisplayName() + " §cchỉ ép được lên: §f" + ce.getTargetType().getLabel() + "§c!");
            return;
        }

        Map<String, Integer> current = getItemEnchants(target);
        // 1 trang bị chỉ được mang 1 sách kỹ năng — nếu ép đè sẽ hỏi xác nhận
        boolean incomingIsSkill = isSkillEnchant(ce);
        if (incomingIsSkill && !current.containsKey(id)) {
            String existingSkillId = findExistingSkillId(current, id);
            if (existingSkillId != null) {
                if (isForbiddenEnchant(existingSkillId)) { player.sendMessage("§cHãy gỡ Cấm Kỵ trước khi thay kỹ năng!"); return; }
                String key = player.getUniqueId() + ":" + id + ":" + event.getSlot() + ":" + target.hashCode() + ":" + existingSkillId;
                long nowMs = System.currentTimeMillis();
                Long confirmUntil = pendingSkillReplace.get(key);
                if (confirmUntil == null || nowMs > confirmUntil) {
                    pendingSkillReplace.put(key, nowMs + 15_000L);
                    CustomEnchant oldCe = getEnchant(existingSkillId);
                    String oldName = (oldCe != null) ? oldCe.getDisplayName() : existingSkillId;
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 0.8f);
                    player.sendMessage("§e⚠ Trang bị đã có kỹ năng §d" + oldName + "§e! §fBạn có muốn đổi sang §b" + ce.getDisplayName() + "§f không?");
                    player.sendMessage("§7(Nhấp ép lại sách này lên trang bị trong vòng §a15 giây§7 để xác nhận đổi!)");
                    return;
                }
                pendingSkillReplace.remove(key);
                current.remove(existingSkillId);
            }
        }
        if (!current.containsKey(id) && current.size() >= MAX_CUSTOM_ENCHANTS) {
            player.sendMessage("§cTrang bị đã đạt giới hạn tối đa §e" + MAX_CUSTOM_ENCHANTS + " phù phép EnchantCraft§c!");
            return;
        }

        Map<String, Integer> proposed = new LinkedHashMap<>(current);
        proposed.put(id, bookLevel);
        if (!validSet(target.getType(), proposed)) { player.sendMessage("§cTrang bị không hợp lệ hoặc vượt giới hạn kỹ năng!"); return; }
        int oldLevel = current.getOrDefault(id, 0);
        if (oldLevel >= ce.getMaxLevel()) {
            player.sendMessage("§cPhù phép §e" + ce.getDisplayName() + " §ctrên trang bị đã đạt cấp tối đa!");
            return;
        }

        if (cursor.getAmount() > 1) {
            cursor.setAmount(cursor.getAmount() - 1);
        } else {
            event.getView().setCursor(null);
        }

        if (player.isOp() || forbidden) {
            int newLevel = (oldLevel == bookLevel && oldLevel < ce.getMaxLevel())
                    ? oldLevel + 1
                    : Math.max(oldLevel, bookLevel);
            current.put(id, newLevel);
            saveItemEnchants(target, current);
            if (forbidden) {
                plugin.getForbiddenManager().claimForbidden(player, id);
            }
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0f, 1.2f);
            player.sendMessage("§a§l✔ ÉP SÁCH THÀNH CÔNG! §fĐã khắc §d" + ce.getDisplayName() + " " + toRoman(newLevel) + " §flên trang bị!");
            return;
        }

        double roll = ThreadLocalRandom.current().nextDouble();
        if (roll < 0.50) {
            int newLevel = (oldLevel == bookLevel && oldLevel < ce.getMaxLevel())
                    ? oldLevel + 1
                    : Math.max(oldLevel, bookLevel);
            current.put(id, newLevel);
            saveItemEnchants(target, current);
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0f, 1.2f);
            player.sendMessage("§a§l✔ ÉP SÁCH THÀNH CÔNG! §fĐã khắc §d" + ce.getDisplayName() + " " + toRoman(newLevel) + " §flên trang bị!");
        } else if (roll < 0.80 || getForbiddenKeyOnItem(target) != null) {
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 0.9f);
            player.sendMessage("§e§l✖ ÉP SÁCH THẤT BẠI! §7Cuốn sách đã tan biến nhưng trang bị vẫn an toàn.");
        } else {
            event.setCurrentItem(null);
            player.getWorld().spawnParticle(Particle.EXPLOSION, player.getLocation().add(0, 1, 0), 3);
            player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f);
            player.sendMessage("§c§l💥 QUÁ TẢI NĂNG LƯỢNG! §cTrang bị và sách đều đã nổ tung thành tro bụi!");
        }
    }

    // =========================================================================
    // KHO BÁU QUAY SÁCH NGẪU NHIÊN (HỖ TRỢ CHỌN X1 / X3 / X5 / X10 KHÔNG CẦN SHIFT)
    // =========================================================================

    public void openRandomGui(Player player) {
        int rollCount = selectedRollCount.getOrDefault(player.getUniqueId(), 1);
        Inventory inv = Bukkit.createInventory(null, 36, TITLE_GACHA);

        for (RandomTierConfig tier : randomTiers.values()) {
            ItemStack item = new ItemStack(tier.icon);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                int totalCost = tier.costLevels * rollCount;
                meta.setDisplayName(colorize(tier.displayName + " &8(&ex" + rollCount + "&8)"));
                List<String> lore = new ArrayList<>();
                lore.add("§7Chế độ quay đang chọn: §e§lx" + rollCount + " lần");
                lore.add("§7Tổng chi phí: §a" + totalCost + " cấp độ XP §8(" + tier.costLevels + " x " + rollCount + ")");
                lore.add("");
                for (String line : tier.lore) {
                    lore.add(colorize(line));
                }
                lore.add("");
                lore.add("§e▶ Bấm để quay ngay " + rollCount + " cuốn sách!");
                meta.setLore(lore);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
                item.setItemMeta(meta);
            }
            if (tier.slot >= 0 && tier.slot < 27) {
                inv.setItem(tier.slot, item);
            }
        }

        int[] modes = {1, 3, 5, 10};
        int[] modeSlots = {28, 30, 32, 34};
        for (int i = 0; i < modes.length; i++) {
            int m = modes[i];
            boolean selected = (rollCount == m);
            ItemStack btn = new ItemStack(selected ? Material.NETHER_STAR : Material.PAPER);
            ItemMeta bMeta = btn.getItemMeta();
            if (bMeta != null) {
                bMeta.setDisplayName(selected
                        ? "§a§l✔ ĐANG CHỌN: QUAY x" + m + " LẦN"
                        : "§e§lChọn Chế Độ: Quay x" + m + " Lần");
                bMeta.setLore(List.of(
                        "§7Bấm vào ô này để đặt số lần",
                        "§7quay ngẫu nhiên thành §e" + m + " cuốn §7mỗi lượt",
                        "§8(Không cần giữ phím Shift)"
                ));
                if (selected) {
                    bMeta.addEnchant(Enchantment.UNBREAKING, 1, true);
                    bMeta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                }
                btn.setItemMeta(bMeta);
            }
            inv.setItem(modeSlots[i], btn);
        }

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bMeta = back.getItemMeta();
        if (bMeta != null) {
            bMeta.setDisplayName("§7« Quay lại Menu /ce");
            back.setItemMeta(bMeta);
        }
        inv.setItem(31, back);

        player.openInventory(inv);
    }

    @EventHandler
    public void onGachaClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals(TITLE_GACHA)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 36) return;

        if (slot == 31) {
            plugin.getCentralGuiManager().openMainHub(player);
            return;
        }

        if (slot == 28 || slot == 30 || slot == 32 || slot == 34) {
            int newMode = switch (slot) {
                case 30 -> 3;
                case 32 -> 5;
                case 34 -> 10;
                default -> 1;
            };
            selectedRollCount.put(player.getUniqueId(), newMode);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
            openRandomGui(player);
            return;
        }

        RandomTierConfig clickedTier = null;
        for (RandomTierConfig tier : randomTiers.values()) {
            if (tier.slot == slot) {
                clickedTier = tier;
                break;
            }
        }
        if (clickedTier == null) return;

        int rollCount = selectedRollCount.getOrDefault(player.getUniqueId(), 1);
        if (clickedTier.id.equals("cam_ky")) {
            if (plugin.getForbiddenManager().getPlayerForbidden(player.getUniqueId()) != null) { player.sendMessage("§cBạn đã sở hữu một Cấm Kỵ."); return; }
            if (player.getInventory().firstEmpty() < 0) { player.sendMessage("§cHãy để trống một ô túi đồ."); return; }
            rollCount = 1;
        }
        int totalCost = clickedTier.costLevels * rollCount;

        if (player.getLevel() < totalCost) {
            player.sendMessage("§cBạn cần tối thiểu §e" + totalCost + " cấp độ XP §cđể quay §ex" + rollCount + " lần §cgói này!");
            return;
        }

        List<String> wonNames = new ArrayList<>();
        int actualRolls = 0;

        for (int r = 0; r < rollCount; r++) {
            String rolledId = rollEnchantFromTier(clickedTier);
            if (rolledId == null) {
                if (r == 0) {
                    player.sendMessage("§cTất cả tuyệt học Cấm Kỵ trong gói này đều đã có chủ nhân sở hữu!");
                    return;
                }
                break;
            }

            CustomEnchant ce = getEnchant(rolledId);
            if (ce == null) continue;

            int randomLevel = ThreadLocalRandom.current().nextInt(1, ce.getMaxLevel() + 1);
            ItemStack book = createEnchantBook(rolledId, randomLevel);
            if (book == null) continue;

            if (isForbiddenEnchant(rolledId) && !plugin.getForbiddenManager().tryIssue(player, rolledId)) break;
            actualRolls++;

            HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(book);
            for (ItemStack left : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), left);
            }

            wonNames.add("§d" + ce.getDisplayName() + " " + toRoman(randomLevel));

            if (clickedTier.broadcast) {
                Bukkit.broadcast(Component.text("✦ ", NamedTextColor.GOLD)
                        .append(Component.text(player.getName(), NamedTextColor.YELLOW, TextDecoration.BOLD))
                        .append(Component.text(" vừa quay trúng sách ", NamedTextColor.GRAY))
                        .append(Component.text(ce.getDisplayName() + " " + toRoman(randomLevel), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                        .append(Component.text("!", NamedTextColor.GRAY)));
            }
        }

        if (actualRolls <= 0) return;

        int finalCost = clickedTier.costLevels * actualRolls;
        player.setLevel(player.getLevel() - finalCost);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.25f);
        player.sendMessage("§a§l[Kho Báu] §fQuay §ex" + actualRolls + " §flần (tốn §e" + finalCost + " cấp XP§f) nhận được:");
        player.sendMessage("§7➤ " + String.join("§7, ", wonNames));
    }

    private String rollEnchantFromTier(RandomTierConfig tier) {
        if (tier.pool.isEmpty()) return null;

        if (tier.pool.get(0).startsWith("TIER:")) {
            int totalWeight = 0;
            List<String> tierKeys = new ArrayList<>();
            List<Integer> weights = new ArrayList<>();

            for (String entry : tier.pool) {
                String[] parts = entry.split(":");
                if (parts.length == 3) {
                    tierKeys.add(parts[1].toLowerCase(Locale.ROOT));
                    int w = parseInt(parts[2], 1);
                    weights.add(w);
                    totalWeight += w;
                }
            }
            if (totalWeight <= 0) return null;

            int rand = ThreadLocalRandom.current().nextInt(totalWeight);
            int acc = 0;
            for (int i = 0; i < tierKeys.size(); i++) {
                acc += weights.get(i);
                if (rand < acc) {
                    RandomTierConfig sub = randomTiers.get(tierKeys.get(i));
                    return sub != null ? rollEnchantFromTier(sub) : null;
                }
            }
            return null;
        }

        List<String> validPool = new ArrayList<>();
        for (String id : tier.pool) {
            if (isForbiddenEnchant(id) && plugin.getForbiddenManager().isAlreadyClaimed(id)) {
                continue;
            }
            if (enchants.containsKey(id.toLowerCase(Locale.ROOT))) {
                validPool.add(id.toLowerCase(Locale.ROOT));
            }
        }
        if (validPool.isEmpty()) return null;
        return validPool.get(ThreadLocalRandom.current().nextInt(validPool.size()));
    }

    // =========================================================================
    // KÍCH HOẠT BỊ ĐỘNG MỖI GIÂY & KẾT GIỚI SINH TỬ / THỨC THẦN
    // =========================================================================

    public void tickPassives() {
        plugin.getForbiddenManager().tickForbiddenStates();

        activeHorses.entrySet().removeIf(e -> {
            Entity ent = Bukkit.getEntity(e.getValue());
            return ent == null || !ent.isValid() || ent.isDead();
        });

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();

            ItemStack mainHand = player.getInventory().getItemInMainHand();
            int gaiaMaxBonus = 0;
            int cuuNguMaxBonus = 0;

            List<ItemStack> equipped = new ArrayList<>();
            equipped.add(mainHand);
            equipped.addAll(Arrays.asList(player.getInventory().getArmorContents()));

            for (ItemStack item : equipped) {
                Map<String, Integer> map = getItemEnchants(item);
                for (Map.Entry<String, Integer> entry : map.entrySet()) {
                    CustomEnchant ce = getEnchant(entry.getKey());
                    if (ce == null) continue;
                    int lvl = entry.getValue();

                    if (ce.getId().equals("giap_gaia")) {
                        gaiaMaxBonus = Math.max(gaiaMaxBonus, 4 + lvl * 2);
                    }
                    if (ce.getId().equals("cuu_ngu_chi_ton")) {
                        cuuNguMaxBonus = Math.max(cuuNguMaxBonus, 4 + lvl);
                    }

                    // Tránh hồi máu kép với CombatAndToolEnchantListener
                    if (ce.getId().equals("chuc_phuc")) continue;

                    if (!matchesTrigger(ce, "PASSIVE")) continue;
                    if (!checkAndSetCooldown(uuid, ce.getId(), ce.getCooldown())) continue;
                    if (ThreadLocalRandom.current().nextDouble() > ce.getChance()) continue;

                    executeActions(player, null, item, ce, lvl, 0);
                }
            }

            for (LifeDeathArena arena : activeArenas) {
                if (arena.casterUuid.equals(uuid)) {
                    for (PotionEffect pe : new ArrayList<>(player.getActivePotionEffects())) {
                        if (isPositivePotion(pe.getType()) && pe.getAmplifier() < 2) {
                            player.addPotionEffect(new PotionEffect(pe.getType(), pe.getDuration(), pe.getAmplifier() + 1, pe.isAmbient(), pe.hasParticles()));
                        }
                    }
                }
            }

            gaiaMaxBonus = Math.min(14, gaiaMaxBonus);
            cuuNguMaxBonus = Math.min(14 - gaiaMaxBonus, cuuNguMaxBonus);
            applyMaxHealthModifier(player, gaiaHealthKey, gaiaMaxBonus);
            applyMaxHealthModifier(player, cuuNguHealthKey, cuuNguMaxBonus);
        }

        tickDot2States();
    }

    private boolean matchesTrigger(CustomEnchant ce, String expected) {
        if (ce == null || ce.getTrigger() == null || Expansion150.owns(ce)) return false;
        if (expected.equals("ATTACK") && Set.of("hut_mau", "bach_ho", "cuong_ep").contains(ce.getId())) return false;
        if (expected.equals("PASSIVE") && ce.getId().equals("can_dau_van")) return false;
        String up = ce.getTrigger().trim().toUpperCase(Locale.ROOT);
        if (expected.equals("INTERACT")) {
            return up.equals("INTERACT") || up.equals("RIGHT_CLICK");
        }
        if (expected.equals("SNEAK_INTERACT")) {
            return up.equals("SNEAK_INTERACT") || up.equals("SHIFT_RIGHT_CLICK");
        }
        return up.equals(expected);
    }

    private boolean isPositivePotion(PotionEffectType type) {
        return type.equals(PotionEffectType.STRENGTH)
                || type.equals(PotionEffectType.SPEED)
                || type.equals(PotionEffectType.RESISTANCE)
                || type.equals(PotionEffectType.REGENERATION)
                || type.equals(PotionEffectType.JUMP_BOOST)
                || type.equals(PotionEffectType.HASTE)
                || type.equals(PotionEffectType.FIRE_RESISTANCE);
    }

    private void applyMaxHealthModifier(Player player, NamespacedKey key, double bonus) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr == null) return;
        AttributeModifier existing = attr.getModifier(key);
        if (bonus <= 0) {
            if (existing != null) {
                attr.removeModifier(key);
                if (player.getHealth() > attr.getValue()) {
                    player.setHealth(attr.getValue());
                }
            }
            return;
        }
        if (existing == null || existing.getAmount() != bonus) {
            if (existing != null) attr.removeModifier(key);
            attr.addModifier(new AttributeModifier(key, bonus, AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    // =========================================================================
    // SỰ KIỆN TƯƠNG TÁC (CHUỘT PHẢI / CHUỘT TRÁI / NGỒI + CHUỘT PHẢI)
    // =========================================================================

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND) return;
        Player player = event.getPlayer();
        Action action = event.getAction();
        ItemStack hand = player.getInventory().getItemInMainHand();

        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            if (getEnchantLevel(hand, "vu_dieu_nguyen_tu") > 0) {
                CustomEnchant ce = getEnchant("vu_dieu_nguyen_tu");
                if (ce != null && plugin.getForbiddenManager().canHoldForbidden(player, "vu_dieu_nguyen_tu")) {
                    if (isSilenced(player.getUniqueId())) {
                        player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể dùng kỹ năng!", NamedTextColor.DARK_GRAY));
                    } else if (checkAndSetCooldown(player.getUniqueId(), ce.getId(), ce.getCooldown())) {
                        executeActions(player, null, hand, ce, 1, 0);
                    }
                }
            }

            int chuTuocLvl = getEnchantLevel(hand, "chu_tuoc");
            if (chuTuocLvl > 0 && !isSilenced(player.getUniqueId())
                    && checkAndSetCooldown(player.getUniqueId(), "chu_tuoc_orb", Math.max(2, 6 - chuTuocLvl))) {
                launchChuTuocFireballs(player, chuTuocLvl);
            }
            triggerSonicSphereCheck(player);
            return;
        }

        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        if (extra.interact(event)) return;
        boolean sneaking = player.isSneaking();
        for (String key : getItemEnchants(hand).keySet()) {
            if (LISTENER_INTERACT_IDS.contains(key)) return;
        }

        if (sneaking) {
            int sinhTuLvl = getEnchantLevel(hand, "sinh_tu");
            if (sinhTuLvl > 0) {
                if (isSilenced(player.getUniqueId())) {
                    player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể dùng kỹ năng!", NamedTextColor.DARK_GRAY));
                    return;
                }
                CustomEnchant ce = getEnchant("sinh_tu");
                if (ce != null && checkAndSetCooldown(player.getUniqueId(), ce.getId(), ce.getCooldown())) {
                    if (!triggerSinhTuDomain(player)) {
                        Map<String, Long> cdMap = cooldowns.get(player.getUniqueId());
                        if (cdMap != null) cdMap.remove(ce.getId());
                    }
                }
                return;
            }
        }

        List<ItemStack> candidates = new ArrayList<>();
        candidates.add(hand);
        candidates.addAll(Arrays.asList(player.getInventory().getArmorContents()));

        for (ItemStack item : candidates) {
            Map<String, Integer> map = getItemEnchants(item);
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                String id = entry.getKey();
                if (id.equals("vu_dieu_nguyen_tu") || id.equals("sinh_tu") || LISTENER_INTERACT_IDS.contains(id)) {
                    continue;
                }

                CustomEnchant ce = getEnchant(id);
                if (ce == null) continue;
                int lvl = entry.getValue();

                if (sneaking && matchesTrigger(ce, "SNEAK_INTERACT")) {
                    if (!id.equals("vung_tinh_lang") && ce.isActiveSkill() && isSilenced(player.getUniqueId())) {
                        player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể dùng kỹ năng!", NamedTextColor.DARK_GRAY));
                        continue;
                    }
                    if (id.equals("mat_kiem_soat")) {
                        if (!plugin.getForbiddenManager().canHoldForbidden(player, id)) {
                            player.sendActionBar(Component.text("✖ Bạn không đủ tư cách dùng Mất Kiểm Soát!", NamedTextColor.RED));
                            continue;
                        }
                        if (checkAndSetCooldown(player.getUniqueId(), id, ce.getCooldown())) {
                            plugin.getForbiddenManager().triggerOutOfControl(player);
                        }
                        continue;
                    }
                    if (checkAndSetCooldown(player.getUniqueId(), id, ce.getCooldown())) {
                        executeActions(player, null, item, ce, lvl, 0);
                    }
                } else if (!sneaking && matchesTrigger(ce, "INTERACT")) {
                    if (ce.isActiveSkill() && isSilenced(player.getUniqueId())) {
                        player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể dùng kỹ năng!", NamedTextColor.DARK_GRAY));
                        continue;
                    }
                    if (id.equals("van_kiem_trieu_lai") && !plugin.getForbiddenManager().canHoldForbidden(player, id)) {
                        player.sendActionBar(Component.text("✖ Bạn không đủ tư cách dùng Vạn Kiếm Triều Lai!", NamedTextColor.RED));
                        continue;
                    }
                    if (id.equals("ao_anh_tram")) {
                        int stacks = getAoAnhStacks(player.getUniqueId());
                        if (stacks < 4) {
                            player.sendActionBar(Component.text("⚔ [Ảo Ảnh Trảm] Cần tích đủ 4 ấn đánh thường (" + stacks + "/4)!", NamedTextColor.AQUA));
                            continue;
                        }
                    }
                    if (checkAndSetCooldown(player.getUniqueId(), id, ce.getCooldown())) {
                        executeActions(player, null, item, ce, lvl, 0);
                    }
                }
            }
        }

        if (!sneaking && !isSilenced(player.getUniqueId())) {
            int tlLvl = getEnchantLevel(hand, "thanh_long");
            if (tlLvl > 0 && checkAndSetCooldown(player.getUniqueId(), "thanh_long_orb", Math.max(3, 8 - tlLvl))) {
                launchThanhLongOrb(player, tlLvl);
            }
            int bhLvl = getEnchantLevel(hand, "bach_ho");
            if (bhLvl > 0 && checkAndSetCooldown(player.getUniqueId(), "bach_ho_wave", Math.max(3, 8 - bhLvl))) {
                launchBachHoWave(player, bhLvl);
            }
        }
    }

    // =========================================================================
    // SỰ KIỆN NGỒI (SHIFT) & CÂN ĐẨU VÂN & THÁI CỰC
    // =========================================================================

    @EventHandler
    public void onPlayerSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return;
        Player player = event.getPlayer();
        if (extra.usesSneak(player)) return;
        UUID uuid = player.getUniqueId();

        for (ItemStack armor : player.getInventory().getArmorContents()) {
            Map<String, Integer> map = getItemEnchants(armor);
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                CustomEnchant ce = getEnchant(entry.getKey());
                if (ce == null || !matchesTrigger(ce, "SNEAK")) continue;
                if (ce.isActiveSkill() && isSilenced(uuid)) {
                    player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng!", NamedTextColor.DARK_GRAY));
                    continue;
                }
                int lvl = entry.getValue();
                if (checkAndSetCooldown(uuid, ce.getId(), ce.getCooldown())) {
                    executeActions(player, null, armor, ce, lvl, 0);
                }
            }
        }

        if (isSilenced(uuid)) return;

        int hvLvl = getMaxArmorEnchantLevel(player, "huyen_vu");
        if (hvLvl > 0 && checkAndSetCooldown(uuid, "huyen_vu_shield", 18)) {
            int ticks = (3 + hvLvl) * 20;
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, 2));
            player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, ticks, 1));
            player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 25, 0.6, 0.8, 0.6, 0.1);
            player.playSound(player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.7f);
            player.sendActionBar(Component.text("❖ [Huyền Vũ] Kết Giới Quy Giáp (" + (3 + hvLvl) + "s)", NamedTextColor.DARK_AQUA, TextDecoration.BOLD));
        }

        int klLvl = getMaxArmorEnchantLevel(player, "ky_lan");
        if (klLvl > 0 && checkAndSetCooldown(uuid, "ky_lan_bless", 15)) {
            player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1.5, 0), 15, 2.0, 0.5, 2.0, 0);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.5f);
            for (Entity e : player.getNearbyEntities(6.0, 4.0, 6.0)) {
                if (e instanceof Player ally && Expansion150.ally(player, ally)) {
                    AttributeInstance attr = ally.getAttribute(Attribute.MAX_HEALTH);
                    double max = attr != null ? attr.getValue() : 20.0;
                    heal(ally, 4.0 + klLvl * 2.0);
                    ally.removePotionEffect(PotionEffectType.POISON);
                    ally.removePotionEffect(PotionEffectType.WITHER);
                }
            }
            player.sendActionBar(Component.text("✦ [Kỳ Lân] Thánh Quang Phổ Chiếu!", NamedTextColor.GOLD, TextDecoration.BOLD));
        }

        int hnLvl = getEnchantLevel(player.getInventory().getHelmet(), "hoa_nhan_kim_tinh");
        if (hnLvl > 0 && checkAndSetCooldown(uuid, "hoa_nhan_beam", 10)) {
            fireGoldenEyesBeam(player, hnLvl);
        }

        int ttLvl = getEnchantLevel(player.getInventory().getChestplate(), "tu_thanh");
        if (ttLvl > 0 && checkAndSetCooldown(uuid, "tu_thanh_domain", 20)) {
            triggerFourBeastsDomain(player, ttLvl);
        }

        int cnLvl = Math.max(
                getEnchantLevel(player.getInventory().getHelmet(), "cuu_ngu_chi_ton"),
                getEnchantLevel(player.getInventory().getChestplate(), "cuu_ngu_chi_ton")
        );
        if (cnLvl > 0 && checkAndSetCooldown(uuid, "cuu_ngu_roar", 18)) {
            triggerDragonPrestige(player, cnLvl);
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        long nowMove = System.currentTimeMillis();
        if (nowMove < immobilizedUntil.getOrDefault(uuid, 0L)) {
            if (event.hasChangedPosition()) {
                event.setTo(event.getFrom());
            }
            return;
        }

        PrisonTrap trap = activePrisons.get(uuid);
        if (trap != null) {
            if (nowMove > trap.expireAt) {
                activePrisons.remove(uuid);
            } else if (event.hasChangedPosition()) {
                Location to = event.getTo();
                if (!to.getWorld().equals(trap.center.getWorld())
                        || to.distanceSquared(trap.center) > trap.radius * trap.radius) {
                    event.setTo(event.getFrom());
                    player.sendActionBar(Component.text("⛓ [Ngục Tù Vĩnh Hằng] Không thể thoát!", NamedTextColor.DARK_PURPLE));
                    return;
                }
            }
        }

        if (event.hasChangedPosition()) {
            double dySwamp = event.getTo().getY() - event.getFrom().getY();
            if (dySwamp > 0.08) {
                for (SwampTrapZone z : activeSwampTraps) {
                    if (nowMove <= z.expireAt && !z.casterUuid.equals(uuid)
                            && event.getFrom().getWorld().equals(z.center.getWorld())
                            && Math.abs(event.getFrom().getX() - z.center.getX()) <= 2.6
                            && Math.abs(event.getFrom().getZ() - z.center.getZ()) <= 2.6
                            && Math.abs(event.getFrom().getY() - z.center.getY()) <= 2.5) {
                        Location clamped = event.getTo().clone();
                        clamped.setY(event.getFrom().getY());
                        event.setTo(clamped);
                        break;
                    }
                }
            }
        }

        if (player.isSneaking() && !activeClouds.contains(uuid) && event.hasChangedPosition()) {
            double dy = event.getTo().getY() - event.getFrom().getY();
            if (dy > 0.25 && !player.isOnGround()) {
                int cdvLvl = getEnchantLevel(player.getInventory().getBoots(), "can_dau_van");
                if (cdvLvl > 0 && checkAndSetCooldown(uuid, "can_dau_van", 20)) {
                    activateSomersaultCloud(player, cdvLvl);
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (System.currentTimeMillis() < immobilizedUntil.getOrDefault(uuid, 0L)) { event.setCancelled(true); return; }
        PrisonTrap pTrap = activePrisons.get(uuid);
        if (pTrap != null && System.currentTimeMillis() <= pTrap.expireAt) {
            event.setCancelled(true);
            player.sendActionBar(Component.text("⛓ [Ngục Tù Vĩnh Hằng] Cấm dịch chuyển!", NamedTextColor.DARK_PURPLE));
            return;
        }
        for (LifeDeathArena arena : activeArenas) {
            if (arena.involves(uuid)) {
                Location to = event.getTo();
                if (!to.getWorld().equals(arena.center.getWorld())
                        || to.distanceSquared(arena.center) > (arena.radius - 0.8) * (arena.radius - 0.8)) {
                    event.setCancelled(true);
                    player.sendActionBar(Component.text("⛓ [Sinh Tử] Kết giới phong tỏa không gian, cấm dịch chuyển ra ngoài!", NamedTextColor.DARK_PURPLE));
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onEntityDismount(EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        Entity mount = event.getDismounted();
        if (mount instanceof Horse horse && horse.getPersistentDataContainer().has(bachLongMaKey, PersistentDataType.STRING)) {
            activeHorses.remove(player.getUniqueId());
            horse.getWorld().spawnParticle(Particle.CLOUD, horse.getLocation().add(0, 1, 0), 20, 0.5, 0.5, 0.5, 0.05);
            horse.remove();
            player.sendActionBar(Component.text("🐎 [Bạch Long Mã] Đã thu hồi linh mã!", NamedTextColor.AQUA));
        }
    }

    @EventHandler
    public void onHorseDeath(EntityDeathEvent event) {
        if (event.getEntity() instanceof Horse horse && horse.getPersistentDataContainer().has(bachLongMaKey, PersistentDataType.STRING)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (activeClouds.remove(uuid)) {
            if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
                player.setAllowFlight(false);
                player.setFlying(false);
            }
        }

        UUID horseUid = activeHorses.remove(uuid);
        if (horseUid != null) {
            Entity h = Bukkit.getEntity(horseUid);
            if (h != null) h.remove();
        }

        immobilizedUntil.remove(uuid);
        thaiCucUntil.remove(uuid);
        aoAnhStacks.remove(uuid);
        aoAnhExpire.remove(uuid);
        aoAnhInvulnUntil.remove(uuid);
        silenceUntil.remove(uuid);
        activePrisons.remove(uuid);
        medusaAuraUntil.remove(uuid);
        petrifiedUntil.remove(uuid);
        longNoStacks.remove(uuid);
        longNoExpire.remove(uuid);
        bloodDebts.remove(uuid);
        pendingChainHits.remove(uuid);
        copiedSkills.remove(uuid);
        timeAnchors.remove(uuid);
        parasiteHosts.remove(uuid);
        gravityFlipActive.remove(uuid);
        selectedRollCount.remove(uuid);
        skillProtection.remove(uuid);
        String uidPrefix = uuid.toString() + ":";
        pendingSkillReplace.keySet().removeIf(k -> k.startsWith(uidPrefix));

        activeArenas.removeIf(arena -> {
            if (arena.involves(uuid)) {
                UUID winnerUid = arena.casterUuid.equals(uuid) ? arena.targetUuid : arena.casterUuid;
                Player winner = Bukkit.getPlayer(winnerUid);
                if (winner != null && winner.isOnline()) {
                    Bukkit.broadcast(Component.text("⚔ [Sinh Tử] ", NamedTextColor.DARK_PURPLE)
                            .append(Component.text(player.getName(), NamedTextColor.RED))
                            .append(Component.text(" đã bỏ chạy khỏi trận đấu! ", NamedTextColor.GRAY))
                            .append(Component.text(winner.getName(), NamedTextColor.GOLD, TextDecoration.BOLD))
                            .append(Component.text(" chiến thắng kết giới!", NamedTextColor.GRAY)));
                }
                return true;
            }
            return false;
        });
    }

    // =========================================================================
    // SỰ KIỆN GIAO TRANH (TẤN CÔNG / PHÒNG THỦ / CHÍ MẠNG / THỨC THẦN / THÁI CỰC)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Entity victimEnt = event.getEntity();

        // Kẻ Mang Gương: đánh trúng phân thân -> vỡ kính, Mù 2s + Phát Sáng 5s
        if (victimEnt instanceof ArmorStand stand && activeMirrorClones.containsKey(stand.getUniqueId())) {
            event.setCancelled(true);
            MirrorCloneData data = activeMirrorClones.remove(stand.getUniqueId());
            Location cLoc = stand.getLocation().add(0, 1.0, 0);
            stand.remove();
            cLoc.getWorld().spawnParticle(Particle.BLOCK, cLoc, 25, 0.4, 0.6, 0.4, 0.1, Material.GLASS.createBlockData());
            cLoc.getWorld().playSound(cLoc, Sound.ENTITY_ITEM_BREAK, 1.2f, 1.5f);
            LivingEntity atk = resolveLivingDamager(event.getDamager());
            if (atk != null && !atk.getUniqueId().equals(data.ownerUuid)) {
                atk.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
                atk.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0));
                if (atk instanceof Player ap) {
                    ap.sendActionBar(Component.text("◈ [Kẻ Mang Gương] Phân thân vỡ tan!", NamedTextColor.AQUA));
                }
            }
            return;
        }

        if (victimEnt instanceof Warden warden && wardenGuards.containsKey(warden.getUniqueId())) {
            WardenGuardData data = wardenGuards.get(warden.getUniqueId());
            LivingEntity rawAttacker = resolveLivingDamager(event.getDamager());
            if (rawAttacker != null && rawAttacker.getUniqueId().equals(data.ownerUuid)) {
                event.setCancelled(true);
                return;
            }
            String causeKey = event.getDamager() instanceof Projectile p && p.getShooter() instanceof Entity sh
                    ? sh.getType().name() : event.getDamager().getType().name();
            int hits = data.adaptHits.getOrDefault(causeKey, 0);
            if (hits > 0) {
                double reduction = Math.min(0.65, hits * 0.13);
                event.setDamage(event.getDamage() * (1.0 - reduction));
            }
            data.adaptHits.put(causeKey, Math.min(5, hits + 1));
            warden.getWorld().spawnParticle(Particle.WAX_ON, warden.getLocation().add(0, 3.0, 0), 12, 0.4, 0.2, 0.4, 0);
            Player owner = Bukkit.getPlayer(data.ownerUuid);
            if (owner != null && owner.isOnline()) {
                int pct = Math.min(65, (hits + 1) * 13);
                owner.sendActionBar(Component.text("☸ [Thức Thần] Ma Hư La Già thích nghi " + causeKey + ": " + pct + "%", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
            }
            return;
        }

        if (event.getDamager() instanceof Warden warden && wardenGuards.containsKey(warden.getUniqueId())) {
            WardenGuardData data = wardenGuards.get(warden.getUniqueId());
            if (victimEnt.getUniqueId().equals(data.ownerUuid)) {
                event.setCancelled(true);
                return;
            }
        }

        if (!(victimEnt instanceof LivingEntity victim)) return;

        if (victim instanceof Player vp && System.currentTimeMillis() < aoAnhInvulnUntil.getOrDefault(vp.getUniqueId(), 0L)) {
            event.setCancelled(true);
            return;
        }

        if (victim instanceof Player defender && System.currentTimeMillis() < thaiCucUntil.getOrDefault(defender.getUniqueId(), 0L)) {
            event.setCancelled(true);
            if (event.getDamager() instanceof Projectile proj) {
                proj.setVelocity(proj.getVelocity().multiply(-1.35));
                proj.setShooter(defender);
            }
            LivingEntity attacker = resolveLivingDamager(event.getDamager());
            if (attacker != null && attacker != defender && !damageRecursionGuard.contains(defender.getUniqueId())) {
                double reflected = event.getDamage() * 0.60;
                damageRecursionGuard.add(defender.getUniqueId());
                try {
                    attacker.damage(reflected, defender);
                } finally {
                    damageRecursionGuard.remove(defender.getUniqueId());
                }
                defender.getWorld().spawnParticle(Particle.SWEEP_ATTACK, defender.getLocation().add(0, 1.2, 0), 3, 0.5, 0.5, 0.5, 0);
                defender.playSound(defender.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1.0f, 1.8f);
                defender.sendActionBar(Component.text("☯ [Thái Cực] Tứ Lạng Bạt Thiên Cân — Phản 60% sát thương!", NamedTextColor.WHITE, TextDecoration.BOLD));
            }
            return;
        }

        if (event.getDamager() instanceof TNTPrimed tnt && tnt.getPersistentDataContainer().has(atomicTntKey, PersistentDataType.STRING)) {
            String ownerStr = tnt.getPersistentDataContainer().get(atomicTntKey, PersistentDataType.STRING);
            if (victim.getUniqueId().toString().equals(ownerStr)) {
                event.setCancelled(true);
                return;
            }
        }

        if (event.getDamager() instanceof Projectile proj && proj.getPersistentDataContainer().has(skillProjectileKey, PersistentDataType.BYTE)) {
            return;
        }

        if (hits.isSkill(event)) return;

        // Bắn Tỉa: mũi tên không trọng lực, càng xa càng đau (+150% ở 45m) + lộ diện
        if (event.getDamager() instanceof AbstractArrow sArrow
                && sArrow.getPersistentDataContainer().has(sniperArrowKey, PersistentDataType.INTEGER)) {
            String originStr = sArrow.getPersistentDataContainer().get(sniperOriginKey, PersistentDataType.STRING);
            if (originStr != null) {
                String[] op = originStr.split(",");
                if (op.length == 3) {
                    double ox = parseDouble(op[0], victim.getLocation().getX());
                    double oy = parseDouble(op[1], victim.getLocation().getY());
                    double oz = parseDouble(op[2], victim.getLocation().getZ());
                    double dist = victim.getLocation().toVector().distance(new Vector(ox, oy, oz));
                    double bonus = Math.min(1.50, (dist / 45.0) * 1.50);
                    event.setDamage(event.getDamage() * (1.0 + bonus));
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0));
                }
            }
        }

        LivingEntity attacker = resolveLivingDamager(event.getDamager());

        // Ánh Mắt Medusa: kẻ hóa đá giảm 35% dmg vật lý gây ra; bị đập bằng Cúp chịu x2.5 dmg
        if (attacker != null && System.currentTimeMillis() < petrifiedUntil.getOrDefault(attacker.getUniqueId(), 0L)) {
            event.setDamage(event.getDamage() * 0.65);
        }
        if (System.currentTimeMillis() < petrifiedUntil.getOrDefault(victim.getUniqueId(), 0L)
                && attacker instanceof Player pAtk
                && pAtk.getInventory().getItemInMainHand().getType().name().endsWith("_PICKAXE")) {
            event.setDamage(event.getDamage() * 2.5);
            victim.getWorld().playSound(victim.getLocation(), Sound.BLOCK_ANVIL_USE, 0.9f, 1.5f);
            pAtk.sendActionBar(Component.text("⛏ [Medusa] Phá đá x2.5 sát thương!", NamedTextColor.GOLD));
        }

        // Cộng Hưởng Âm Thanh: địch đánh trong vùng cầu cộng hưởng -> nổ sóng âm & câm lặng 2s
        if (attacker instanceof Player atkPlayer) {
            triggerSonicSphereCheck(atkPlayer);
        }

        // Bom Nợ Máu: dồn sát thương vào ấn nợ
        BloodDebtData debt = bloodDebts.get(victim.getUniqueId());
        if (debt != null && System.currentTimeMillis() <= debt.expireAt) {
            debt.accumulated += event.getDamage();
        }

        // Dây Xích Sao Băng: lan 35% sát thương giữa 2 mục tiêu đang nối xích
        if (!damageRecursionGuard.contains(victim.getUniqueId())) {
            long nowChain = System.currentTimeMillis();
            for (MeteorChainLink link : activeMeteorChains) {
                if (nowChain <= link.expireAt && link.involves(victim.getUniqueId())) {
                    UUID otherUid = link.other(victim.getUniqueId());
                    Entity otherEnt = Bukkit.getEntity(otherUid);
                    if (otherEnt instanceof LivingEntity otherLiving && !otherLiving.isDead()) {
                        double shared = event.getDamage() * 0.35;
                        damageRecursionGuard.add(otherUid);
                        try {
                            otherLiving.damage(shared, attacker);
                        } finally {
                            damageRecursionGuard.remove(otherUid);
                        }
                    }
                    break;
                }
            }
        }

        if (attacker instanceof Player player && !damageRecursionGuard.contains(player.getUniqueId())) {
            ItemStack weapon = player.getInventory().getItemInMainHand();
            Map<String, Integer> attackEnchants = new LinkedHashMap<>(getItemEnchants(weapon));

            if (event.getDamager() instanceof AbstractArrow arrow && arrow.getPersistentDataContainer().has(arrowEnchantsKey, PersistentDataType.STRING)) {
                attackEnchants.clear();
                String raw = arrow.getPersistentDataContainer().get(arrowEnchantsKey, PersistentDataType.STRING);
                if (raw != null && !raw.isEmpty()) {
                    for (String pair : raw.split(";")) {
                        String[] parts = pair.split(":");
                        if (parts.length == 2) attackEnchants.put(parts[0], parseInt(parts[1], 1));
                    }
                }
            }

            if (attackEnchants.containsKey("ao_anh_tram") && !(event.getDamager() instanceof Projectile)) {
                addAoAnhStack(player);
            }

            int tnLvl = getEnchantLevel(player.getInventory().getHelmet(), "thien_nhan");
            if (tnLvl > 0 && ThreadLocalRandom.current().nextDouble() < (0.10 + tnLvl * 0.04)) {
                event.setDamage(event.getDamage() * 1.5);
                victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, 1.2, 0), 15, 0.3, 0.3, 0.3, 0.1);
                player.sendActionBar(Component.text("◉ [Thiên Nhãn] Chí Mạng x1.5!", NamedTextColor.GOLD));
            }

            for (Map.Entry<String, Integer> entry : attackEnchants.entrySet()) {
                CustomEnchant ce = getEnchant(entry.getKey());
                if (ce == null || !matchesTrigger(ce, "ATTACK")) continue;
                int lvl = entry.getValue();
                if (!checkAndSetCooldown(player.getUniqueId(), ce.getId(), ce.getCooldown())) continue;
                if (ThreadLocalRandom.current().nextDouble() > ce.getChance()) continue;

                if (ce.getId().equals("random_damage") || ce.getActions().stream().anyMatch(a -> a.startsWith("RANDOM_DAMAGE"))) {
                    event.setDamage(ThreadLocalRandom.current().nextDouble(1.0, 12.0));
                }
                executeActions(player, victim, weapon, ce, lvl, event.getDamage());
            }
        }

        if (victim instanceof Player defender && attacker != null && !damageRecursionGuard.contains(defender.getUniqueId())) {
            for (ItemStack armor : defender.getInventory().getArmorContents()) {
                Map<String, Integer> map = getItemEnchants(armor);
                for (Map.Entry<String, Integer> entry : map.entrySet()) {
                    CustomEnchant ce = getEnchant(entry.getKey());
                    if (ce == null || !matchesTrigger(ce, "DEFEND")) continue;
                    int lvl = entry.getValue();
                    if (!checkAndSetCooldown(defender.getUniqueId(), ce.getId(), ce.getCooldown())) continue;
                    if (ThreadLocalRandom.current().nextDouble() > ce.getChance()) continue;

                    if (ce.getId().equals("ho_than") && event.getDamager() instanceof Projectile proj) {
                        event.setCancelled(true);
                        proj.setVelocity(proj.getVelocity().multiply(-1.2));
                        proj.setShooter(defender);
                        continue;
                    }
                    executeActions(defender, attacker, armor, ce, lvl, event.getDamage());
                }
            }
        }
    }

    private LivingEntity resolveLivingDamager(Entity damager) {
        if (damager instanceof LivingEntity le) return le;
        if (damager instanceof Projectile proj && proj.getShooter() instanceof LivingEntity shooter) return shooter;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFatalDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (skillProtection.getOrDefault(player.getUniqueId(), 0L) > System.currentTimeMillis()) { event.setCancelled(true); return; }

        // Nghịch Lý Thời Gian: tự kích hoạt nếu máu tụt xuống dưới 30% Max HP khi đang có điểm neo
        TimeAnchorData anchor = timeAnchors.get(player.getUniqueId());
        if (anchor != null && System.currentTimeMillis() <= anchor.expireAt) {
            AttributeInstance mAttr = player.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = mAttr != null ? mAttr.getValue() : 20.0;
            if (player.getHealth() - event.getFinalDamage() < maxHp * 0.30) {
                event.setCancelled(true);
                triggerTimeRewind(player);
                return;
            }
        }

        if (player.getHealth() - event.getFinalDamage() > 0) return;

        LivingEntity killerEntity = null;
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            killerEntity = resolveLivingDamager(byEntity.getDamager());
        }

        for (ItemStack armor : player.getInventory().getArmorContents()) {
            Map<String, Integer> map = getItemEnchants(armor);
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                CustomEnchant ce = getEnchant(entry.getKey());
                if (ce == null || !matchesTrigger(ce, "FATAL_DAMAGE")) continue;
                if (!checkAndSetCooldown(player.getUniqueId(), ce.getId(), ce.getCooldown())) continue;

                event.setCancelled(true);
                executeActions(player, killerEntity, armor, ce, entry.getValue(), event.getFinalDamage());
                return;
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        UUID deadUid = dead.getUniqueId();

        // 1. Nếu mục tiêu của Thức Thần (Ma Hư La Già) bị tiêu diệt -> Warden lập tức tan biến!
        wardenGuards.entrySet().removeIf(entry -> {
            WardenGuardData data = entry.getValue();
            if (deadUid.equals(data.targetUuid)) {
                Entity wEnt = Bukkit.getEntity(entry.getKey());
                if (wEnt != null && wEnt.isValid()) {
                    wEnt.getWorld().strikeLightningEffect(wEnt.getLocation());
                    wEnt.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, wEnt.getLocation().add(0, 1.5, 0), 40, 0.8, 1.0, 0.8, 0.08);
                    wEnt.remove();
                }
                Player owner = Bukkit.getPlayer(data.ownerUuid);
                if (owner != null && owner.isOnline()) {
                    owner.sendMessage("§5§l☸ [Thức Thần] §dMa Hư La Già đã tiêu diệt §f" + dead.getName() + " §dvà tan biến!");
                }
                return true;
            }
            return false;
        });

        // 2. Nếu 1 trong 2 người trong Kết Giới Sinh Tử chết -> Giải trừ kết giới cho người chiến thắng bước ra!
        if (dead instanceof Player deadPlayer) {
            activeArenas.removeIf(arena -> {
                if (arena.involves(deadUid)) {
                    UUID winnerUid = arena.casterUuid.equals(deadUid) ? arena.targetUuid : arena.casterUuid;
                    Player winner = Bukkit.getPlayer(winnerUid);
                    String winnerName = winner != null ? winner.getName() : "Kẻ chiến thắng";
                    Bukkit.broadcast(Component.text("⚔ [Sinh Tử] ", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD)
                            .append(Component.text(winnerName, NamedTextColor.GOLD, TextDecoration.BOLD))
                            .append(Component.text(" đã hạ gục ", NamedTextColor.GRAY))
                            .append(Component.text(deadPlayer.getName(), NamedTextColor.RED))
                            .append(Component.text(" và bước ra khỏi Kết Giới Sinh Tử!", NamedTextColor.GRAY)));
                    return true;
                }
                return false;
            });
        }
    }

    // =========================================================================
    // SỰ KIỆN ĐÀO KHỐI, BẮN CUNG, BẢO VỆ LINH HỒN, HÉT GIÁ
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (veinMiningLock.contains(player.getUniqueId())) return;

        ItemStack tool = player.getInventory().getItemInMainHand();
        Map<String, Integer> map = getItemEnchants(tool);
        if (map.isEmpty()) return;

        Block block = event.getBlock();
        Material type = block.getType();

        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            // Tránh rơi khối kép với CombatAndToolEnchantListener
            if (entry.getKey().equals("khoi_hoa")) continue;

            CustomEnchant ce = getEnchant(entry.getKey());
            if (ce == null || !matchesTrigger(ce, "MINE")) continue;
            int lvl = entry.getValue();

            for (String act : ce.getActions()) {
                if (act.startsWith("MINE_3X3")) {
                    mineArea3x3(player, block, tool);
                } else if (act.startsWith("VEIN_MINE:")) {
                    int maxBlocks = parseInt(act.split(":")[1], 16) + (lvl - 1) * 8;
                    if (isOreOrLog(type)) {
                        veinMine(player, block, type, maxBlocks);
                    }
                } else if (act.equals("HARVEST_3X3")) {
                    harvest3x3(player, block);
                } else if (act.equals("AUTO_SMELT")) {
                    handleAutoSmelt(event, block, map.containsKey("nung_quang"));
                } else if (act.startsWith("BLOCKIFY:")) {
                    double chance = parseDouble(act.split(":")[1], 0.15) * lvl;
                    if (ThreadLocalRandom.current().nextDouble() < chance) {
                        handleBlockify(event, block);
                    }
                } else if (act.equals("GAMBLE_ORE") && isOre(type)) {
                    handleGambleOre(event, block);
                } else if (act.equals("MIDAS_TOUCH")) {
                    if (ThreadLocalRandom.current().nextDouble() < (0.04 * lvl)) {
                        event.setDropItems(false);
                        ItemStack gold = ThreadLocalRandom.current().nextDouble() < 0.15
                                ? new ItemStack(Material.GOLDEN_APPLE)
                                : new ItemStack(Material.GOLD_INGOT);
                        block.getWorld().dropItemNaturally(block.getLocation(), gold);
                    }
                } else if (act.startsWith("VAPORIZE_DROP:")) {
                    if (ThreadLocalRandom.current().nextDouble() < parseDouble(act.split(":")[1], 0.20)) {
                        event.setDropItems(false);
                    }
                } else if (act.startsWith("ROT_DROP:")) {
                    if (ThreadLocalRandom.current().nextDouble() < parseDouble(act.split(":")[1], 0.25)) {
                        event.setDropItems(false);
                        block.getWorld().dropItemNaturally(block.getLocation(), new ItemStack(Material.DIRT));
                    }
                } else if (act.startsWith("DOUBLE_DROP:")) {
                    if (ThreadLocalRandom.current().nextDouble() < (parseDouble(act.split(":")[1], 0.20) * lvl)) {
                        for (ItemStack drop : block.getDrops(tool)) {
                            block.getWorld().dropItemNaturally(block.getLocation(), drop);
                        }
                    }
                } else if (act.startsWith("EXP_BOOST:")) {
                    int mult = parseInt(act.split(":")[1], 2);
                    event.setExpToDrop(event.getExpToDrop() * mult);
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityShootBow(EntityShootBowEvent event) {
        if (extra.shoot(event)) return;
        if (!(event.getEntity() instanceof Player player)) return;
        ItemStack bow = event.getBow();
        if (bow == null) return;

        Map<String, Integer> map = getItemEnchants(bow);
        if (map.isEmpty()) return;

        triggerSonicSphereCheck(player);
        if (event.getProjectile() instanceof AbstractArrow arrow) {
            List<String> serialized = new ArrayList<>();
            for (Map.Entry<String, Integer> e : map.entrySet()) {
                serialized.add(e.getKey() + ":" + e.getValue());
            }
            arrow.getPersistentDataContainer().set(arrowEnchantsKey, PersistentDataType.STRING, String.join(";", serialized));

            // Bắn Tỉa: mũi tên không trọng lực, tốc độ x2.2, lưu tọa độ gốc
            if (map.containsKey("ban_tia")) {
                arrow.setGravity(false);
                arrow.setVelocity(arrow.getVelocity().multiply(2.2));
                Location orig = player.getLocation();
                arrow.getPersistentDataContainer().set(sniperArrowKey, PersistentDataType.INTEGER, map.get("ban_tia"));
                arrow.getPersistentDataContainer().set(sniperOriginKey, PersistentDataType.STRING,
                        String.format(Locale.US, "%.2f,%.2f,%.2f", orig.getX(), orig.getY(), orig.getZ()));
                player.playSound(orig, Sound.ENTITY_ARROW_SHOOT, 1.0f, 1.8f);
            }

            // Sa Hoàng: đánh dấu tên hạt nhân & phá vỡ cây cung ngay lập tức
            if (map.containsKey("sa_hoang")) {
                arrow.getPersistentDataContainer().set(tsarArrowKey, PersistentDataType.BYTE, (byte) 1);
                bow.setAmount(0);
                if (bow.isSimilar(player.getInventory().getItemInMainHand())) {
                    player.getInventory().setItemInMainHand(null);
                } else if (bow.isSimilar(player.getInventory().getItemInOffHand())) {
                    player.getInventory().setItemInOffHand(null);
                }
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.2f, 0.6f);
                player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.2f, 0.8f);
                Bukkit.broadcast(Component.text("☢ [Sa Hoàng] ", NamedTextColor.DARK_RED, TextDecoration.BOLD)
                        .append(Component.text(player.getName() + " đã khai hỏa mũi tên tận thế!", NamedTextColor.RED)));
            }
        }

        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            CustomEnchant ce = getEnchant(entry.getKey());
            if (ce == null || !matchesTrigger(ce, "SHOOT")) continue;
            int lvl = entry.getValue();
            if (!checkAndSetCooldown(player.getUniqueId(), ce.getId(), ce.getCooldown())) continue;
            if (ThreadLocalRandom.current().nextDouble() > ce.getChance()) continue;

            for (String act : ce.getActions()) {
                if (act.startsWith("MULTI_SHOT:")) {
                    int extraArrows = Math.min(4, parseInt(act.split(":")[1], 2) + (lvl - 1));
                    for (int i = 1; i <= extraArrows; i++) {
                        final int idx = i;
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (!player.isOnline()) return;
                            Arrow extra = player.launchProjectile(Arrow.class);
                            extra.setVelocity(player.getLocation().getDirection().multiply(2.8));
                            extra.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                            extra.getPersistentDataContainer().set(skillProjectileKey, PersistentDataType.BYTE, (byte) 1);
                            if (idx % 2 == 0) {
                                player.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.8f, 1.3f);
                            }
                        }, i * 2L);
                    }
                } else {
                    executeActions(player, null, bow, ce, lvl, 0);
                }
            }
        }
    }

    @EventHandler
    public void onPlayerDeathSoulbound(PlayerDeathEvent event) {
        Iterator<ItemStack> it = event.getDrops().iterator();
        List<ItemStack> keep = new ArrayList<>();
        while (it.hasNext()) {
            ItemStack item = it.next();
            if (getEnchantLevel(item, "lien_ket") > 0) {
                keep.add(item);
                it.remove();
            }
        }
        if (!keep.isEmpty()) {
            event.getItemsToKeep().addAll(keep);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSoulboundDrop(PlayerDropItemEvent event) {
        if (getEnchantLevel(event.getItemDrop().getItemStack(), "lien_ket") > 0) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("✖ Vật phẩm đã Liên Kết linh hồn, không thể vứt bỏ!", NamedTextColor.RED));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSoulboundStore(InventoryClickEvent event) {
        if (event.getInventory().getType() == InventoryType.ENDER_CHEST || event.getInventory().getType() == InventoryType.CRAFTING || event.getInventory().getType() == InventoryType.PLAYER) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked != null && getEnchantLevel(clicked, "lien_ket") > 0) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFallDamage(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (!(event.getEntity() instanceof Player player)) return;

        if (activeClouds.contains(player.getUniqueId())
                || noFallTemp.remove(player.getUniqueId())
                || getEnchantLevel(player.getInventory().getBoots(), "khinh_cong") > 0
                || getEnchantLevel(player.getInventory().getBoots(), "can_dau_van") > 0) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onVillagerTrade(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!(event.getInventory() instanceof MerchantInventory merchantInv)) return;
        if (!hasArmorEnchant(player, "het_gia")) return;

        Merchant merchant = merchantInv.getMerchant();
        List<MerchantRecipe> backup = new ArrayList<>(merchant.getRecipes());
        originalMerchantRecipes.put(player.getUniqueId(), backup);

        List<MerchantRecipe> inflated = new ArrayList<>();
        for (MerchantRecipe recipe : backup) {
            MerchantRecipe copy = new MerchantRecipe(recipe.getResult(), recipe.getMaxUses());
            copy.setUses(recipe.getUses());
            copy.setExperienceReward(recipe.hasExperienceReward());
            copy.setVillagerExperience(recipe.getVillagerExperience());
            copy.setPriceMultiplier(recipe.getPriceMultiplier());
            for (ItemStack ing : recipe.getIngredients()) {
                ItemStack doubled = ing.clone();
                doubled.setAmount(Math.min(doubled.getMaxStackSize(), doubled.getAmount() * 2));
                copy.addIngredient(doubled);
            }
            inflated.add(copy);
        }
        merchant.setRecipes(inflated);
        player.sendMessage("§c[Hét Giá] Dân làng thấy bộ giáp của bạn liền hét giá gấp đôi!");
    }

    @EventHandler
    public void onVillagerTradeClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        List<MerchantRecipe> backup = originalMerchantRecipes.remove(player.getUniqueId());
        if (backup != null && event.getInventory() instanceof MerchantInventory merchantInv) {
            merchantInv.getMerchant().setRecipes(backup);
        }
    }

    // =========================================================================
    // BỘ THỰC THI HÀNH ĐỘNG & KỸ NĂNG CHI TIẾT
    // =========================================================================

    private void executeActions(Player actor, LivingEntity target, ItemStack item, CustomEnchant ce, int level, double baseDamage) {
        if (ce.isActiveSkill() && !ce.getId().equals("vung_tinh_lang") && isSilenced(actor.getUniqueId())) {
            actor.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể kích hoạt kỹ năng!", NamedTextColor.DARK_GRAY));
            return;
        }
        // Sao Chép Bóng Ma: ghi nhớ chiêu chủ động của địch khi bị đánh trúng
        if (ce.isActiveSkill() && target instanceof Player tp && !tp.getUniqueId().equals(actor.getUniqueId())
                && !ce.getId().equals("ke_ve_chieu_thuc")
                && getEnchantLevel(tp.getInventory().getItemInMainHand(), "ke_ve_chieu_thuc") > 0) {
            copiedSkills.put(tp.getUniqueId(), new CopiedSkillData(ce.getId(), level, System.currentTimeMillis() + 15_000L));
            tp.sendActionBar(Component.text("✦ [Sao Chép Bóng Ma] Đã ghi nhớ: " + ce.getDisplayName() + " (15s)!", NamedTextColor.LIGHT_PURPLE));
        }
        for (String actionStr : ce.getActions()) {
            String[] parts = actionStr.split(":");
            String cmd = parts[0].toUpperCase(Locale.ROOT);

            switch (cmd) {
                case "ATOMIC_DANCE" -> {
                    double radius = parts.length > 1 ? parseDouble(parts[1], 70.0) : 70.0;
                    int count = parts.length > 2 ? parseInt(parts[2], 250) : 250;
                    triggerAtomicDance(actor, radius, count);
                }
                case "MYRIAD_SWORDS" -> triggerCrescentSwordFormation(actor);
                case "OUT_OF_CONTROL" -> plugin.getForbiddenManager().triggerOutOfControl(actor);

                case "THUC_THAN_SUMMON" -> triggerThucThanSummon(actor, target);
                case "SINH_TU_DOMAIN" -> triggerSinhTuDomain(actor);
                case "THAI_CUC_SHIELD" -> triggerThaiCucShield(actor, level);
                case "AO_ANH_TRAM" -> triggerAoAnhTram(actor, level);
                case "BOC_PHA_SLAM" -> actor.setVelocity(new Vector(0, 1.25 + level * .2, 0));
                case "BACH_LONG_MA" -> summonBachLongMa(actor, level);

                case "HEAL" -> {
                    double amount = parseDouble(parts[1], 2.0) * (1.0 + (level - 1) * 0.25);
                    AttributeInstance attr = actor.getAttribute(Attribute.MAX_HEALTH);
                    double max = attr != null ? attr.getValue() : 20.0;
                    heal(actor, amount);
                }
                case "LIFESTEAL" -> {
                    double pct = parseDouble(parts[1], 0.25) * (1.0 + (level - 1) * 0.15);
                    AttributeInstance attr = actor.getAttribute(Attribute.MAX_HEALTH);
                    double max = attr != null ? attr.getValue() : 20.0;
                    heal(actor, baseDamage * pct);
                }
                case "TRUE_DAMAGE" -> {
                    if (target != null && !target.isDead()) {
                        double dmg = parseDouble(parts[1], 4.0) * (1.0 + (level - 1) * 0.30);
                        dealTrueDamage(actor, target, dmg);
                    }
                }
                case "ARMOR_PIERCE" -> {
                    if (target != null && !target.isDead()) {
                        double piercePct = Math.min(1.0, parseDouble(parts[1], 0.60) + (level - 1) * 0.10);
                        dealTrueDamage(actor, target, baseDamage * piercePct);
                        shredArmor(target, 6 + level * 2);
                    }
                }
                case "SHRED_ARMOR" -> {
                    if (target != null) shredArmor(target, parseInt(parts[1], 15) + level * 3);
                }
                case "STRIP_BUFFS" -> {
                    if (target != null) {
                        List<PotionEffect> positive = new ArrayList<>(target.getActivePotionEffects());
                        positive.removeIf(pe -> !isPositivePotion(pe.getType()));
                        Collections.shuffle(positive);
                        positive.stream().limit(2).forEach(pe -> target.removePotionEffect(pe.getType()));
                    }
                }
                case "EXECUTE" -> {
                    if (target != null && !target.isDead()) {
                        double threshold = target instanceof Player ? 0.15 : 0.20 + level * 0.05;
                        AttributeInstance attr = target.getAttribute(Attribute.MAX_HEALTH);
                        double max = attr != null ? attr.getValue() : 20.0;
                        if (target.getHealth() / max <= threshold) {
                            target.getWorld().strikeLightningEffect(target.getLocation());
                            dealTrueDamage(actor, target, target.getHealth() + 10.0);
                            actor.sendActionBar(Component.text("☠ [Trảm Hồn] Kết liễu tức tử!", NamedTextColor.DARK_RED, TextDecoration.BOLD));
                        }
                    }
                }
                case "POTION_SELF" -> {
                    PotionEffectType type = org.bukkit.Bukkit.getRegistry(PotionEffectType.class).get(NamespacedKey.minecraft(parts[1].toLowerCase(Locale.ROOT)));
                    if (type != null) {
                        int amp = Math.max(0, parseInt(parts[2], 1) - 1 + (level > 1 && ce.getMaxLevel() > 1 ? (level - 1) / 2 : 0));
                        if (ce.getId().equals("trau_bo")) amp = Math.min(2, amp);
                        int dur = parseInt(parts[3], 100);
                        actor.addPotionEffect(new PotionEffect(type, dur, amp, true, false));
                    }
                }
                case "POTION_TARGET" -> {
                    if (target != null) {
                        PotionEffectType type = org.bukkit.Bukkit.getRegistry(PotionEffectType.class).get(NamespacedKey.minecraft(parts[1].toLowerCase(Locale.ROOT)));
                        if (type != null) {
                            int amp = Math.max(0, parseInt(parts[2], 1) - 1 + (level - 1) / 2);
                            int dur = parseInt(parts[3], 60) + (level - 1) * 15;
                            target.addPotionEffect(new PotionEffect(type, dur, amp));
                        }
                    }
                }
                case "WATER_BUFF" -> {
                    if (actor.isInWater() || actor.getWorld().hasStorm()) {
                        PotionEffectType type = org.bukkit.Bukkit.getRegistry(PotionEffectType.class).get(NamespacedKey.minecraft(parts[1].toLowerCase(Locale.ROOT)));
                        if (type != null) {
                            int amp = Math.max(0, parseInt(parts[2], 1) - 1 + (level - 1) / 2);
                            actor.addPotionEffect(new PotionEffect(type, parseInt(parts[3], 80), amp, true, false));
                        }
                    }
                }
                case "UNDERGROUND_BUFF" -> {
                    int maxY = parseInt(parts[1], 50);
                    if (actor.getLocation().getY() <= maxY) {
                        PotionEffectType type = org.bukkit.Bukkit.getRegistry(PotionEffectType.class).get(NamespacedKey.minecraft(parts[2].toLowerCase(Locale.ROOT)));
                        if (type != null) {
                            int amp = Math.max(0, parseInt(parts[3], 1) - 1 + (level - 1) / 2);
                            actor.addPotionEffect(new PotionEffect(type, parseInt(parts[4], 80), amp, true, false));
                        }
                    }
                }
                case "LIGHTNING_EFFECT" -> {
                    if (target != null) target.getWorld().strikeLightningEffect(target.getLocation());
                }
                default -> executeRestored(actor, target, item, ce, level, baseDamage, parts);
            }
        }
    }


    public boolean isSkillEnchant(CustomEnchant ce) {
        return ce != null && ce.isActiveSkill();
    }

    private String findExistingSkillId(Map<String, Integer> map, String excluded) {
        for (String id : map.keySet()) {
            if (!id.equals(excluded) && isSkillEnchant(getEnchant(id))) return id;
        }
        return null;
    }

    public boolean validSet(Material material, Map<String, Integer> map) {
        if (map.size() > MAX_CUSTOM_ENCHANTS) return false;
        int active = 0, forbidden = 0;
        for (var entry : map.entrySet()) {
            CustomEnchant ce = getEnchant(entry.getKey());
            if (ce == null || !ce.getTargetType().matches(material)) return false;
            if (entry.getValue() < 1 || entry.getValue() > ce.getMaxLevel()) return false;
            if (ce.isActiveSkill() && ++active > 1) return false;
            if (isForbiddenEnchant(entry.getKey()) && ++forbidden > 1) return false;
        }
        return true;
    }

    public boolean validEquipment(ItemStack item) {
        return item == null || validSet(item.getType(), getItemEnchants(item));
    }

    @EventHandler
    public void preventGachaDrag(InventoryDragEvent event) {
        if (event.getView().getTitle().equals(TITLE_GACHA)) event.setCancelled(true);
    }

    public void registerClock(String id, Map<UUID, Long> clock) {
        externalClocks.put(id, clock);
    }

    public long cooldownUntil(UUID uid, String id) {
        Map<UUID, Long> clock = externalClocks.get(id);
        if (clock != null) return clock.getOrDefault(uid, 0L);
        return cooldowns.getOrDefault(uid, Collections.emptyMap()).getOrDefault(id, 0L);
    }

    public void startCooldown(UUID uid, String id, int seconds) {
        if (seconds <= 0) return;
        long end = System.currentTimeMillis() + seconds * 1000L;
        Map<UUID, Long> clock = externalClocks.get(id);
        if (clock != null) clock.put(uid, end);
        else cooldowns.computeIfAbsent(uid, k -> new HashMap<>()).put(id, end);
        extra.notice(uid, id, end);
    }

    void cancelCooldown(UUID uid, String id) {
        Map<UUID, Long> clock = externalClocks.get(id);
        if (clock != null) clock.remove(uid);
        Map<String, Long> map = cooldowns.get(uid);
        if (map != null) map.remove(id);
    }

    private boolean checkAndSetCooldown(UUID uid, String id, int seconds) {
        long now = System.currentTimeMillis();
        if (id.equals("nghich_ly_thoi_gian") && timeAnchors.containsKey(uid) && timeAnchors.get(uid).expireAt > now) return true;
        if (id.equals("tho_sao_bang") && pendingChainHits.containsKey(uid) && pendingChainHits.get(uid).expireAt > now) return true;
        if (cooldownUntil(uid, id) > now) return false;
        startCooldown(uid, id, seconds);
        return true;
    }

    public void accelerate(UUID uid, long millis) {
        long now = System.currentTimeMillis();
        Map<String, Long> map = cooldowns.get(uid);
        if (map != null) map.replaceAll((id, end) -> {
            CustomEnchant ce = getEnchant(id);
            if (ce == null || !ce.isActiveSkill() || isForbiddenEnchant(id) || id.equals("chien_ky_bat_diet")) return end;
            return Math.max(now, end - millis);
        });
        externalClocks.forEach((id, clock) -> {
            if (!isForbiddenEnchant(id)) clock.computeIfPresent(uid, (key, end) -> Math.max(now, end - millis));
        });
    }

    public void heal(Player p, double amount) {
        if (p == null || p.isDead() || amount <= 0 || !Double.isFinite(amount)) return;
        EntityRegainHealthEvent event = new EntityRegainHealthEvent(p, amount, EntityRegainHealthEvent.RegainReason.CUSTOM);
        Bukkit.getPluginManager().callEvent(event);
        if (!event.isCancelled() && event.getAmount() > 0) p.setHealth(Math.min(maxHealth(p), p.getHealth() + event.getAmount()));
    }

    public void protectSkill(UUID uid, long duration) {
        skillProtection.put(uid, System.currentTimeMillis() + duration);
    }

    public boolean movementLocked(UUID uid) {
        long now = System.currentTimeMillis();
        PrisonTrap prison = activePrisons.get(uid);
        return immobilizedUntil.getOrDefault(uid, 0L) > now || (prison != null && prison.expireAt > now) || petrifiedUntil.getOrDefault(uid, 0L) > now;
    }

    private int getMaxArmorEnchantLevel(Player p, String id) {
        int max = 0;
        for (ItemStack item : p.getInventory().getArmorContents()) max = Math.max(max, getEnchantLevel(item, id));
        return max;
    }

    private int getAoAnhStacks(UUID uid) {
        return aoAnhExpire.getOrDefault(uid, 0L) < System.currentTimeMillis() ? 0 : aoAnhStacks.getOrDefault(uid, 0);
    }

    private void addAoAnhStack(Player p) {
        UUID uid = p.getUniqueId();
        int stacks = Math.min(4, getAoAnhStacks(uid) + 1);
        aoAnhStacks.put(uid, stacks);
        aoAnhExpire.put(uid, System.currentTimeMillis() + 8000);
        p.sendActionBar(Component.text("Ảo Ảnh Trảm: " + stacks + "/4"));
    }

    private void triggerAoAnhTram(Player p, int lv) {
        UUID uid = p.getUniqueId();
        LivingEntity victim = aim(p, 12);
        if (victim == null || getAoAnhStacks(uid) < 4) { cancelCooldown(uid, "ao_anh_tram"); return; }
        aoAnhStacks.remove(uid);
        aoAnhExpire.remove(uid);
        aoAnhInvulnUntil.put(uid, System.currentTimeMillis() + 1100);
        var cast = hits.percent(p, .35);
        new BukkitRunnable() {
            int i;
            public void run() {
                if (++i > 5 || !p.isOnline() || p.isDead() || !victim.isValid() || !near(p.getLocation(), victim.getLocation(), 20)) { cancel(); return; }
                double a = i * Math.PI * .8;
                Location dest = victim.getLocation().add(Math.cos(a) * 1.7, 0, Math.sin(a) * 1.7);
                dest.setDirection(normal(victim.getEyeLocation().toVector().subtract(dest.toVector())));
                if (safe(dest) && !movementLocked(uid)) p.teleport(dest);
                cast.hit(victim, victim instanceof Player ? 2.8 : 4 + lv * 2 + maxHealth(victim) * .08);
                fx(victim.getEyeLocation(), Particle.SWEEP_ATTACK, 3);
            }
        }.runTaskTimer(plugin, 0, 4);
    }

    private void triggerThaiCucShield(Player p, int lv) {
        thaiCucUntil.put(p.getUniqueId(), System.currentTimeMillis() + 3000 + 500L * lv);
        fx(p.getEyeLocation(), Particle.ENCHANT, 25);
    }

    private void activateSomersaultCloud(Player p, int lv) {
        UUID uid = p.getUniqueId();
        if (movementLocked(uid) || !activeClouds.add(uid)) return;
        boolean original = p.getAllowFlight();
        p.setAllowFlight(true);
        p.setFlying(true);
        fx(p.getLocation(), Particle.CLOUD, 20);
        later((5L + lv) * 20, () -> {
            if (!activeClouds.remove(uid) || !p.isOnline()) return;
            if (p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR) {
                p.setFlying(false);
                p.setAllowFlight(original);
            }
            noFallTemp.add(uid);
            later(100, () -> noFallTemp.remove(uid));
        });
    }

    private void summonBachLongMa(Player p, int lv) {
        UUID uid = p.getUniqueId();
        if (activeHorses.containsKey(uid) || movementLocked(uid)) return;
        Horse horse = p.getWorld().spawn(p.getLocation(), Horse.class, h -> {
            h.setTamed(true); h.setOwner(p); h.setAdult(); h.setPersistent(false);
            h.setColor(Horse.Color.WHITE);
            h.getInventory().setSaddle(new ItemStack(Material.SADDLE));
            h.getPersistentDataContainer().set(bachLongMaKey, PersistentDataType.STRING, uid.toString());
            AttributeInstance speed = h.getAttribute(Attribute.MOVEMENT_SPEED);
            if (speed != null) speed.setBaseValue(.35 + .08 * lv);
        });
        if (horse.addPassenger(p)) activeHorses.put(uid, horse.getUniqueId());
        else horse.remove();
    }

    private void triggerThucThanSummon(Player p, LivingEntity raw) {
        p.setHealth(Math.min(1, maxHealth(p)));
        LivingEntity enemy = raw != null && validTarget(p, raw) ? raw : aim(p, 40);
        if (enemy == null) return;
        Warden w = p.getWorld().spawn(p.getLocation(), Warden.class, mob -> {
            mob.setPersistent(false);
            mob.setCustomName("§5Ma Hư La Già");
            mob.setCustomNameVisible(true);
            AttributeInstance hp = mob.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) hp.setBaseValue(650);
            mob.setHealth(Math.min(650, maxHealth(mob)));
            AttributeInstance speed = mob.getAttribute(Attribute.MOVEMENT_SPEED);
            if (speed != null) speed.setBaseValue(speed.getBaseValue() * 1.1);
            mob.setTarget(enemy);
        });
        wardenGuards.put(w.getUniqueId(), new WardenGuardData(p.getUniqueId(), enemy.getUniqueId()));
        later(1800, () -> { wardenGuards.remove(w.getUniqueId()); if (w.isValid()) w.remove(); });
    }

    private boolean triggerSinhTuDomain(Player p) {
        LivingEntity e = aim(p, 24);
        if (!(e instanceof Player victim) || isInLifeDeathArena(p.getUniqueId()) || isInLifeDeathArena(victim.getUniqueId())) return false;
        Location center = p.getLocation().add(victim.getLocation().toVector().subtract(p.getLocation().toVector()).multiply(.5));
        activeArenas.add(new LifeDeathArena(p.getUniqueId(), victim.getUniqueId(), center, 16));
        p.sendMessage("§5Đã khai mở kết giới Sinh Tử!");
        victim.sendMessage("§5Bạn bị kéo vào kết giới Sinh Tử!");
        return true;
    }

    @EventHandler(ignoreCancelled = true)
    public void arenaMovement(PlayerMoveEvent event) {
        if (!event.hasChangedPosition()) return;
        for (LifeDeathArena a : activeArenas) {
            if (a.involves(event.getPlayer().getUniqueId()) && !near(event.getTo(), a.center, a.radius)) { event.setTo(event.getFrom()); return; }
        }
    }

    private void triggerSonicSphereCheck(Player p) {
        long now = System.currentTimeMillis();
        if (silenceUntil.getOrDefault(p.getUniqueId(), 0L) > now) return;
        for (SonicSphere s : activeSonicSpheres) {
            if (s.expireAt < now || s.casterUuid.equals(p.getUniqueId()) || !near(p.getLocation(), s.center, s.radius)) continue;
            Player caster = Bukkit.getPlayer(s.casterUuid);
            if (caster == null || Expansion150.ally(caster, p)) continue;
            silenceUntil.put(p.getUniqueId(), now + 2000);
            hits.fixed(caster, 3).hit(p, 1 + s.level);
            fx(p.getEyeLocation(), Particle.SONIC_BOOM, 1);
            break;
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onGoldenFood(PlayerItemConsumeEvent event) {
        Material type = event.getItem().getType();
        if (type == Material.GOLDEN_APPLE || type == Material.ENCHANTED_GOLDEN_APPLE) triggerSonicSphereCheck(event.getPlayer());
    }

    private void triggerTimeRewind(Player p) {
        TimeAnchorData anchor = timeAnchors.remove(p.getUniqueId());
        if (anchor == null || anchor.expireAt < System.currentTimeMillis() || movementLocked(p.getUniqueId()) || !safe(anchor.loc)) return;
        if (p.teleport(anchor.loc)) {
            heal(p, Math.max(0, anchor.health - p.getHealth()) * .5);
            fx(p.getLocation(), Particle.REVERSE_PORTAL, 25);
        }
    }

    private void restoreSwampVisuals(SwampTrapZone zone) {
        for (Player p : zone.center.getWorld().getPlayers()) for (Location l : zone.changedBlocks) {
            if (l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) p.sendBlockChange(l, l.getBlock().getBlockData());
        }
    }

    private void executeRestored(Player p, LivingEntity victim, ItemStack item, CustomEnchant ce, int lv, double base, String[] parts) {
        UUID uid = p.getUniqueId();
        long now = System.currentTimeMillis();
        Location here = p.getLocation();
        String cmd = parts[0].toUpperCase(Locale.ROOT);
        switch (cmd) {
            case "DINH_THAN_THUAT" -> {
                LivingEntity e = aim(p, 16);
                if (e == null) { cancelCooldown(uid, ce.getId()); return; }
                immobilizedUntil.put(e.getUniqueId(), now + 2000 + lv * 500L);
                e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40 + lv * 10, 8));
                fx(e.getLocation(), Particle.SNOWFLAKE, 20);
            }
            case "ETERNAL_PRISON" -> {
                LivingEntity e = aim(p, 18);
                if (e == null) { cancelCooldown(uid, ce.getId()); return; }
                activePrisons.put(e.getUniqueId(), new PrisonTrap(e.getLocation(), 2.5, now + 3000L + lv * 1000L));
                fx(e.getLocation(), Particle.SOUL, 30);
            }
            case "SONIC_RESONANCE" -> activeSonicSpheres.add(new SonicSphere(uid, here, 6, now + 5000, lv));
            case "SILENCE_ZONE" -> activeSilenceZones.add(new SilenceZone(here, 7, now + 6000));
            case "MEDUSA_GAZE" -> medusaAuraUntil.put(uid, now + 4000);
            case "SWAMP_TRAP" -> {
                LivingEntity e = aim(p, 14);
                if (e == null) { cancelCooldown(uid, ce.getId()); return; }
                Location center = e.getLocation();
                List<Location> changed = new ArrayList<>();
                for (int x=-2; x<=2; x++) for (int z=-2; z<=2; z++) {
                    Location l = center.getBlock().getRelative(x,-1,z).getLocation();
                    changed.add(l);
                    for (Player v : center.getWorld().getPlayers()) if (near(v.getLocation(), l, 48)) v.sendBlockChange(l, Material.MUD.createBlockData());
                }
                activeSwampTraps.add(new SwampTrapZone(uid, center, now + 5000, changed));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1));
            }
            case "MIRROR_CLONE" -> {
                ArmorStand clone = p.getWorld().spawn(here, ArmorStand.class, a -> {
                    a.setPersistent(false); a.setGravity(false); a.setArms(true); a.setBasePlate(false);
                    a.setCustomName(p.getName()); a.setCustomNameVisible(true);
                    a.getEquipment().setArmorContents(p.getInventory().getArmorContents());
                    a.getEquipment().setItemInMainHand(p.getInventory().getItemInMainHand().clone());
                    for (EquipmentSlot s : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HAND)) a.addEquipmentLock(s, ArmorStand.LockType.REMOVING_OR_CHANGING);
                });
                activeMirrorClones.put(clone.getUniqueId(), new MirrorCloneData(uid, now + 4000));
                p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 80, 0));
                Location back = here.clone().subtract(here.getDirection().setY(0).multiply(3));
                if (safe(back) && !movementLocked(uid)) p.teleport(back);
            }
            case "BLOOD_DEBT" -> {
                if (victim != null) bloodDebts.put(victim.getUniqueId(), new BloodDebtData(uid, base, victim.getLocation(), now + 5000));
            }
            case "METEOR_CHAIN" -> {
                if (victim == null) return;
                PendingChainHit first = pendingChainHits.get(uid);
                if (first == null || first.expireAt < now) pendingChainHits.put(uid, new PendingChainHit(victim.getUniqueId(), now + 6000));
                else if (!first.firstTargetUuid.equals(victim.getUniqueId())) {
                    pendingChainHits.remove(uid);
                    activeMeteorChains.add(new MeteorChainLink(first.firstTargetUuid, victim.getUniqueId(), now + 7000));
                    startCooldown(uid, ce.getId(), 20);
                }
            }
            case "GRAVITY_FLIP" -> {
                if (victim == null || !gravityFlipActive.add(victim.getUniqueId())) return;
                victim.setVelocity(new Vector(0, 1.1, 0));
                victim.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 30, 1));
                later(30, () -> {
                    gravityFlipActive.remove(victim.getUniqueId());
                    if (victim.isValid() && !victim.isDead()) {
                        victim.setVelocity(new Vector(0, -1.5, 0));
                        if (victim instanceof Player targetPlayer) targetPlayer.setCooldown(Material.SHIELD, 60);
                    }
                });
            }
            case "LONG_NO_PASSIVE" -> {
                if (victim == null) return;
                int stacks = longNoExpire.getOrDefault(uid, 0L) < now ? 1 : longNoStacks.getOrDefault(uid, 0) + 1;
                longNoStacks.put(uid, stacks); longNoExpire.put(uid, now + 6000);
                if (stacks >= 5) {
                    longNoStacks.remove(uid); longNoExpire.remove(uid);
                    hits.percent(p, .20).hit(victim, 4 + lv * 2);
                    heal(p, 1 + lv);
                    fx(victim.getEyeLocation(), Particle.FLAME, 22);
                } else hits.fixed(p, 2).hit(victim, base * .12 * stacks);
            }
            case "TIME_PARADOX" -> {
                if (timeAnchors.containsKey(uid)) triggerTimeRewind(p);
                else {
                    timeAnchors.put(uid, new TimeAnchorData(here, p.getHealth(), now + 5000));
                    p.sendActionBar(Component.text("Đã lưu điểm neo thời gian trong 5 giây."));
                }
            }
            case "ARBITER_SCALE" -> {
                LivingEntity e = aim(p, 12);
                if (e == null) { cancelCooldown(uid, ce.getId()); return; }
                double avg = (p.getHealth() + e.getHealth()) / 2;
                if (p.getHealth() < avg) heal(p, avg - p.getHealth());
                else p.setHealth(Math.max(1, Math.min(maxHealth(p), avg)));
                if (e.getHealth() > avg) hits.percent(p, .50).hit(e, e.getHealth() - avg);
                else e.setHealth(Math.min(maxHealth(e), avg));
                e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 0));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 0));
            }
            case "MIRROR_SKILL" -> {
                CopiedSkillData data = copiedSkills.remove(uid);
                if (data == null || data.expireAt < now) { cancelCooldown(uid, ce.getId()); p.sendMessage("§cChưa ghi nhớ kỹ năng."); return; }
                LivingEntity e = aim(p, 20);
                if (e == null) { cancelCooldown(uid, ce.getId()); return; }
                boolean forbidden = isForbiddenEnchant(data.enchantId);
                if (forbidden) p.setHealth(Math.max(1, p.getHealth() * .60));
                hits.percent(p, forbidden ? .20 : .25).hit(e, (4 + data.level * 2) * (forbidden ? .50 : .75));
                fx(e.getEyeLocation(), Particle.REVERSE_PORTAL, 25);
            }
            case "PARASITE_MOUNT" -> {
                LivingEntity e = aim(p, 12);
                if (e == null || movementLocked(uid) || !e.addPassenger(p)) { cancelCooldown(uid, ce.getId()); return; }
                parasiteHosts.put(uid, e.getUniqueId());
                later(60L + lv * 20L, () -> { if (parasiteHosts.remove(uid) != null && p.isOnline()) p.leaveVehicle(); });
            }
            case "WOLF_SOUL_PACK" -> {
                LivingEntity enemy = aim(p, 20);
                if (enemy == null) { cancelCooldown(uid, ce.getId()); return; }
                for (int i=0; i<lv+2; i++) {
                    Wolf wolf = p.getWorld().spawn(here, Wolf.class, w -> {
                        w.setPersistent(false); w.setOwner(p); w.setTamed(true); w.setTarget(enemy); w.setGlowing(true);
                        w.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 200, 1));
                    });
                    spiritWolves.add(wolf.getUniqueId());
                    later(200, () -> { spiritWolves.remove(wolf.getUniqueId()); if (wolf.isValid()) wolf.remove(); });
                }
            }
            case "CAN_MON_GATE" -> {
                immobilizedUntil.remove(uid); petrifiedUntil.remove(uid); activePrisons.remove(uid);
                cleanse(p);
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 160, 1));
                for (LivingEntity e : around(p, here, 7 + lv)) e.setVelocity(normal(e.getLocation().toVector().subtract(here.toVector())).multiply(1.2).setY(.45));
            }
            default -> basic(p, victim, item, ce, lv, base, parts);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void wolfAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Wolf wolf && spiritWolves.contains(wolf.getUniqueId()) && wolf.getOwner() instanceof Player owner) heal(owner, Math.min(1, event.getFinalDamage() * .15));
    }

    @EventHandler
    public void summonedDeath(EntityDeathEvent event) {
        UUID uid = event.getEntity().getUniqueId();
        if (wardenGuards.remove(uid) != null || spiritWolves.remove(uid) || activeMirrorClones.remove(uid) != null) { event.getDrops().clear(); event.setDroppedExp(0); }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTsarHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        if (!projectile.getPersistentDataContainer().has(tsarArrowKey, PersistentDataType.BYTE)) return;
        projectile.getPersistentDataContainer().remove(tsarArrowKey);
        Location loc = projectile.getLocation();
        Entity owner = projectile.getShooter() instanceof Entity e ? e : null;
        projectile.remove();
        loc.getWorld().createExplosion(loc, 12f, false, true, owner);
    }

    private void tickDot2States() {
        long now = System.currentTimeMillis();
        activeSilenceZones.removeIf(s -> s.expireAt < now);
        activeSonicSpheres.removeIf(s -> s.expireAt < now);
        activeSwampTraps.removeIf(s -> { if (s.expireAt >= now) return false; restoreSwampVisuals(s); return true; });
        activePrisons.entrySet().removeIf(entry -> {
            Entity entity = Bukkit.getEntity(entry.getKey());
            if (entry.getValue().expireAt < now || !(entity instanceof LivingEntity e) || e.isDead()) return true;
            e.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 35, 0));
            fx(entry.getValue().center, Particle.SOUL, 8); return false;
        });
        for (var entry : new ArrayList<>(medusaAuraUntil.entrySet())) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p == null || entry.getValue() < now) { medusaAuraUntil.remove(entry.getKey()); continue; }
            for (LivingEntity e : around(p, p.getLocation(), 10)) {
                Vector dir = normal(p.getEyeLocation().toVector().subtract(e.getEyeLocation().toVector()));
                if (e.getEyeLocation().getDirection().dot(dir) > .86 && e.hasLineOfSight(p)) {
                    petrifiedUntil.put(e.getUniqueId(), now + 2000);
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 4));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 40, 3));
                }
            }
        }
        for (var entry : new ArrayList<>(bloodDebts.entrySet())) {
            BloodDebtData debt = entry.getValue();
            Entity raw = Bukkit.getEntity(entry.getKey());
            Player owner = Bukkit.getPlayer(debt.casterUuid);
            if (!(raw instanceof LivingEntity e) || e.isDead() || owner == null) { bloodDebts.remove(entry.getKey()); continue; }
            if (debt.expireAt <= now || !near(e.getLocation(), debt.startLoc, 18)) {
                bloodDebts.remove(entry.getKey());
                hits.fixed(owner, 6).hit(e, debt.accumulated * 1.15);
                fx(e.getEyeLocation(), Particle.CRIMSON_SPORE, 20);
            }
        }
        activeMeteorChains.removeIf(link -> {
            Entity a = Bukkit.getEntity(link.a), b = Bukkit.getEntity(link.b);
            if (link.expireAt < now || a == null || b == null || !a.getWorld().equals(b.getWorld())) return true;
            Vector d = b.getLocation().toVector().subtract(a.getLocation().toVector());
            if (d.lengthSquared() > 36) { Vector pull = normal(d).multiply(.55); a.setVelocity(pull); b.setVelocity(pull.clone().multiply(-1)); }
            return false;
        });
        activeMirrorClones.entrySet().removeIf(entry -> {
            Entity e = Bukkit.getEntity(entry.getKey());
            if (e == null || !e.isValid()) return true;
            if (entry.getValue().expireAt < now) { e.remove(); return true; }
            return false;
        });
        for (var entry : new ArrayList<>(parasiteHosts.entrySet())) {
            Player p = Bukkit.getPlayer(entry.getKey());
            Entity e = Bukkit.getEntity(entry.getValue());
            if (p == null || !(e instanceof LivingEntity le) || !e.equals(p.getVehicle())) { parasiteHosts.remove(entry.getKey()); continue; }
            hits.fixed(p, 1).hit(le, 1); heal(p, .5);
            le.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 30, 0));
        }
        for (UUID id : activeHorses.values()) {
            Entity e = Bukkit.getEntity(id);
            if (e instanceof Horse h && h.isInWater()) h.setVelocity(h.getVelocity().setY(.35));
        }
        immobilizedUntil.values().removeIf(v -> v < now);
        thaiCucUntil.values().removeIf(v -> v < now);
        petrifiedUntil.values().removeIf(v -> v < now);
        silenceUntil.values().removeIf(v -> v < now);
        skillProtection.values().removeIf(v -> v < now);
        aoAnhInvulnUntil.values().removeIf(v -> v < now);
        pendingSkillReplace.values().removeIf(v -> v < now);
        pendingChainHits.values().removeIf(v -> v.expireAt < now);
        copiedSkills.values().removeIf(v -> v.expireAt < now);
        timeAnchors.values().removeIf(v -> v.expireAt < now);
        longNoExpire.entrySet().removeIf(e -> { if (e.getValue() >= now) return false; longNoStacks.remove(e.getKey()); return true; });
        aoAnhExpire.entrySet().removeIf(e -> { if (e.getValue() >= now) return false; aoAnhStacks.remove(e.getKey()); return true; });
        cooldowns.values().forEach(map -> map.values().removeIf(v -> v < now));
        cooldowns.values().removeIf(Map::isEmpty);
        externalClocks.values().forEach(map -> map.values().removeIf(v -> v < now));
        hits.cleanup();
    }

    private final Set<UUID> forcing = new HashSet<>();

    public void forceTriggerAllActiveSkills(Player p, LivingEntity target) {
        UUID uid = p.getUniqueId();
        if (!forcing.add(uid)) return;
        try {
            List<ItemStack> equipped = new ArrayList<>();
            equipped.add(p.getInventory().getItemInMainHand());
            equipped.addAll(Arrays.asList(p.getInventory().getArmorContents()));
            for (ItemStack item : equipped) {
                for (var entry : getItemEnchants(item).entrySet()) {
                    CustomEnchant ce = getEnchant(entry.getKey());
                    if (ce == null || !ce.isActiveSkill() || isForbiddenEnchant(ce.getId()) || Expansion150.owns(ce) || ce.getActions().isEmpty()) continue;
                    if (checkAndSetCooldown(uid, ce.getId(), ce.getCooldown())) executeActions(p, target, item, ce, entry.getValue(), 0);
                    break;
                }
            }
        } finally { forcing.remove(uid); }
    }
}

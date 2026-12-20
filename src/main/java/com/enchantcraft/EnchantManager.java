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
import java.util.concurrent.ThreadLocalRandom;

public class EnchantManager implements Listener {

    private final EnchantCraftPlugin plugin;
    private final Map<String, CustomEnchant> enchants = new LinkedHashMap<>();
    private final Map<String, RandomTierConfig> randomTiers = new LinkedHashMap<>();
    private final Map<String, String> enchantToTierMap = new HashMap<>();
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, Integer> selectedRollCount = new HashMap<>();

    private final Set<UUID> activeClouds = new HashSet<>();
    private final Set<UUID> noFallTemp = new HashSet<>();
    private final Set<UUID> veinMiningLock = new HashSet<>();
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
        this.plugin = plugin;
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
        enchants.clear();
        randomTiers.clear();
        enchantToTierMap.clear();

        File file = new File(plugin.getDataFolder(), "enchants.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection enchSec = cfg.getConfigurationSection("enchants");
        if (enchSec != null) {
            for (String key : enchSec.getKeys(false)) {
                ConfigurationSection s = enchSec.getConfigurationSection(key);
                if (s == null) continue;
                enchants.put(key.toLowerCase(), new CustomEnchant(
                        key.toLowerCase(),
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
                tier.id = key.toLowerCase();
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
                            enchantToTierMap.put(poolEntry.toLowerCase(), tier.id);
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
        String tierId = enchantToTierMap.getOrDefault(enchantId.toLowerCase(), "thuong");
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
        return enchants.get(id.toLowerCase());
    }

    public Collection<CustomEnchant> getAllEnchants() {
        return enchants.values();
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
        return raw.split(":");
    }

    public boolean isInLifeDeathArena(UUID playerUuid) {
        for (LifeDeathArena arena : activeArenas) {
            if (arena.involves(playerUuid)) return true;
        }
        return false;
    }

    public void cleanupOnDisable() {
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
            book.setItemMeta(meta);
        }
        return book;
    }

    public Map<String, Integer> getItemEnchants(ItemStack item) {
        Map<String, Integer> map = new LinkedHashMap<>();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return map;
        String raw = item.getItemMeta().getPersistentDataContainer().get(itemEnchantsKey, PersistentDataType.STRING);
        if (raw == null || raw.isEmpty()) return map;
        for (String pair : raw.split(";")) {
            String[] parts = pair.split(":");
            if (parts.length == 2) {
                map.put(parts[0], parseInt(parts[1], 1));
            }
        }
        return map;
    }

    public int countCustomEnchants(ItemStack item) {
        return getItemEnchants(item).size();
    }

    public int getEnchantLevel(ItemStack item, String id) {
        return getItemEnchants(item).getOrDefault(id.toLowerCase(), 0);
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
                    lore.add("§4[Cấm Kỵ] §c§l" + ce.getDisplayName() + " " + toRoman(e.getValue()));
                } else {
                    lore.add("§7[EC] §d" + ce.getDisplayName() + " " + toRoman(e.getValue()));
                }
            }
        }
        meta.setLore(lore);

        if (!map.isEmpty() && meta.getEnchants().isEmpty()) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }

        if (map.containsKey("kiem_than")) {
            meta.setUnbreakable(true);
        } else if (meta.isUnbreakable() && !map.isEmpty()) {
            meta.setUnbreakable(false);
        }

        item.setItemMeta(meta);
    }

    public void removeEnchant(ItemStack item, String id) {
        Map<String, Integer> map = getItemEnchants(item);
        map.remove(id.toLowerCase());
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

    @EventHandler(priority = EventPriority.HIGH)
    public void onApplyBookInInventory(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack cursor = event.getCursor();
        ItemStack target = event.getCurrentItem();

        if (cursor == null || cursor.getType() != Material.ENCHANTED_BOOK || !cursor.hasItemMeta()) return;
        if (target == null || target.getType().isAir() || target.getType() == Material.ENCHANTED_BOOK) return;

        String rawData = cursor.getItemMeta().getPersistentDataContainer().get(bookDataKey, PersistentDataType.STRING);
        if (rawData == null || !rawData.contains(":")) return;

        String[] split = rawData.split(":");
        String id = split[0];
        int bookLevel = parseInt(split[1], 1);
        CustomEnchant ce = getEnchant(id);
        if (ce == null) return;

        event.setCancelled(true);

        boolean forbidden = isForbiddenEnchant(id);
        if (forbidden && !player.isOp() && !player.hasPermission("enchantcraft.admin") && !plugin.getForbiddenManager().canHoldForbidden(player, id)) {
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
                String key = player.getUniqueId() + ":" + id + ":" + target.getType().name();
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
        } else if (roll < 0.80) {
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

            actualRolls++;
            if (isForbiddenEnchant(rolledId)) {
                plugin.getForbiddenManager().claimForbidden(player, rolledId);
            }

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
                    tierKeys.add(parts[1].toLowerCase());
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
            if (enchants.containsKey(id.toLowerCase())) {
                validPool.add(id.toLowerCase());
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
                        gaiaMaxBonus = Math.max(gaiaMaxBonus, 6 + lvl * 2);
                    }
                    if (ce.getId().equals("cuu_ngu_chi_ton")) {
                        cuuNguMaxBonus = Math.max(cuuNguMaxBonus, 4 + lvl * 2);
                    }

                    if (!ce.getTrigger().equals("PASSIVE")) continue;
                    if (!checkAndSetCooldown(uuid, ce.getId(), ce.getCooldown())) continue;
                    if (ThreadLocalRandom.current().nextDouble() > ce.getChance()) continue;

                    executeActions(player, null, item, ce, lvl, 0);
                }
            }

            for (LifeDeathArena arena : activeArenas) {
                if (arena.casterUuid.equals(uuid)) {
                    for (PotionEffect pe : new ArrayList<>(player.getActivePotionEffects())) {
                        if (isPositivePotion(pe.getType()) && pe.getAmplifier() < 4) {
                            player.addPotionEffect(new PotionEffect(pe.getType(), pe.getDuration(), pe.getAmplifier() + 1, pe.isAmbient(), pe.hasParticles()));
                        }
                    }
                }
            }

            applyMaxHealthModifier(player, gaiaHealthKey, gaiaMaxBonus);
            applyMaxHealthModifier(player, cuuNguHealthKey, cuuNguMaxBonus);
        }

        tickDot2States();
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
                    if (checkAndSetCooldown(player.getUniqueId(), ce.getId(), ce.getCooldown())) {
                        executeActions(player, null, hand, ce, 1, 0);
                    }
                }
            }

            int chuTuocLvl = getEnchantLevel(hand, "chu_tuoc");
            if (chuTuocLvl > 0 && checkAndSetCooldown(player.getUniqueId(), "chu_tuoc_orb", Math.max(2, 6 - chuTuocLvl))) {
                launchChuTuocFireballs(player, chuTuocLvl);
            }
            triggerSonicSphereCheck(player);
            return;
        }

        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        boolean sneaking = player.isSneaking();

        if (sneaking) {
            int sinhTuLvl = getEnchantLevel(hand, "sinh_tu");
            if (sinhTuLvl > 0) {
                CustomEnchant ce = getEnchant("sinh_tu");
                if (ce != null && checkAndSetCooldown(player.getUniqueId(), ce.getId(), ce.getCooldown())) {
                    if (!triggerSinhTuDomain(player)) {
                        cooldowns.getOrDefault(player.getUniqueId(), Map.of()).remove(ce.getId());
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
                if (id.equals("vu_dieu_nguyen_tu") || id.equals("sinh_tu")) continue;

                CustomEnchant ce = getEnchant(id);
                if (ce == null) continue;
                int lvl = entry.getValue();

                if (sneaking && ce.getTrigger().equals("SNEAK_INTERACT")) {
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
                } else if (!sneaking && ce.getTrigger().equals("INTERACT")) {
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

        if (!sneaking) {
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
        UUID uuid = player.getUniqueId();

        for (ItemStack armor : player.getInventory().getArmorContents()) {
            Map<String, Integer> map = getItemEnchants(armor);
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                CustomEnchant ce = getEnchant(entry.getKey());
                if (ce == null || !ce.getTrigger().equals("SNEAK")) continue;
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

        int hvLvl = getMaxArmorEnchantLevel(player, "huyen_vu");
        if (hvLvl > 0 && checkAndSetCooldown(uuid, "huyen_vu_shield", 15)) {
            int ticks = (3 + hvLvl) * 20;
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, 4));
            player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 25, 0.6, 0.8, 0.6, 0.1);
            player.playSound(player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.7f);
            player.sendActionBar(Component.text("❖ [Huyền Vũ] Kết Giới Quy Giáp (" + (3 + hvLvl) + "s)", NamedTextColor.DARK_AQUA, TextDecoration.BOLD));
        }

        int klLvl = getMaxArmorEnchantLevel(player, "ky_lan");
        if (klLvl > 0 && checkAndSetCooldown(uuid, "ky_lan_bless", 15)) {
            player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1.5, 0), 15, 2.0, 0.5, 2.0, 0);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.5f);
            for (Entity e : player.getNearbyEntities(6.0, 4.0, 6.0)) {
                if (e instanceof Player ally) {
                    AttributeInstance attr = ally.getAttribute(Attribute.MAX_HEALTH);
                    double max = attr != null ? attr.getValue() : 20.0;
                    ally.setHealth(Math.min(max, ally.getHealth() + 4.0 + klLvl * 2.0));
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
                if (cdvLvl > 0 && checkAndSetCooldown(uuid, "can_dau_van", 15)) {
                    activateSomersaultCloud(player, cdvLvl);
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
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
                double reduction = Math.min(0.85, hits * 0.17);
                event.setDamage(event.getDamage() * (1.0 - reduction));
            }
            data.adaptHits.put(causeKey, Math.min(5, hits + 1));
            warden.getWorld().spawnParticle(Particle.WAX_ON, warden.getLocation().add(0, 3.0, 0), 12, 0.4, 0.2, 0.4, 0);
            Player owner = Bukkit.getPlayer(data.ownerUuid);
            if (owner != null && owner.isOnline()) {
                int pct = Math.min(85, (hits + 1) * 17);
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
            if (tnLvl > 0 && ThreadLocalRandom.current().nextDouble() < (0.15 + tnLvl * 0.05)) {
                event.setDamage(event.getDamage() * 1.5);
                victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, 1.2, 0), 15, 0.3, 0.3, 0.3, 0.1);
                player.sendActionBar(Component.text("◉ [Thiên Nhãn] Chí Mạng x1.5!", NamedTextColor.GOLD));
            }

            for (Map.Entry<String, Integer> entry : attackEnchants.entrySet()) {
                CustomEnchant ce = getEnchant(entry.getKey());
                if (ce == null || !ce.getTrigger().equals("ATTACK")) continue;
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
                    if (ce == null || !ce.getTrigger().equals("DEFEND")) continue;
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
                if (ce == null || !ce.getTrigger().equals("FATAL_DAMAGE")) continue;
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
            CustomEnchant ce = getEnchant(entry.getKey());
            if (ce == null || !ce.getTrigger().equals("MINE")) continue;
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

    @EventHandler
    public void onEntityShootBow(EntityShootBowEvent event) {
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
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.2f, 0.6f);
                player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.2f, 0.8f);
                Bukkit.broadcast(Component.text("☢ [Sa Hoàng] ", NamedTextColor.DARK_RED, TextDecoration.BOLD)
                        .append(Component.text(player.getName() + " đã khai hỏa mũi tên tận thế!", NamedTextColor.RED)));
            }
        }

        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            CustomEnchant ce = getEnchant(entry.getKey());
            if (ce == null || !ce.getTrigger().equals("SHOOT")) continue;
            int lvl = entry.getValue();
            if (!checkAndSetCooldown(player.getUniqueId(), ce.getId(), ce.getCooldown())) continue;
            if (ThreadLocalRandom.current().nextDouble() > ce.getChance()) continue;

            for (String act : ce.getActions()) {
                if (act.startsWith("MULTI_SHOT:")) {
                    int extraArrows = parseInt(act.split(":")[1], 2) + (lvl - 1);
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
        if (event.getInventory().getType() == InventoryType.CRAFTING || event.getInventory().getType() == InventoryType.PLAYER) {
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
            String cmd = parts[0].toUpperCase();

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
                case "BOC_PHA_SLAM" -> triggerBocPhaSlam(actor, level);
                case "BACH_LONG_MA" -> summonBachLongMa(actor, level);

                case "HEAL" -> {
                    double amount = parseDouble(parts[1], 2.0) * (1.0 + (level - 1) * 0.25);
                    AttributeInstance attr = actor.getAttribute(Attribute.MAX_HEALTH);
                    double max = attr != null ? attr.getValue() : 20.0;
                    actor.setHealth(Math.min(max, actor.getHealth() + amount));
                }
                case "LIFESTEAL" -> {
                    double pct = parseDouble(parts[1], 0.25) * (1.0 + (level - 1) * 0.15);
                    AttributeInstance attr = actor.getAttribute(Attribute.MAX_HEALTH);
                    double max = attr != null ? attr.getValue() : 20.0;
                    actor.setHealth(Math.min(max, actor.getHealth() + baseDamage * pct));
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
                        for (PotionEffect pe : new ArrayList<>(target.getActivePotionEffects())) {
                            target.removePotionEffect(pe.getType());
                        }
                    }
                }
                case "EXECUTE" -> {
                    if (target != null && !target.isDead()) {
                        double threshold = parseDouble(parts[1], 0.15) + (level - 1) * 0.04;
                        AttributeInstance attr = target.getAttribute(Attribute.MAX_HEALTH);
                        double max = attr != null ? attr.getValue() : 20.0;
                        if (target.getHealth() / max <= threshold) {
                            target.getWorld().strikeLightningEffect(target.getLocation());
                            target.setHealth(0);
                            actor.sendActionBar(Component.text("☠ [Trảm Hồn] Kết liễu tức tử!", NamedTextColor.DARK_RED, TextDecoration.BOLD));
                        }
                    }
                }
                case "POTION_SELF" -> {
                    PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(parts[1].toLowerCase()));
                    if (type != null) {
                        int amp = Math.max(0, parseInt(parts[2], 1) - 1 + (level > 1 && ce.getMaxLevel() > 1 ? (level - 1) / 2 : 0));
                        int dur = parseInt(parts[3], 100);
                        actor.addPotionEffect(new PotionEffect(type, dur, amp, true, false));
                    }
                }
                case "POTION_TARGET" -> {
                    if (target != null) {
                        PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(parts[1].toLowerCase()));
                        if (type != null) {
                            int amp = Math.max(0, parseInt(parts[2], 1) - 1 + (level - 1) / 2);
                            int dur = parseInt(parts[3], 60) + (level - 1) * 15;
                            target.addPotionEffect(new PotionEffect(type, dur, amp));
                        }
                    }
                }
                case "WATER_BUFF" -> {
                    if (actor.isInWater() || actor.getWorld().hasStorm()) {
                        PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(parts[1].toLowerCase()));
                        if (type != null) {
                            int amp = Math.max(0, parseInt(parts[2], 1) - 1 + (level - 1) / 2);
                            actor.addPotionEffect(new PotionEffect(type, parseInt(parts[3], 80), amp, true, false));
                        }
                    }
                }
                case "UNDERGROUND_BUFF" -> {
                    int maxY = parseInt(parts[1], 50);
                    if (actor.getLocation().getY() <= maxY) {
                        PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(parts[2].toLowerCase()));
                        if (type != null) {
                            int amp = Math.max(0, parseInt(parts[3], 1) - 1 + (level - 1) / 2);
                            actor.addPotionEffect(new PotionEffect(type, parseInt(parts[4], 80), amp, true, false));
                        }
                    }
                }
                case "LIGHTNING_EFFECT" -> {
                    if (target != null) target.getWorld().strikeLightningEffect(target.getLocation());
                }
                case "CLEAVE" -> {
                    double rad = parseDouble(parts[1], 3.5) + (level - 1) * 0.5;
                    double dmg = parseDouble(parts[2], 4.0) + (level - 1) * 1.5;
                    for (Entity e : actor.getNearbyEntities(rad, 2.5, rad)) {
                        if (e instanceof LivingEntity le && le != actor && le != target && !(le instanceof ArmorStand)) {
                            dealTrueDamage(actor, le, dmg);
                        }
                    }
                }
                case "SAFE_EXPLODE" -> {
                    Location loc = target != null ? target.getLocation() : actor.getLocation();
                    double rad = parseDouble(parts[1], 2.5) + (level - 1) * 0.4;
                    double dmg = parseDouble(parts[2], 4.0) + (level - 1) * 1.5;
                    loc.getWorld().spawnParticle(Particle.EXPLOSION, loc, 2);
                    loc.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.2f);
                    for (Entity e : loc.getWorld().getNearbyEntities(loc, rad, rad, rad)) {
                        if (e instanceof LivingEntity le && le != actor && !(le instanceof ArmorStand)) {
                            dealTrueDamage(actor, le, dmg);
                            Vector push = le.getLocation().toVector().subtract(loc.toVector());
                            if (push.lengthSquared() < 0.01) push = new Vector(0, 1, 0);
                            le.setVelocity(push.normalize().multiply(0.9).setY(0.4));
                        }
                    }
                }
                case "REPAIR" -> {
                    int amt = parseInt(parts[1], 2) * level;
                    if (item != null && item.getItemMeta() instanceof Damageable dmgMeta && dmgMeta.hasDamage()) {
                        dmgMeta.setDamage(Math.max(0, dmgMeta.getDamage() - amt));
                        item.setItemMeta(dmgMeta);
                    }
                }
                case "REFLECT_DAMAGE" -> {
                    if (target != null && target != actor && !damageRecursionGuard.contains(actor.getUniqueId())) {
                        double pct = parseDouble(parts[1], 0.50) + (level - 1) * 0.10;
                        damageRecursionGuard.add(actor.getUniqueId());
                        try {
                            target.damage(baseDamage * pct, actor);
                        } finally {
                            damageRecursionGuard.remove(actor.getUniqueId());
                        }
                    }
                }
                case "FREEZE" -> {
                    if (target != null) target.setFreezeTicks(parseInt(parts[1], 140) + level * 20);
                }
                case "SCAN_GLOW" -> {
                    double rad = parseDouble(parts[1], 20.0) + level * 5.0;
                    int dur = parseInt(parts[2], 80);
                    for (Entity e : actor.getNearbyEntities(rad, rad, rad)) {
                        if (e instanceof LivingEntity le && le != actor && !(le instanceof ArmorStand)) {
                            le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, dur, 0, true, false));
                        }
                    }
                }
                case "FEED" -> {
                    actor.setFoodLevel(Math.min(20, actor.getFoodLevel() + parseInt(parts[1], 2)));
                    actor.setSaturation(Math.min(20f, actor.getSaturation() + (float) parseDouble(parts[2], 2.0)));
                }
                case "BLINK" -> {
                    double dist = parseDouble(parts[1], 10.0) + (level - 1) * 3.0;
                    Location dest = findSafeBlinkLocation(actor, dist);
                    actor.getWorld().spawnParticle(Particle.PORTAL, actor.getLocation().add(0, 1, 0), 25, 0.4, 0.5, 0.4, 0.1);
                    actor.teleport(dest);
                    actor.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.2f);
                }
                case "DASH" -> {
                    double power = parseDouble(parts[1], 1.7) + (level - 1) * 0.35;
                    Vector dir = actor.getLocation().getDirection().setY(0.25).normalize().multiply(power);
                    actor.setVelocity(dir);
                    noFallTemp.add(actor.getUniqueId());
                }
                case "FIRE_AURA" -> {
                    double rad = parseDouble(parts[1], 3.0) + (level - 1) * 0.6;
                    int fireTicks = parseInt(parts[2], 60);
                    double dmg = parseDouble(parts[3], 1.0) + (level - 1) * 0.5;
                    actor.getWorld().spawnParticle(Particle.FLAME, actor.getLocation().add(0, 0.5, 0), 15, rad * 0.5, 0.2, rad * 0.5, 0.02);
                    for (Entity e : actor.getNearbyEntities(rad, 2.0, rad)) {
                        if (e instanceof LivingEntity le && le != actor && !(le instanceof ArmorStand)) {
                            le.setFireTicks(fireTicks);
                            dealTrueDamage(actor, le, dmg);
                        }
                    }
                }
                case "SONIC_BOOM" -> {
                    if (target != null && !target.isDead()) {
                        double dmg = parseDouble(parts[1], 6.0) + (level - 1) * 2.0;
                        Location start = actor.getEyeLocation();
                        Location end = target.getEyeLocation();
                        Vector step = end.toVector().subtract(start.toVector());
                        double len = step.length();
                        if (len > 0.01) {
                            step.normalize();
                            for (double d = 0; d < len; d += 0.6) {
                                start.getWorld().spawnParticle(Particle.SONIC_BOOM, start.clone().add(step.clone().multiply(d)), 1);
                            }
                        }
                        actor.getWorld().playSound(actor.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 1.0f);
                        dealTrueDamage(actor, target, dmg);
                    }
                }
                case "TELEPORT_BEHIND" -> {
                    double range = parseDouble(parts[1], 8.0) + (level - 1) * 3.0;
                    LivingEntity aim = findTargetInSight(actor, range);
                    if (aim != null) {
                        Location behind = aim.getLocation().subtract(aim.getLocation().getDirection().setY(0).normalize().multiply(1.5));
                        behind.setY(aim.getLocation().getY());
                        behind.setDirection(aim.getLocation().toVector().subtract(behind.toVector()));
                        actor.teleport(behind);
                        actor.playSound(behind, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.3f);
                    }
                }
                case "STEAL_XP" -> {
                    if (target instanceof Player victimPlayer) {
                        int steal = parseInt(parts[1], 15) * level;
                        int actual = Math.min(victimPlayer.getTotalExperience(), steal);
                        if (actual > 0) {
                            victimPlayer.giveExp(-actual);
                            actor.giveExp(actual);
                        }
                    }
                }
                case "DRAGON_BREATH" -> {
                    int dur = parseInt(parts[1], 80) + (level - 1) * 20;
                    Location loc = actor.getTargetBlockExact(20) != null
                            ? actor.getTargetBlockExact(20).getLocation().add(0, 1, 0)
                            : actor.getLocation().add(actor.getLocation().getDirection().multiply(6));
                    AreaEffectCloud cloud = (AreaEffectCloud) loc.getWorld().spawnEntity(loc, EntityType.AREA_EFFECT_CLOUD);
                    cloud.setParticle(Particle.DRAGON_BREATH);
                    cloud.setRadius(3.0f + level * 0.5f);
                    cloud.setDuration(dur);
                    cloud.setSource(actor);
                    cloud.addCustomEffect(new PotionEffect(PotionEffectType.INSTANT_DAMAGE, 1, 0), true);
                }
                case "SWAP_POS" -> {
                    if (target != null && target != actor && !isInLifeDeathArena(actor.getUniqueId()) && !isInLifeDeathArena(target.getUniqueId())) {
                        Location locA = actor.getLocation().clone();
                        Location locB = target.getLocation().clone();
                        actor.teleport(locB);
                        target.teleport(locA);
                        target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
                        actor.playSound(locB, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.0f, 1.0f);
                    }
                }
                case "STEAL_ITEM" -> {
                    if (target instanceof Player victimPlayer) {
                        PlayerInventory inv = victimPlayer.getInventory();
                        List<Integer> slots = new ArrayList<>();
                        for (int i = 0; i < 36; i++) {
                            ItemStack st = inv.getItem(i);
                            if (st != null && !st.getType().isAir() && getEnchantLevel(st, "lien_ket") == 0) {
                                slots.add(i);
                            }
                        }
                        if (!slots.isEmpty()) {
                            int chosen = slots.get(ThreadLocalRandom.current().nextInt(slots.size()));
                            ItemStack stolen = inv.getItem(chosen).clone();
                            inv.setItem(chosen, null);
                            HashMap<Integer, ItemStack> overflow = actor.getInventory().addItem(stolen);
                            for (ItemStack left : overflow.values()) {
                                actor.getWorld().dropItemNaturally(actor.getLocation(), left);
                            }
                            actor.sendMessage("§e[Kẻ Trộm] Bạn vừa cuỗm được §f" + stolen.getType().name() + " §etừ túi của §c" + victimPlayer.getName() + "§e!");
                        }
                    }
                }
                case "BLACK_HOLE" -> {
                    Location center = target != null ? target.getLocation() : actor.getLocation().add(actor.getLocation().getDirection().multiply(8));
                    double rad = parseDouble(parts[1], 6.0) + (level - 1) * 1.0;
                    int sec = parseInt(parts[2], 3) + (level - 1);
                    spawnBlackHole(actor, center, rad, sec);
                }
                case "OCEAN_EYES" -> {
                    if (actor.isInWater() || actor.getWorld().hasStorm()) {
                        actor.addPotionEffect(new PotionEffect(PotionEffectType.CONDUIT_POWER, 80, level - 1, true, false));
                        for (Entity e : actor.getNearbyEntities(6.0 + level * 2.0, 6.0, 6.0 + level * 2.0)) {
                            if (e instanceof Monster m) {
                                m.getWorld().spawnParticle(Particle.BUBBLE_POP, m.getLocation().add(0, 1, 0), 10);
                                dealTrueDamage(actor, m, 3.0 + level);
                            }
                        }
                    }
                }
                case "REVIVE" -> {
                    double pct = parseDouble(parts[1], 0.50);
                    AttributeInstance attr = actor.getAttribute(Attribute.MAX_HEALTH);
                    double max = attr != null ? attr.getValue() : 20.0;
                    actor.setHealth(Math.max(2.0, max * pct));
                    actor.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, actor.getLocation().add(0, 1, 0), 50, 0.6, 0.8, 0.6, 0.2);
                    actor.playSound(actor.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
                }
                case "PHOENIX_SHOCKWAVE" -> {
                    double rad = parseDouble(parts[1], 10.0);
                    double dmg = parseDouble(parts[2], 12.0);
                    actor.getWorld().spawnParticle(Particle.FLAME, actor.getLocation().add(0, 1, 0), 80, rad * 0.4, 0.5, rad * 0.4, 0.15);
                    for (Entity e : actor.getNearbyEntities(rad, 5.0, rad)) {
                        if (e instanceof LivingEntity le && le != actor && !(le instanceof ArmorStand)) {
                            le.setFireTicks(100);
                            dealTrueDamage(actor, le, dmg);
                            Vector push = le.getLocation().toVector().subtract(actor.getLocation().toVector());
                            if (push.lengthSquared() < 0.01) push = new Vector(0, 1, 0);
                            le.setVelocity(push.normalize().multiply(1.8).setY(0.6));
                        }
                    }
                }
                case "SWORD_BARRAGE" -> launchSwordBarrage(actor, level);
                case "BACH_HO_DASH_CLEAVE" -> {
                    Vector dir = actor.getLocation().getDirection().setY(0.15).normalize().multiply(1.1 + level * 0.2);
                    actor.setVelocity(dir);
                    actor.getWorld().spawnParticle(Particle.SWEEP_ATTACK, actor.getLocation().add(0, 1, 0), 5, 1.2, 0.4, 1.2, 0);
                    for (Entity e : actor.getNearbyEntities(3.5, 2.0, 3.5)) {
                        if (e instanceof LivingEntity le && le != actor && !(le instanceof ArmorStand)) {
                            dealTrueDamage(actor, le, 3.0 + level * 1.5);
                        }
                    }
                }
                case "CLEANSE" -> {
                    for (PotionEffect pe : new ArrayList<>(actor.getActivePotionEffects())) {
                        PotionEffectType t = pe.getType();
                        if (t.equals(PotionEffectType.POISON) || t.equals(PotionEffectType.WITHER)
                                || t.equals(PotionEffectType.SLOWNESS) || t.equals(PotionEffectType.WEAKNESS)
                                || t.equals(PotionEffectType.BLINDNESS) || t.equals(PotionEffectType.NAUSEA)
                                || t.equals(PotionEffectType.MINING_FATIGUE) || t.equals(PotionEffectType.HUNGER)) {
                            actor.removePotionEffect(t);
                        }
                    }
                }
                case "BOOST_BUFFS" -> {
                    for (PotionEffect pe : new ArrayList<>(actor.getActivePotionEffects())) {
                        if (pe.getAmplifier() < 3) {
                            actor.addPotionEffect(new PotionEffect(pe.getType(), pe.getDuration(), pe.getAmplifier() + 1, pe.isAmbient(), pe.hasParticles()));
                        }
                    }
                }
                case "DINH_THAN_THUAT" -> {
                    LivingEntity aim = findTargetInSight(actor, getLockOnRange(actor));
                    if (aim != null) {
                        int sec = parseInt(parts[1], 3) + (level - 1);
                        immobilizedUntil.put(aim.getUniqueId(), System.currentTimeMillis() + sec * 1000L);
                        aim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, sec * 20, 10));
                        aim.getWorld().spawnParticle(Particle.END_ROD, aim.getLocation().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.02);
                        actor.playSound(actor.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.5f);
                        actor.sendActionBar(Component.text("⛓ [Định Thân Thuật] Khóa cứng mục tiêu trong " + sec + "s!", NamedTextColor.GOLD, TextDecoration.BOLD));
                    }
                }
                case "THIEN_NHAN_SCAN" -> {
                    LivingEntity aim = findTargetInSight(actor, 50.0);
                    if (aim != null) {
                        aim.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 40, 0, true, false));
                        actor.sendActionBar(Component.text("◉ [Thiên Nhãn] " + aim.getName() + " | Máu: " + String.format("%.1f", aim.getHealth()), NamedTextColor.GOLD));
                    }
                }
                case "THUONG_KHUNG_SLASH" -> launchThuongKhungSlash(actor, level);
                case "CAN_MON_GATE" -> triggerCanMonGate(actor, level);
                case "TUNNEL_1X2" -> drillTunnel1x2(actor, parseInt(parts[1], 5) + level * 2);
                case "AQUA_CURSE" -> {
                    if (actor.isInWater()) {
                        actor.addPotionEffect(new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 60, 2, true, false));
                    } else {
                        actor.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, true, false));
                    }
                }
                case "SELF_DAMAGE" -> actor.damage(parseDouble(parts[1], 3.0));
                case "FAKE_DURABILITY" -> {
                    if (item != null && item.getItemMeta() instanceof Damageable dmgMeta) {
                        dmgMeta.setDamage(dmgMeta.getDamage() + 25);
                        item.setItemMeta(dmgMeta);
                        if (ThreadLocalRandom.current().nextDouble() < 0.02) {
                            item.setAmount(0);
                            actor.playSound(actor.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 0.8f);
                        }
                    }
                }
                case "BROKEN_LEG" -> {
                    if (ThreadLocalRandom.current().nextBoolean()) {
                        actor.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2));
                    } else {
                        actor.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 3));
                    }
                }
                case "SELF_DESTRUCT" -> {
                    if (item != null) {
                        item.setAmount(0);
                        actor.getWorld().spawnParticle(Particle.EXPLOSION, actor.getLocation().add(0, 1, 0), 2);
                        actor.playSound(actor.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.2f);
                        actor.sendMessage("§c💥 Món đồ Tự Hủy của bạn đã phát nổ tan tành!");
                    }
                }
                case "DROP_HAND" -> {
                    ItemStack drop = actor.getInventory().getItemInMainHand();
                    if (!drop.getType().isAir() && getEnchantLevel(drop, "lien_ket") == 0) {
                        actor.getInventory().setItemInMainHand(null);
                        actor.getWorld().dropItemNaturally(actor.getLocation(), drop);
                        actor.sendActionBar(Component.text("✖ Trượt tay làm rơi vũ khí!", NamedTextColor.RED));
                    }
                }
                case "SELF_LIGHTNING" -> actor.getWorld().strikeLightning(actor.getLocation());
                case "GHAST_SCREAM" -> {
                    actor.getWorld().playSound(actor.getLocation(), Sound.ENTITY_GHAST_SCREAM, 1.5f, 1.0f);
                    Bukkit.broadcast(Component.text("😱 [" + actor.getName() + "] CỨU TÔI VỚI! TÔI ĐANG BỊ ĐÁNH!", NamedTextColor.YELLOW));
                }
                case "INSTANT_DEATH" -> {
                    actor.sendMessage("§4☠ Lời nguyền Tự Die đã kích hoạt!");
                    actor.setHealth(0);
                }
                case "PULL_MOBS" -> {
                    double rad = parseDouble(parts[1], 12.0);
                    for (Entity e : actor.getNearbyEntities(rad, 6.0, rad)) {
                        if (e instanceof Monster m) {
                            Vector pull = actor.getLocation().toVector().subtract(m.getLocation().toVector()).normalize().multiply(1.1).setY(0.3);
                            m.setVelocity(pull);
                        }
                    }
                }
                case "RANDOM_TP" -> {
                    double rad = parseDouble(parts[1], 8.0);
                    double rx = (ThreadLocalRandom.current().nextDouble() * 2 - 1) * rad;
                    double rz = (ThreadLocalRandom.current().nextDouble() * 2 - 1) * rad;
                    Location dest = actor.getLocation().clone().add(rx, 0, rz);
                    dest.setY(dest.getWorld().getHighestBlockYAt(dest) + 1);
                    actor.teleport(dest);
                }
                case "SELF_IGNITE" -> actor.setFireTicks(parseInt(parts[1], 60));
                case "SOUND" -> {
                    try {
                        actor.playSound(actor.getLocation(), parts[1], 1.0f, 1.0f);
                    } catch (Exception ignored) {
                    }
                }
                case "PARTICLE" -> {
                    try {
                        Particle p = Particle.valueOf(parts[1].toUpperCase());
                        int cnt = parts.length > 2 ? parseInt(parts[2], 10) : 10;
                        Location loc = target != null ? target.getLocation().add(0, 1, 0) : actor.getLocation().add(0, 1, 0);
                        loc.getWorld().spawnParticle(p, loc, cnt, 0.4, 0.4, 0.4, 0.05);
                    } catch (Exception ignored) {
                    }
                }
                case "ACTIONBAR" -> {
                    if (parts.length > 1) {
                        String msg = String.join(":", Arrays.copyOfRange(parts, 1, parts.length));
                        actor.sendActionBar(LegacyComponentSerializer.legacyAmpersand().deserialize(msg));
                    }
                }
                case "SOUL_FORGE" -> trySoulForge(actor, item);
                case "SONIC_RESONANCE" -> triggerSonicResonance(actor, level);
                case "SWAMP_TRAP" -> triggerSwampTrap(actor, level);
                case "LONG_NO_PASSIVE" -> {
                    if (target != null) triggerLongNo(actor, target, level, baseDamage);
                }
                case "MIRROR_CLONE" -> triggerMirrorClone(actor, level);
                case "BLOOD_DEBT" -> {
                    if (target != null) triggerBloodDebt(actor, target, baseDamage);
                }
                case "METEOR_CHAIN" -> {
                    if (target != null) triggerMeteorChain(actor, target);
                }
                case "PARASITE_MOUNT" -> triggerParasiteMount(actor, level);
                case "WOLF_SOUL_PACK" -> triggerWolfSoulPack(actor, level);
                case "GRAVITY_FLIP" -> {
                    if (target != null) triggerGravityFlip(actor, target, level);
                }
                case "ETERNAL_PRISON" -> triggerEternalPrison(actor, level);
                case "MEDUSA_GAZE" -> triggerMedusaGaze(actor, level);
                case "SILENCE_ZONE" -> triggerSilenceZone(actor, level);
                case "MIRROR_SKILL" -> triggerMirrorSkill(actor);
                case "TIME_PARADOX" -> triggerTimeParadox(actor);
                case "ARBITER_SCALE" -> triggerArbiterScale(actor);
                case "SNIPER_SHOT", "TSAR_BOW_SHOT" -> {
                    // Được xử lý tại onEntityShootBow và ProjectileHitEvent
                }
            }
        }
    }

    // =========================================================================
    // CÁC KỸ NĂNG ĐẶC BIỆT & 5 SÁCH MỚI
    // =========================================================================

    private void triggerAtomicDance(Player caster, double radius, int count) {
        Location center = caster.getLocation();
        World world = center.getWorld();

        Bukkit.broadcast(Component.text("☢ [Cấm Kỵ] ", NamedTextColor.DARK_RED, TextDecoration.BOLD)
                .append(Component.text(caster.getName(), NamedTextColor.RED, TextDecoration.BOLD))
                .append(Component.text(" đã khai mở VŨ ĐIỆU NGUYÊN TỬ (" + count + " quả bom)!", NamedTextColor.DARK_RED)));

        world.playSound(center, Sound.ENTITY_WITHER_SPAWN, 1.5f, 0.6f);

        double spawnY = Math.min(world.getMaxHeight() - 5, center.getY() + 40.0);
        for (int i = 0; i < count; i++) {
            double angle = ThreadLocalRandom.current().nextDouble(0, Math.PI * 2);
            double dist = Math.sqrt(ThreadLocalRandom.current().nextDouble()) * radius;
            double x = center.getX() + Math.cos(angle) * dist;
            double z = center.getZ() + Math.sin(angle) * dist;

            Location spawnLoc = new Location(world, x, spawnY, z);
            TNTPrimed tnt = (TNTPrimed) world.spawnEntity(spawnLoc, EntityType.TNT);
            tnt.setFuseTicks(45); // Nổ 1 thể đồng loạt theo cấu hình
            tnt.setYield(12.0f); // Sức nổ x3 TNT thường (4.0f -> 12.0f)
            tnt.setIsIncendiary(false);
            tnt.setVelocity(new Vector(0, -0.45, 0));
            tnt.getPersistentDataContainer().set(atomicTntKey, PersistentDataType.STRING, caster.getUniqueId().toString());
        }
    }

    private void triggerCrescentSwordFormation(Player caster) {
        World world = caster.getWorld();
        world.playSound(caster.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 1.6f);
        caster.sendActionBar(Component.text("⚔ [Cấm Kỵ] VẠN KIẾM TRIỀU LAI!", NamedTextColor.GOLD, TextDecoration.BOLD));

        List<ItemDisplay> floatingSwords = new ArrayList<>();
        int numDisplaySwords = 10;

        for (int i = 0; i < numDisplaySwords; i++) {
            ItemDisplay display = (ItemDisplay) world.spawnEntity(caster.getLocation().add(0, 2.5, 0), EntityType.ITEM_DISPLAY);
            display.setItemStack(new ItemStack(Material.DIAMOND_SWORD));
            Transformation tf = display.getTransformation();
            tf.getScale().set(1.25f, 1.25f, 1.25f);
            tf.getLeftRotation().set(new AxisAngle4f((float) Math.PI, 0, 0, 1));
            display.setTransformation(tf);
            floatingSwords.add(display);
        }

        new BukkitRunnable() {
            int wave = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || wave >= 10) {
                    for (ItemDisplay d : floatingSwords) {
                        if (d.isValid()) d.remove();
                    }
                    cancel();
                    return;
                }

                Location base = caster.getLocation();
                Vector forward = base.getDirection().setY(0).normalize();
                Vector right = forward.clone().crossProduct(new Vector(0, 1, 0)).normalize();

                for (int i = 0; i < floatingSwords.size(); i++) {
                    ItemDisplay d = floatingSwords.get(i);
                    if (!d.isValid()) continue;
                    double angle = Math.PI * (i / (double) (numDisplaySwords - 1));
                    double sideOffset = Math.cos(angle) * 2.4;
                    double heightOffset = 1.6 + Math.sin(angle) * 2.0;

                    Location swordLoc = base.clone()
                            .subtract(forward.clone().multiply(1.1))
                            .add(right.clone().multiply(sideOffset))
                            .add(0, heightOffset, 0);
                    swordLoc.setDirection(caster.getLocation().getDirection());
                    d.teleport(swordLoc);
                }

                LivingEntity target = findTargetInSight(caster, getLockOnRange(caster));
                world.playSound(base, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.8f, 1.7f);

                for (int i = 0; i < 10; i++) {
                    ItemDisplay sourceSword = floatingSwords.get(i % floatingSwords.size());
                    Location start = sourceSword.isValid() ? sourceSword.getLocation() : caster.getEyeLocation();
                    Vector dir = target != null
                            ? target.getEyeLocation().toVector().subtract(start.toVector()).normalize()
                            : caster.getLocation().getDirection().add(new Vector(
                                    ThreadLocalRandom.current().nextDouble(-0.18, 0.18),
                                    ThreadLocalRandom.current().nextDouble(-0.12, 0.12),
                                    ThreadLocalRandom.current().nextDouble(-0.18, 0.18))).normalize();

                    launchHomingSwordBeam(caster, start, dir, target);
                }
                wave++;
            }
        }.runTaskTimer(plugin, 0L, 4L);
    }

    private void launchHomingSwordBeam(Player caster, Location start, Vector initialDir, LivingEntity lockedTarget) {
        new BukkitRunnable() {
            Location loc = start.clone();
            Vector dir = initialDir.clone();
            int steps = 0;

            @Override
            public void run() {
                if (steps++ > 35 || !caster.isOnline()) {
                    cancel();
                    return;
                }

                if (lockedTarget != null && lockedTarget.isValid() && !lockedTarget.isDead()) {
                    Vector desired = lockedTarget.getLocation().add(0, 1.0, 0).toVector().subtract(loc.toVector()).normalize();
                    dir = dir.multiply(0.72).add(desired.multiply(0.28)).normalize();
                }

                loc.add(dir.clone().multiply(1.4));
                loc.getWorld().spawnParticle(Particle.END_ROD, loc, 1, 0, 0, 0, 0);
                loc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, loc, 1, 0.05, 0.05, 0.05, 0);

                for (Entity e : loc.getWorld().getNearbyEntities(loc, 0.85, 0.85, 0.85)) {
                    if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand) && !le.isDead()) {
                        dealTrueDamage(caster, le, 0.45);
                        loc.getWorld().spawnParticle(Particle.CRIT, loc, 3, 0.15, 0.15, 0.15, 0.05);
                        cancel();
                        return;
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void launchThanhLongOrb(Player caster, int level) {
        Snowball orb = caster.launchProjectile(Snowball.class);
        orb.setVelocity(caster.getLocation().getDirection().multiply(1.7));
        orb.getPersistentDataContainer().set(skillProjectileKey, PersistentDataType.BYTE, (byte) 1);
        caster.playSound(caster.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.5f);
        caster.sendActionBar(Component.text("🐉 [Thanh Long] Lôi Long Xuất Hải!", NamedTextColor.AQUA, TextDecoration.BOLD));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!orb.isValid() || orb.isDead() || ticks++ > 45) {
                    Location impact = orb.getLocation();
                    World w = impact.getWorld();
                    for (int k = 0; k < 4; k++) {
                        double ox = ThreadLocalRandom.current().nextDouble(-2.5, 2.5);
                        double oz = ThreadLocalRandom.current().nextDouble(-2.5, 2.5);
                        w.strikeLightningEffect(impact.clone().add(ox, 0, oz));
                    }
                    for (Entity e : w.getNearbyEntities(impact, 4.5 + level, 4.0, 4.5 + level)) {
                        if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand)) {
                            dealTrueDamage(caster, le, 6.0 + level * 2.5);
                        }
                    }
                    if (orb.isValid()) orb.remove();
                    cancel();
                    return;
                }

                Location trailLoc = orb.getLocation();
                World w = trailLoc.getWorld();
                w.spawnParticle(Particle.ELECTRIC_SPARK, trailLoc, 18, 0.5, 0.5, 0.5, 0.05);
                w.spawnParticle(Particle.END_ROD, trailLoc, 6, 0.3, 0.3, 0.3, 0.02);

                if (ticks % 2 == 0) {
                    for (int s = 0; s < 3; s++) {
                        double rx = ThreadLocalRandom.current().nextDouble(-1.8, 1.8);
                        double rz = ThreadLocalRandom.current().nextDouble(-1.8, 1.8);
                        Location strikeLoc = trailLoc.clone().add(rx, 0, rz);
                        w.strikeLightningEffect(strikeLoc);
                    }
                    for (Entity e : w.getNearbyEntities(trailLoc, 3.2, 3.5, 3.2)) {
                        if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand)) {
                            dealTrueDamage(caster, le, 3.0 + level * 1.2);
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void triggerThucThanSummon(Player owner, LivingEntity attacker) {
        AttributeInstance playerMaxAttr = owner.getAttribute(Attribute.MAX_HEALTH);
        double playerMax = playerMaxAttr != null ? playerMaxAttr.getValue() : 20.0;
        owner.setHealth(Math.min(playerMax, 2.0));
        owner.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 3));

        LivingEntity target = attacker;
        if (target == null || target == owner || target.isDead()) {
            target = findTargetInSight(owner, 40.0);
        }
        if (target == null) {
            for (Entity e : owner.getNearbyEntities(30.0, 15.0, 30.0)) {
                if (e instanceof LivingEntity le && le != owner && !(le instanceof ArmorStand) && !le.isDead()) {
                    target = le;
                    break;
                }
            }
        }

        World world = owner.getWorld();
        Location spawnLoc = owner.getLocation();
        world.strikeLightningEffect(spawnLoc);
        world.playSound(spawnLoc, Sound.ENTITY_WARDEN_EMERGE, 1.5f, 0.8f);

        Warden warden = (Warden) world.spawnEntity(spawnLoc, EntityType.WARDEN);
        warden.customName(Component.text("☸ Thức Thần Ma Hư La Già", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
        warden.setCustomNameVisible(true);
        warden.setPersistent(false);

        AttributeInstance wHealth = warden.getAttribute(Attribute.MAX_HEALTH);
        if (wHealth != null) {
            wHealth.setBaseValue(1000.0);
            warden.setHealth(1000.0);
        }

        warden.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, 2, true, false));
        warden.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, Integer.MAX_VALUE, 2, true, false));
        warden.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, Integer.MAX_VALUE, 1, true, false));

        UUID targetUid = target != null ? target.getUniqueId() : null;
        warden.getPersistentDataContainer().set(thucThanOwnerKey, PersistentDataType.STRING, owner.getUniqueId().toString());
        if (targetUid != null) {
            warden.getPersistentDataContainer().set(thucThanTargetKey, PersistentDataType.STRING, targetUid.toString());
            warden.setTarget(target);
            warden.setAnger(target, 150);
        }

        WardenGuardData guardData = new WardenGuardData(owner.getUniqueId(), targetUid);
        wardenGuards.put(warden.getUniqueId(), guardData);

        Bukkit.broadcast(Component.text("☸ [Thượng Cổ - Thức Thần] ", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD)
                .append(Component.text(owner.getName(), NamedTextColor.LIGHT_PURPLE))
                .append(Component.text(" đã triệu hồi Ma Hư La Già truy sát mục tiêu tới chết!", NamedTextColor.GRAY)));

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!warden.isValid() || warden.isDead() || !wardenGuards.containsKey(warden.getUniqueId())) {
                    wardenGuards.remove(warden.getUniqueId());
                    cancel();
                    return;
                }

                WardenGuardData data = wardenGuards.get(warden.getUniqueId());
                LivingEntity currentTarget = null;

                if (data.targetUuid != null) {
                    Entity tEnt = Bukkit.getEntity(data.targetUuid);
                    if (tEnt instanceof Player tp) {
                        if (!tp.isOnline() || tp.isDead()) {
                            warden.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, warden.getLocation().add(0, 1.5, 0), 35, 0.8, 1.0, 0.8, 0.08);
                            warden.remove();
                            wardenGuards.remove(warden.getUniqueId());
                            cancel();
                            return;
                        }
                        currentTarget = tp;
                    } else if (tEnt instanceof LivingEntity tle && tle.isValid() && !tle.isDead()) {
                        currentTarget = tle;
                    }
                }

                for (Entity e : warden.getNearbyEntities(40.0, 25.0, 40.0)) {
                    if (e instanceof LivingEntity le && !le.getUniqueId().equals(data.ownerUuid) && !(le instanceof ArmorStand) && !le.isDead()) {
                        if (le instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) {
                            continue;
                        }
                        le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 30, 0, true, false));
                        if (currentTarget == null) {
                            currentTarget = le;
                            data.targetUuid = le.getUniqueId();
                        }
                    }
                }

                if (currentTarget != null) {
                    warden.setTarget(currentTarget);
                    warden.setAnger(currentTarget, 150);
                }
            }
        }.runTaskTimer(plugin, 10L, 10L);
    }

    private boolean triggerSinhTuDomain(Player caster) {
        if (isInLifeDeathArena(caster.getUniqueId())) {
            caster.sendActionBar(Component.text("✖ Bạn đang ở trong một Kết Giới Sinh Tử rồi!", NamedTextColor.RED));
            return false;
        }

        Player targetPlayer = findTargetPlayerInSight(caster, getLockOnRange(caster));
        if (targetPlayer == null) {
            caster.sendActionBar(Component.text("✖ Hãy ngắm vào một người chơi địch để mở Kết Giới Sinh Tử!", NamedTextColor.RED));
            return false;
        }

        if (isInLifeDeathArena(targetPlayer.getUniqueId())) {
            caster.sendActionBar(Component.text("✖ Đối thủ đang bị nhốt trong một Kết Giới Sinh Tử khác!", NamedTextColor.RED));
            return false;
        }

        Location midpoint = caster.getLocation().clone().add(targetPlayer.getLocation()).multiply(0.5);
        double radius = 20.0;
        LifeDeathArena arena = new LifeDeathArena(caster.getUniqueId(), targetPlayer.getUniqueId(), midpoint, radius);
        activeArenas.add(arena);

        for (PotionEffect pe : new ArrayList<>(caster.getActivePotionEffects())) {
            if (isPositivePotion(pe.getType()) && pe.getAmplifier() < 4) {
                caster.addPotionEffect(new PotionEffect(pe.getType(), pe.getDuration(), pe.getAmplifier() + 1, pe.isAmbient(), pe.hasParticles()));
            }
        }

        World w = midpoint.getWorld();
        w.playSound(midpoint, Sound.ENTITY_WITHER_SPAWN, 1.2f, 0.7f);
        Bukkit.broadcast(Component.text("⚔ [Thượng Cổ - Sinh Tử] ", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD)
                .append(Component.text(caster.getName(), NamedTextColor.GOLD, TextDecoration.BOLD))
                .append(Component.text(" đã kéo ", NamedTextColor.GRAY))
                .append(Component.text(targetPlayer.getName(), NamedTextColor.RED, TextDecoration.BOLD))
                .append(Component.text(" vào Kết Giới Sinh Tử 40 block — Chỉ kẻ chiến thắng mới được bước ra!", NamedTextColor.GRAY)));

        new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                if (!activeArenas.contains(arena)) {
                    cancel();
                    return;
                }

                Player p1 = Bukkit.getPlayer(arena.casterUuid);
                Player p2 = Bukkit.getPlayer(arena.targetUuid);

                if (p1 == null || !p1.isOnline() || p1.isDead() || p2 == null || !p2.isOnline() || p2.isDead()) {
                    activeArenas.remove(arena);
                    cancel();
                    return;
                }

                if (tick % 4 == 0) {
                    double baseY = Math.min(p1.getLocation().getY(), p2.getLocation().getY()) + 1.0;
                    for (int deg = 0; deg < 360; deg += 12) {
                        double rad = Math.toRadians(deg);
                        double bx = arena.center.getX() + Math.cos(rad) * arena.radius;
                        double bz = arena.center.getZ() + Math.sin(rad) * arena.radius;
                        Location wallLoc = new Location(w, bx, baseY, bz);
                        w.spawnParticle(Particle.SOUL_FIRE_FLAME, wallLoc, 1, 0, 0.6, 0, 0);
                    }
                }

                enforceArenaBoundary(p1, arena);
                enforceArenaBoundary(p2, arena);
                tick += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);

        return true;
    }

    private void enforceArenaBoundary(Player p, LifeDeathArena arena) {
        Location loc = p.getLocation();
        if (!loc.getWorld().equals(arena.center.getWorld())) {
            p.teleport(arena.center);
            return;
        }
        double dx = loc.getX() - arena.center.getX();
        double dz = loc.getZ() - arena.center.getZ();
        double horizDistSq = dx * dx + dz * dz;
        double maxAllowed = arena.radius - 0.7;

        if (horizDistSq > maxAllowed * maxAllowed) {
            double dist = Math.sqrt(horizDistSq);
            double clampedX = arena.center.getX() + (dx / dist) * (maxAllowed - 0.5);
            double clampedZ = arena.center.getZ() + (dz / dist) * (maxAllowed - 0.5);
            Location pulled = new Location(loc.getWorld(), clampedX, loc.getY(), clampedZ, loc.getYaw(), loc.getPitch());
            p.teleport(pulled);
            p.sendActionBar(Component.text("⛓ [Sinh Tử] Kết giới chưa phân thắng bại, không thể bước ra!", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
        }
    }

    private void triggerThaiCucShield(Player caster, int level) {
        int durationTicks = 80 + (level - 1) * 10;
        thaiCucUntil.put(caster.getUniqueId(), System.currentTimeMillis() + durationTicks * 50L);

        caster.playSound(caster.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.4f);
        caster.sendActionBar(Component.text("☯ [Thái Cực] Khai mở Vòng Bát Quái (" + (durationTicks / 20.0) + "s) — Phản 60% mọi đòn đánh & kỹ năng!", NamedTextColor.WHITE, TextDecoration.BOLD));

        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || t >= durationTicks) {
                    cancel();
                    return;
                }
                Location c = caster.getLocation().add(0, 1.0, 0);
                World w = c.getWorld();
                for (int i = 0; i < 12; i++) {
                    double angle = (t * 0.25) + (Math.PI * 2 * i / 12.0);
                    double x = Math.cos(angle) * 1.6;
                    double z = Math.sin(angle) * 1.6;
                    Particle pType = (i % 2 == 0) ? Particle.END_ROD : Particle.SQUID_INK;
                    w.spawnParticle(pType, c.clone().add(x, 0, z), 1, 0, 0, 0, 0);
                }
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void addAoAnhStack(Player player) {
        UUID uid = player.getUniqueId();
        long now = System.currentTimeMillis();
        int current = (now < aoAnhExpire.getOrDefault(uid, 0L)) ? aoAnhStacks.getOrDefault(uid, 0) : 0;
        int next = Math.min(4, current + 1);
        aoAnhStacks.put(uid, next);
        aoAnhExpire.put(uid, now + 6000L);

        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.0f + next * 0.2f);
        if (next >= 4) {
            player.sendActionBar(Component.text("⚔ [Ảo Ảnh Trảm] Ấn Phong Ấn: 4/4 — CHUỘT PHẢI ĐỂ TUNG CHIÊU!", NamedTextColor.AQUA, TextDecoration.BOLD));
        } else {
            player.sendActionBar(Component.text("⚔ [Ảo Ảnh Trảm] Tích Ấn: " + next + "/4", NamedTextColor.GRAY));
        }
    }

    private int getAoAnhStacks(UUID uid) {
        if (System.currentTimeMillis() >= aoAnhExpire.getOrDefault(uid, 0L)) {
            aoAnhStacks.remove(uid);
            return 0;
        }
        return aoAnhStacks.getOrDefault(uid, 0);
    }

    private void triggerAoAnhTram(Player caster, int level) {
        UUID uid = caster.getUniqueId();
        aoAnhStacks.remove(uid);
        aoAnhExpire.remove(uid);

        Location returnLoc = caster.getLocation().clone();
        aoAnhInvulnUntil.put(uid, System.currentTimeMillis() + 1800L);
        caster.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 36, 0, true, false));
        caster.playSound(returnLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f, 1.5f);
        caster.sendActionBar(Component.text("⚔ [Ảo Ảnh Trảm] HÓA ẢO ẢNH LIÊN TRẢM!", NamedTextColor.AQUA, TextDecoration.BOLD));

        double slashDamage = 4.5 + level * 1.5;

        new BukkitRunnable() {
            int slash = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead()) {
                    aoAnhInvulnUntil.remove(uid);
                    cancel();
                    return;
                }

                if (slash >= 5) {
                    caster.teleport(returnLoc);
                    caster.removePotionEffect(PotionEffectType.INVISIBILITY);
                    aoAnhInvulnUntil.remove(uid);
                    returnLoc.getWorld().spawnParticle(Particle.END_ROD, returnLoc.clone().add(0, 1, 0), 25, 0.4, 0.6, 0.4, 0.08);
                    returnLoc.getWorld().playSound(returnLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.2f);
                    cancel();
                    return;
                }

                World w = returnLoc.getWorld();
                List<LivingEntity> targets = new ArrayList<>();
                for (Entity e : w.getNearbyEntities(returnLoc, 7.5, 4.0, 7.5)) {
                    if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand) && !le.isDead()) {
                        targets.add(le);
                    }
                }

                if (!targets.isEmpty()) {
                    LivingEntity picked = targets.get(slash % targets.size());
                    double angle = ThreadLocalRandom.current().nextDouble(0, Math.PI * 2);
                    Location dashLoc = picked.getLocation().clone().add(Math.cos(angle) * 1.4, 0.2, Math.sin(angle) * 1.4);
                    dashLoc.setDirection(picked.getLocation().toVector().subtract(dashLoc.toVector()));
                    caster.teleport(dashLoc);

                    w.spawnParticle(Particle.SWEEP_ATTACK, picked.getLocation().add(0, 1.1, 0), 4, 0.6, 0.4, 0.6, 0);
                    w.spawnParticle(Particle.SOUL_FIRE_FLAME, picked.getLocation().add(0, 1.0, 0), 10, 0.4, 0.4, 0.4, 0.05);
                    w.playSound(picked.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 1.4f + slash * 0.1f);

                    for (LivingEntity le : targets) {
                        le.setNoDamageTicks(0);
                        dealTrueDamage(caster, le, slashDamage);
                    }
                } else {
                    Location forwardDash = returnLoc.clone().add(returnLoc.getDirection().setY(0).normalize().multiply(2.0 + slash));
                    caster.teleport(forwardDash);
                    w.spawnParticle(Particle.SWEEP_ATTACK, forwardDash.add(0, 1.0, 0), 5, 1.5, 0.5, 1.5, 0);
                    w.playSound(forwardDash, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 1.5f);
                }

                slash++;
            }
        }.runTaskTimer(plugin, 0L, 3L);
    }

    private void triggerBocPhaSlam(Player caster, int level) {
        UUID uid = caster.getUniqueId();
        World w = caster.getWorld();
        Location startLoc = caster.getLocation();

        noFallTemp.add(uid);
        caster.setVelocity(new Vector(0, 1.71, 0));

        w.spawnParticle(Particle.CLOUD, startLoc.clone().add(0, 0.2, 0), 30, 0.6, 0.1, 0.6, 0.12);
        w.spawnParticle(Particle.EXPLOSION, startLoc.clone().add(0, 0.5, 0), 1, 0, 0, 0, 0);
        w.playSound(startLoc, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.3f, 0.85f);
        int bpBlocks = (level <= 1) ? 10 : (level == 2 ? 15 : 20);
        caster.sendActionBar(Component.text("⚡ [Bộc Phá Lv." + level + "] BẬT THẲNG " + bpBlocks + " BLOCK — ĐANG QUÉT MỤC TIÊU!", NamedTextColor.GOLD, TextDecoration.BOLD));

        double resetChance = 0.30 + level * 0.10;

        new BukkitRunnable() {
            int ticks = 0;
            boolean diving = false;
            LivingEntity lockedTarget = null;
            Location fallbackGround = null;

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || ticks > 80) {
                    noFallTemp.remove(uid);
                    cancel();
                    return;
                }

                Location cur = caster.getLocation();

                if (!diving) {
                    w.spawnParticle(Particle.SOUL_FIRE_FLAME, cur.clone().add(0, 0.2, 0), 6, 0.2, 0.1, 0.2, 0.02);

                    boolean reachedApex = ticks >= 18
                            || (cur.getY() - startLoc.getY() >= 14.8)
                            || (ticks >= 8 && caster.getVelocity().getY() <= 0.05);

                    if (reachedApex) {
                        diving = true;

                        Player bestPlayer = null;
                        double bestPlayerScore = Double.MAX_VALUE;
                        LivingEntity bestMob = null;
                        double bestMobScore = Double.MAX_VALUE;
                        Vector eyeDir = caster.getEyeLocation().getDirection().normalize();

                        for (Entity e : w.getNearbyEntities(cur, 25.0, 28.0, 25.0)) {
                            if (!(e instanceof LivingEntity le) || le == caster || le instanceof ArmorStand || le.isDead()) {
                                continue;
                            }
                            if (le instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) {
                                continue;
                            }
                            double dist = le.getLocation().distance(cur);
                            if (dist > 25.0) continue;

                            Vector toTarget = le.getLocation().toVector().subtract(cur.toVector()).normalize();
                            double anglePenalty = (1.0 - eyeDir.dot(toTarget)) * 8.0;
                            double score = dist + anglePenalty;

                            if (le instanceof Player p) {
                                if (score < bestPlayerScore) {
                                    bestPlayerScore = score;
                                    bestPlayer = p;
                                }
                            } else {
                                if (score < bestMobScore) {
                                    bestMobScore = score;
                                    bestMob = le;
                                }
                            }
                        }

                        lockedTarget = (bestPlayer != null) ? bestPlayer : bestMob;

                        if (lockedTarget != null) {
                            String tag = (lockedTarget instanceof Player) ? "PLAYER" : "MỤC TIÊU";
                            caster.sendActionBar(Component.text("🎯 [Bộc Phá] KHÓA " + tag + ": " + lockedTarget.getName() + " — LAO THẲNG XUỐNG!", NamedTextColor.RED, TextDecoration.BOLD));
                            w.playSound(cur, Sound.ENTITY_BREEZE_SHOOT, 1.3f, 0.7f);
                        } else {
                            Vector forward = caster.getLocation().getDirection().setY(0);
                            if (forward.lengthSquared() < 1e-4) forward = new Vector(0, 0, 1);
                            fallbackGround = startLoc.clone().add(forward.normalize().multiply(6.0));
                            caster.sendActionBar(Component.text("💥 [Bộc Phá] LAO THẲNG XUỐNG ĐỊA CHẤN!", NamedTextColor.YELLOW));
                        }
                    }
                    ticks++;
                    return;
                }

                Location aimPoint = (lockedTarget != null && !lockedTarget.isDead() && lockedTarget.getWorld().equals(w))
                        ? lockedTarget.getLocation().add(0, lockedTarget.getHeight() * 0.5, 0)
                        : (fallbackGround != null ? fallbackGround : startLoc);

                Vector toAim = aimPoint.toVector().subtract(cur.toVector());
                double distToAim = toAim.length();

                if (distToAim > 0.15) {
                    Vector diveDir = toAim.clone().normalize();
                    Location lookLoc = cur.clone().setDirection(diveDir);
                    caster.setRotation(lookLoc.getYaw(), lookLoc.getPitch());
                    caster.setVelocity(diveDir.multiply(2.45));
                }

                caster.setFallDistance(16.0f + level * 3.0f);
                w.spawnParticle(Particle.CRIT, cur.clone().add(0, 0.5, 0), 10, 0.15, 0.15, 0.15, 0.05);
                w.spawnParticle(Particle.CLOUD, cur.clone().add(0, 0.5, 0), 5, 0.15, 0.15, 0.15, 0.02);

                boolean hitTarget = lockedTarget != null && !lockedTarget.isDead() && distToAim <= 3.6;
                boolean hitGround = caster.isOnGround() && ticks >= 20;

                if (hitTarget || hitGround) {
                    Location impactLoc = hitTarget ? lockedTarget.getLocation() : caster.getLocation();

                    ItemStack mainHand = caster.getInventory().getItemInMainHand();
                    if (mainHand.getType() == Material.MACE) {
                        caster.swingMainHand();
                    }

                    if (hitTarget) {
                        lockedTarget.setNoDamageTicks(0);
                        caster.setFallDistance(16.0f + level * 3.0f);
                        caster.attack(lockedTarget);
                    }

                    double slamBonusDamage = 6.0 + level * 3.0;
                    boolean hitAnyEntity = hitTarget;
                    for (Entity nearby : w.getNearbyEntities(impactLoc, 4.5, 3.0, 4.5)) {
                        if (nearby instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand) && !le.isDead()) {
                            if (le instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) {
                                continue;
                            }
                            hitAnyEntity = true;
                            if (le != lockedTarget) {
                                le.setNoDamageTicks(0);
                                le.damage(slamBonusDamage, caster);
                            }
                            Vector knock = le.getLocation().toVector().subtract(impactLoc.toVector());
                            if (knock.lengthSquared() < 1e-4) knock = new Vector(0, 1, 0);
                            le.setVelocity(knock.setY(0).normalize().multiply(0.9).setY(0.55));
                        }
                    }

                    w.spawnParticle(Particle.EXPLOSION_EMITTER, impactLoc.clone().add(0, 0.5, 0), 1, 0, 0, 0, 0);
                    w.spawnParticle(Particle.BLOCK, impactLoc, 45, 1.8, 0.3, 1.8, 0.2, impactLoc.clone().subtract(0, 1, 0).getBlock().getBlockData());
                    w.playSound(impactLoc, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.5f, 1.0f);

                    if (hitAnyEntity && ThreadLocalRandom.current().nextDouble() < resetChance) {
                        Map<String, Long> cdMap = cooldowns.get(uid);
                        if (cdMap != null) {
                            cdMap.remove("boc_pha");
                        }
                        caster.playSound(impactLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.2f, 1.6f);
                        caster.sendActionBar(Component.text("🔥 [Bộc Phá] TÁI SỬ DỤNG THÀNH CÔNG — HỒI CHIÊU NGAY!", NamedTextColor.GREEN, TextDecoration.BOLD));
                    }

                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        caster.setFallDistance(0f);
                        noFallTemp.remove(uid);
                    }, 5L);

                    cancel();
                    return;
                }

                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void summonBachLongMa(Player caster, int level) {
        UUID prevHorse = activeHorses.remove(caster.getUniqueId());
        if (prevHorse != null) {
            Entity old = Bukkit.getEntity(prevHorse);
            if (old != null) old.remove();
        }

        World w = caster.getWorld();
        Location spawnLoc = caster.getLocation();
        Horse horse = (Horse) w.spawnEntity(spawnLoc, EntityType.HORSE);
        horse.setColor(Horse.Color.WHITE);
        horse.setStyle(Horse.Style.NONE);
        horse.setAdult();
        horse.setTamed(true);
        horse.setOwner(caster);
        horse.setPersistent(false);
        horse.customName(Component.text("🐎 Bạch Long Mã", NamedTextColor.AQUA, TextDecoration.BOLD));
        horse.setCustomNameVisible(true);

        horse.getInventory().setSaddle(new ItemStack(Material.SADDLE));
        horse.getInventory().setArmor(new ItemStack(Material.DIAMOND_HORSE_ARMOR));
        horse.getPersistentDataContainer().set(bachLongMaKey, PersistentDataType.STRING, caster.getUniqueId().toString());

        AttributeInstance maxHp = horse.getAttribute(Attribute.MAX_HEALTH);
        if (maxHp != null) {
            maxHp.setBaseValue(60.0);
            horse.setHealth(60.0);
        }
        AttributeInstance speedAttr = horse.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speedAttr != null) {
            speedAttr.setBaseValue(0.40 + level * 0.04);
        }
        horse.setJumpStrength(1.05);
        horse.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, level + 1, true, false));

        horse.addPassenger(caster);
        activeHorses.put(caster.getUniqueId(), horse.getUniqueId());

        w.spawnParticle(Particle.CLOUD, spawnLoc.add(0, 1, 0), 30, 0.7, 0.5, 0.7, 0.08);
        w.playSound(spawnLoc, Sound.ENTITY_HORSE_AMBIENT, 1.2f, 1.1f);
        caster.sendActionBar(Component.text("🐎 [Bạch Long Mã] Triệu hồi thiên mã! Xuống ngựa để thu hồi.", NamedTextColor.AQUA, TextDecoration.BOLD));

        int maxTicks = (25 + level * 5) * 20;
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!horse.isValid() || horse.isDead() || !caster.isOnline() || ticks >= maxTicks) {
                    activeHorses.remove(caster.getUniqueId());
                    if (horse.isValid()) {
                        horse.getWorld().spawnParticle(Particle.CLOUD, horse.getLocation().add(0, 1, 0), 20, 0.5, 0.5, 0.5, 0.05);
                        horse.remove();
                    }
                    cancel();
                    return;
                }

                Location hLoc = horse.getLocation();
                hLoc.getWorld().spawnParticle(Particle.CLOUD, hLoc.clone().add(0, 0.2, 0), 2, 0.25, 0.05, 0.25, 0.01);

                Block below = hLoc.clone().subtract(0, 0.2, 0).getBlock();
                if (below.getType() == Material.WATER || horse.isInWater()) {
                    Vector vel = horse.getVelocity();
                    if (vel.getY() < 0.05) {
                        horse.setVelocity(vel.setY(0.12));
                    }
                    hLoc.getWorld().spawnParticle(Particle.SPLASH, hLoc, 6, 0.4, 0.1, 0.4, 0.05);
                }

                ticks += 2;
            }
        }.runTaskTimer(plugin, 2L, 2L);
    }

    private void launchChuTuocFireballs(Player caster, int level) {
        int count = 3 + level;
        caster.playSound(caster.getLocation(), Sound.ENTITY_GHAST_SHOOT, 1.0f, 1.0f);
        for (int i = 0; i < count; i++) {
            double spread = (i - (count - 1) / 2.0) * 0.14;
            Vector dir = caster.getLocation().getDirection().rotateAroundY(spread).normalize();
            SmallFireball fb = caster.launchProjectile(SmallFireball.class);
            fb.setVelocity(dir.multiply(1.8));
            fb.setIsIncendiary(false);
            fb.getPersistentDataContainer().set(skillProjectileKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    private void launchBachHoWave(Player caster, int level) {
        Location start = caster.getEyeLocation();
        Vector dir = start.getDirection().normalize();
        caster.playSound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 0.7f);

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (step++ > 18) {
                    cancel();
                    return;
                }
                Location cur = start.clone().add(dir.clone().multiply(step * 1.1));
                cur.getWorld().spawnParticle(Particle.SWEEP_ATTACK, cur, 3, 0.6, 0.3, 0.6, 0);
                for (Entity e : cur.getWorld().getNearbyEntities(cur, 1.6, 1.6, 1.6)) {
                    if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand)) {
                        dealTrueDamage(caster, le, 5.0 + level * 2.0);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void launchSwordBarrage(Player caster, int level) {
        int count = 10 + level * 5;
        caster.playSound(caster.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1.2f, 1.6f);
        for (int i = 0; i < count; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!caster.isOnline()) return;
                Arrow arrow = caster.launchProjectile(Arrow.class);
                Vector dir = caster.getLocation().getDirection().add(new Vector(
                        ThreadLocalRandom.current().nextDouble(-0.15, 0.15),
                        ThreadLocalRandom.current().nextDouble(-0.10, 0.10),
                        ThreadLocalRandom.current().nextDouble(-0.15, 0.15))).normalize();
                arrow.setVelocity(dir.multiply(3.0));
                arrow.setDamage(4.0 + level * 1.5);
                arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                arrow.getPersistentDataContainer().set(skillProjectileKey, PersistentDataType.BYTE, (byte) 1);
            }, i);
        }
    }

    private void launchThuongKhungSlash(Player caster, int level) {
        Block targetBlock = caster.getTargetBlockExact(30);
        Location center = targetBlock != null ? targetBlock.getLocation().add(0, 1, 0) : caster.getLocation().add(caster.getLocation().getDirection().multiply(10));
        World w = center.getWorld();
        w.playSound(center, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.2f, 0.8f);

        for (int y = 0; y <= 14; y++) {
            w.spawnParticle(Particle.END_ROD, center.clone().add(0, y, 0), 6, 0.3, 0.2, 0.3, 0.02);
        }
        w.spawnParticle(Particle.EXPLOSION, center, 4, 1.5, 0.5, 1.5, 0);

        for (Entity e : w.getNearbyEntities(center, 4.5 + level, 4.0, 4.5 + level)) {
            if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand)) {
                dealTrueDamage(caster, le, 8.0 + level * 3.0);
                le.setVelocity(new Vector(0, 1.1, 0));
            }
        }
    }

    private void triggerCanMonGate(Player caster, int level) {
        int sec = 6 + level * 2;
        caster.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, sec * 20, level));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, sec * 20, 2));
        caster.playSound(caster.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.2f, 1.2f);
        caster.sendActionBar(Component.text("☯ [Can Môn] Khai mở Bát Quái Cửa Càn (" + sec + "s)!", NamedTextColor.GOLD, TextDecoration.BOLD));

        for (Entity e : caster.getNearbyEntities(6.0 + level, 4.0, 6.0 + level)) {
            if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand)) {
                Vector push = le.getLocation().toVector().subtract(caster.getLocation().toVector());
                if (push.lengthSquared() < 0.01) push = new Vector(0, 1, 0);
                le.setVelocity(push.normalize().multiply(1.6).setY(0.5));
            }
        }
    }

    private void fireGoldenEyesBeam(Player caster, int level) {
        Location eye = caster.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        caster.playSound(eye, Sound.ENTITY_BLAZE_SHOOT, 1.2f, 1.4f);

        for (double d = 1.0; d <= 30.0; d += 0.7) {
            Location pt = eye.clone().add(dir.clone().multiply(d));
            pt.getWorld().spawnParticle(Particle.FLAME, pt, 3, 0.1, 0.1, 0.1, 0.01);
            for (Entity e : pt.getWorld().getNearbyEntities(pt, 0.9, 0.9, 0.9)) {
                if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand)) {
                    le.setFireTicks(100);
                    dealTrueDamage(caster, le, 5.0 + level * 2.0);
                }
            }
        }
    }

    private void triggerFourBeastsDomain(Player caster, int level) {
        Location center = caster.getLocation();
        World w = center.getWorld();
        double rad = 8.0 + level * 2.0;
        w.playSound(center, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.2f, 1.1f);
        caster.sendActionBar(Component.text("❖ [Tứ Thánh Hợp Nhất] Lãnh Địa Tứ Tượng!", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));

        for (Entity e : w.getNearbyEntities(center, rad, 6.0, rad)) {
            if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand)) {
                w.strikeLightningEffect(le.getLocation());
                le.setFireTicks(100);
                le.setFreezeTicks(140);
                dealTrueDamage(caster, le, 7.0 + level * 2.5);
            }
        }
    }

    private void triggerDragonPrestige(Player caster, int level) {
        Location center = caster.getLocation();
        double rad = 10.0 + level * 2.0;
        center.getWorld().playSound(center, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.5f, 0.7f);
        caster.sendActionBar(Component.text("👑 [Cửu Ngũ Chí Tôn] Chân Long Uy Áp!", NamedTextColor.GOLD, TextDecoration.BOLD));

        for (Entity e : center.getWorld().getNearbyEntities(center, rad, 6.0, rad)) {
            if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand)) {
                for (PotionEffect pe : new ArrayList<>(le.getActivePotionEffects())) {
                    le.removePotionEffect(pe.getType());
                }
                le.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 100, 2));
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
            }
        }
    }

    private void activateSomersaultCloud(Player player, int level) {
        UUID uuid = player.getUniqueId();
        int seconds = 4 + level;
        activeClouds.add(uuid);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1.0f, 1.2f);
        player.sendActionBar(Component.text("☁ [Cân Đẩu Vân] Bay tự do trong " + seconds + " giây!", NamedTextColor.AQUA, TextDecoration.BOLD));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || ticks >= seconds * 20) {
                    activeClouds.remove(uuid);
                    noFallTemp.add(uuid);
                    if (player.isOnline() && player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
                        player.setAllowFlight(false);
                        player.setFlying(false);
                    }
                    cancel();
                    return;
                }
                player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 6, 0.4, 0.1, 0.4, 0.01);
                ticks += 4;
            }
        }.runTaskTimer(plugin, 0L, 4L);
    }

    private void spawnBlackHole(Player caster, Location center, double radius, int seconds) {
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (ticks >= seconds * 20) {
                    cancel();
                    return;
                }
                center.getWorld().spawnParticle(Particle.PORTAL, center, 25, radius * 0.4, 0.5, radius * 0.4, 0.2);
                for (Entity e : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
                    if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand)) {
                        Vector pull = center.toVector().subtract(le.getLocation().toVector());
                        if (pull.lengthSquared() > 0.2) {
                            le.setVelocity(pull.normalize().multiply(0.45));
                        }
                        if (ticks % 10 == 0) {
                            dealTrueDamage(caster, le, 2.0);
                        }
                    }
                }
                ticks += 4;
            }
        }.runTaskTimer(plugin, 0L, 4L);
    }

    // =========================================================================
    // CÁC HÀM HỖ TRỢ ĐÀO KHOÁNG / SÁT THƯƠNG CHUẨN / TÌM MỤC TIÊU
    // =========================================================================

    private void mineArea3x3(Player player, Block center, ItemStack tool) {
        veinMiningLock.add(player.getUniqueId());
        try {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Block b = center.getRelative(dx, dy, dz);
                        if (!b.getType().isAir() && b.getType().getHardness() >= 0 && b.getType() != Material.BEDROCK) {
                            player.breakBlock(b);
                        }
                    }
                }
            }
        } finally {
            veinMiningLock.remove(player.getUniqueId());
        }
    }

    private void veinMine(Player player, Block start, Material targetMat, int maxBlocks) {
        veinMiningLock.add(player.getUniqueId());
        try {
            Queue<Block> queue = new LinkedList<>();
            Set<Block> visited = new HashSet<>();
            queue.add(start);
            visited.add(start);
            int broken = 0;

            while (!queue.isEmpty() && broken < maxBlocks) {
                Block cur = queue.poll();
                if (cur != start) {
                    player.breakBlock(cur);
                    broken++;
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            Block nb = cur.getRelative(dx, dy, dz);
                            if (!visited.contains(nb) && nb.getType() == targetMat) {
                                visited.add(nb);
                                queue.add(nb);
                            }
                        }
                    }
                }
            }
        } finally {
            veinMiningLock.remove(player.getUniqueId());
        }
    }

    private void harvest3x3(Player player, Block center) {
        veinMiningLock.add(player.getUniqueId());
        try {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Block b = center.getRelative(dx, 0, dz);
                    if (b.getBlockData() instanceof Ageable age && age.getAge() == age.getMaximumAge()) {
                        Material cropType = b.getType();
                        player.breakBlock(b);
                        Material seedMat = getSeedForCrop(cropType);
                        if (seedMat != null && player.getInventory().contains(seedMat)) {
                            player.getInventory().removeItem(new ItemStack(seedMat, 1));
                            b.setType(cropType);
                        }
                    }
                }
            }
        } finally {
            veinMiningLock.remove(player.getUniqueId());
        }
    }

    private Material getSeedForCrop(Material crop) {
        return switch (crop) {
            case WHEAT -> Material.WHEAT_SEEDS;
            case CARROTS -> Material.CARROT;
            case POTATOES -> Material.POTATO;
            case BEETROOTS -> Material.BEETROOT_SEEDS;
            case NETHER_WART -> Material.NETHER_WART;
            default -> null;
        };
    }

    private void handleAutoSmelt(BlockBreakEvent event, Block block, boolean magnet) {
        Material smelted = getSmeltedMaterial(block.getType());
        if (smelted == null) return;
        event.setDropItems(false);
        ItemStack result = new ItemStack(smelted, 1);
        if (magnet) {
            HashMap<Integer, ItemStack> left = event.getPlayer().getInventory().addItem(result);
            for (ItemStack l : left.values()) {
                block.getWorld().dropItemNaturally(block.getLocation(), l);
            }
        } else {
            block.getWorld().dropItemNaturally(block.getLocation(), result);
        }
    }

    private void handleBlockify(BlockBreakEvent event, Block block) {
        Material blk = getBlockifiedMaterial(block.getType());
        if (blk == null) return;
        event.setDropItems(false);
        block.getWorld().dropItemNaturally(block.getLocation(), new ItemStack(blk, 1));
    }

    private void handleGambleOre(BlockBreakEvent event, Block block) {
        event.setDropItems(false);
        double r = ThreadLocalRandom.current().nextDouble();
        if (r < 0.06) {
            Material blk = getBlockifiedMaterial(block.getType());
            if (blk != null) block.getWorld().dropItemNaturally(block.getLocation(), new ItemStack(blk, 1));
        } else if (r < 0.26) {
            Material sm = getSmeltedMaterial(block.getType());
            if (sm != null) block.getWorld().dropItemNaturally(block.getLocation(), new ItemStack(sm, 1));
        } else if (r < 0.70) {
            for (ItemStack d : block.getDrops(event.getPlayer().getInventory().getItemInMainHand())) {
                block.getWorld().dropItemNaturally(block.getLocation(), d);
            }
        }
    }

    private void drillTunnel1x2(Player player, int depth) {
        BlockFace face = player.getFacing();
        Block base = player.getLocation().getBlock().getRelative(face);
        for (int i = 0; i < depth; i++) {
            Block b1 = base.getRelative(face, i);
            Block b2 = b1.getRelative(BlockFace.UP);
            if (!b1.getType().isAir() && b1.getType() != Material.BEDROCK && b1.getType().getHardness() >= 0) {
                player.breakBlock(b1);
            }
            if (!b2.getType().isAir() && b2.getType() != Material.BEDROCK && b2.getType().getHardness() >= 0) {
                player.breakBlock(b2);
            }
        }
    }

    private boolean isOreOrLog(Material m) {
        return isOre(m) || m.name().endsWith("_LOG") || m.name().endsWith("_STEM");
    }

    private boolean isOre(Material m) {
        return m.name().endsWith("_ORE") || m == Material.ANCIENT_DEBRIS;
    }

    private Material getSmeltedMaterial(Material m) {
        String n = m.name();
        if (n.contains("IRON")) return Material.IRON_INGOT;
        if (n.contains("GOLD")) return Material.GOLD_INGOT;
        if (n.contains("COPPER")) return Material.COPPER_INGOT;
        if (m == Material.ANCIENT_DEBRIS) return Material.NETHERITE_SCRAP;
        if (m == Material.COBBLESTONE || m == Material.STONE) return Material.STONE;
        if (m == Material.SAND) return Material.GLASS;
        return null;
    }

    private Material getBlockifiedMaterial(Material m) {
        String n = m.name();
        if (n.contains("IRON")) return Material.IRON_BLOCK;
        if (n.contains("GOLD")) return Material.GOLD_BLOCK;
        if (n.contains("DIAMOND")) return Material.DIAMOND_BLOCK;
        if (n.contains("EMERALD")) return Material.EMERALD_BLOCK;
        if (n.contains("COAL")) return Material.COAL_BLOCK;
        if (n.contains("REDSTONE")) return Material.REDSTONE_BLOCK;
        if (n.contains("LAPIS")) return Material.LAPIS_BLOCK;
        if (n.contains("COPPER")) return Material.COPPER_BLOCK;
        return null;
    }

    private void dealTrueDamage(Player attacker, LivingEntity target, double amount) {
        if (target == null || target.isDead()) return;

        if (target instanceof Player defender && System.currentTimeMillis() < thaiCucUntil.getOrDefault(defender.getUniqueId(), 0L)) {
            if (attacker != null && attacker != defender && !damageRecursionGuard.contains(defender.getUniqueId())) {
                double reflected = amount * 0.60;
                damageRecursionGuard.add(defender.getUniqueId());
                try {
                    double nextAttackerHp = attacker.getHealth() - reflected;
                    if (nextAttackerHp <= 0) {
                        attacker.damage(9999.0, defender);
                    } else {
                        attacker.setHealth(nextAttackerHp);
                    }
                } finally {
                    damageRecursionGuard.remove(defender.getUniqueId());
                }
                defender.getWorld().spawnParticle(Particle.SWEEP_ATTACK, defender.getLocation().add(0, 1.2, 0), 2, 0.4, 0.4, 0.4, 0);
                defender.sendActionBar(Component.text("☯ [Thái Cực] Phản ngược 60% sát thương kỹ năng!", NamedTextColor.WHITE, TextDecoration.BOLD));
            }
            return;
        }

        double next = target.getHealth() - amount;
        if (next <= 0) {
            if (attacker != null) {
                damageRecursionGuard.add(attacker.getUniqueId());
                try {
                    target.damage(9999.0, attacker);
                } finally {
                    damageRecursionGuard.remove(attacker.getUniqueId());
                }
            } else {
                target.setHealth(0);
            }
        } else {
            target.setHealth(next);
        }
    }

    private void shredArmor(LivingEntity target, int amount) {
        if (target.getEquipment() == null) return;
        for (ItemStack armor : target.getEquipment().getArmorContents()) {
            if (armor != null && armor.getItemMeta() instanceof Damageable dmgMeta) {
                dmgMeta.setDamage(dmgMeta.getDamage() + amount);
                armor.setItemMeta(dmgMeta);
            }
        }
    }

    private double getLockOnRange(Player player) {
        int tnLvl = getEnchantLevel(player.getInventory().getHelmet(), "thien_nhan");
        return tnLvl > 0 ? 50.0 : 32.0;
    }

    private LivingEntity findTargetInSight(Player player, double maxRange) {
        Location eye = player.getEyeLocation();
        RayTraceResult res = player.getWorld().rayTraceEntities(
                eye,
                eye.getDirection(),
                maxRange,
                1.5,
                e -> e instanceof LivingEntity le && e != player && !(e instanceof ArmorStand) && !le.isDead()
        );
        return (res != null && res.getHitEntity() instanceof LivingEntity le) ? le : null;
    }

    private Player findTargetPlayerInSight(Player player, double maxRange) {
        Location eye = player.getEyeLocation();
        RayTraceResult res = player.getWorld().rayTraceEntities(
                eye,
                eye.getDirection(),
                maxRange,
                1.8,
                e -> e instanceof Player p && p != player && !p.isDead()
                        && p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR
        );
        return (res != null && res.getHitEntity() instanceof Player p) ? p : null;
    }

    private Location findSafeBlinkLocation(Player player, double distance) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        Location lastSafe = player.getLocation();
        for (double d = 1.0; d <= distance; d += 0.5) {
            Location check = eye.clone().add(dir.clone().multiply(d));
            if (check.getBlock().getType().isSolid() || check.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
                break;
            }
            lastSafe = check;
        }
        lastSafe.setYaw(player.getLocation().getYaw());
        lastSafe.setPitch(player.getLocation().getPitch());
        return lastSafe;
    }

    private int getMaxArmorEnchantLevel(Player player, String id) {
        int max = 0;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            max = Math.max(max, getEnchantLevel(armor, id));
        }
        return max;
    }

    public void forceTriggerAllActiveSkills(Player caster, LivingEntity target) {
        List<ItemStack> items = new ArrayList<>();
        items.add(caster.getInventory().getItemInMainHand());
        items.addAll(Arrays.asList(caster.getInventory().getArmorContents()));

        for (ItemStack item : items) {
            Map<String, Integer> map = getItemEnchants(item);
            for (Map.Entry<String, Integer> e : map.entrySet()) {
                String id = e.getKey();
                if (id.equals("mat_kiem_soat") || id.equals("vu_dieu_nguyen_tu") || id.equals("van_kiem_trieu_lai") || id.equals("sinh_tu") || id.equals("kiem_chi_cuc_tieu_thien")) {
                    continue;
                }
                CustomEnchant ce = getEnchant(id);
                if (ce != null && ce.isActiveSkill()) {
                    executeActions(caster, target, item, ce, e.getValue(), 6.0);
                }
            }
        }
    }

    private boolean checkAndSetCooldown(UUID uuid, String key, int cooldownSec) {
        if (cooldownSec <= 0) return true;
        long now = System.currentTimeMillis();
        Map<String, Long> map = cooldowns.computeIfAbsent(uuid, k -> new HashMap<>());
        long ready = map.getOrDefault(key, 0L);
        if (now < ready) return false;
        map.put(key, now + cooldownSec * 1000L);
        return true;
    }

    private String toRoman(int num) {
        return switch (num) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(num);
        };
    }

    private String colorize(String s) {
        return s.replace("&", "§");
    }

    private int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private double parseDouble(String s, double def) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    // =========================================================================
    // HỆ THỐNG 18 PHÙ PHÉP ĐỢT 2 (V2.0.0 + CLASSIC)
    // =========================================================================

    @EventHandler
    public void onProjectileHitDot2(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(tsarArrowKey, PersistentDataType.BYTE)) return;
        arrow.getPersistentDataContainer().remove(tsarArrowKey);
        Location loc = arrow.getLocation();
        World w = loc.getWorld();
        if (w != null) {
            w.createExplosion(loc, 10.0f, true, true);
            w.spawnParticle(Particle.EXPLOSION_EMITTER, loc, 4, 2.0, 2.0, 2.0, 0.1);
            w.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 2.0f, 0.5f);
        }
        arrow.remove();
    }

    @EventHandler
    public void onConsumeGoldenAppleSonic(PlayerItemConsumeEvent event) {
        Material m = event.getItem().getType();
        if (m == Material.GOLDEN_APPLE || m == Material.ENCHANTED_GOLDEN_APPLE) {
            triggerSonicSphereCheck(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamageSoulForge(PlayerItemDamageEvent event) {
        ItemStack item = event.getItem();
        if (item == null || item.getType().isAir() || getEnchantLevel(item, "chiet_xuat_sinh_luc") <= 0) return;
        if (trySoulForge(event.getPlayer(), item)) {
            event.setCancelled(true);
        }
    }

    private boolean trySoulForge(Player player, ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        if (!(item.getItemMeta() instanceof Damageable dmg)) return false;
        int maxDur = item.getType().getMaxDurability();
        if (maxDur <= 0) return false;
        int remaining = maxDur - dmg.getDamage();
        if (remaining > Math.max(1, (int) Math.floor(maxDur * 0.05))) return false;
        if (player.getLevel() < 3) return false;

        player.setLevel(player.getLevel() - 3);
        int newDamage = Math.max(0, (int) Math.round(maxDur * 0.50));
        dmg.setDamage(newDamage);
        item.setItemMeta(dmg);
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.9f, 1.4f);
        player.sendActionBar(Component.text("✦ [Lò Nung Linh Hồn] Đốt 3 cấp XP hồi 50% độ bền!", NamedTextColor.AQUA));
        return true;
    }

    private void triggerSonicResonance(Player caster, int level) {
        long expire = System.currentTimeMillis() + 5_000L;
        activeSonicSpheres.add(new SonicSphere(caster.getUniqueId(), caster.getLocation().clone(), 6.0, expire, level));
        caster.getWorld().playSound(caster.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.6f);
        caster.sendActionBar(Component.text("◎ [Cộng Hưởng Âm Thanh] Mở cầu cộng hưởng 5s!", NamedTextColor.AQUA, TextDecoration.BOLD));
    }

    private void triggerSonicSphereCheck(Player actor) {
        long now = System.currentTimeMillis();
        UUID uid = actor.getUniqueId();
        Location loc = actor.getLocation();
        for (SonicSphere s : activeSonicSpheres) {
            if (now > s.expireAt || s.casterUuid.equals(uid)) continue;
            if (!loc.getWorld().equals(s.center.getWorld()) || loc.distanceSquared(s.center) > s.radius * s.radius) continue;
            if (!checkAndSetCooldown(uid, "sonic_res_proc", 2)) continue;
            silenceUntil.put(uid, now + 2_000L);
            double dmg = 3.0 + s.level;
            actor.damage(dmg);
            actor.getWorld().spawnParticle(Particle.SONIC_BOOM, loc.clone().add(0, 1.0, 0), 1);
            actor.getWorld().playSound(loc, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 1.3f);
            actor.sendActionBar(Component.text("✖ [Cộng Hưởng] Dính sóng âm & Câm Lặng 2s!", NamedTextColor.DARK_AQUA));
            break;
        }
    }

    private void triggerSwampTrap(Player caster, int level) {
        LivingEntity target = findNearestEnemy(caster, 12.0);
        Location center = (target != null ? target.getLocation() : caster.getLocation()).getBlock().getLocation();
        List<Location> changed = new ArrayList<>();
        World world = center.getWorld();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                Location bl = center.clone().add(dx, -1, dz);
                if (!world.getBlockAt(bl).getType().isAir()) {
                    changed.add(bl);
                    for (Player p : world.getPlayers()) {
                        if (p.getLocation().distanceSquared(bl) <= 40 * 40) {
                            p.sendBlockChange(bl, Material.SOUL_SAND.createBlockData());
                        }
                    }
                }
            }
        }
        activeSwampTraps.add(new SwampTrapZone(caster.getUniqueId(), center, System.currentTimeMillis() + 5_000L, changed));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1));
        world.playSound(center, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.0f, 0.7f);
        caster.sendActionBar(Component.text("❖ [Bẫy Đầm Lầy] Bùn lầy ảo 5x5 (5s)!", NamedTextColor.DARK_GREEN, TextDecoration.BOLD));
    }

    private void restoreSwampVisuals(SwampTrapZone zone) {
        World w = zone.center.getWorld();
        if (w == null) return;
        for (Location bl : zone.changedBlocks) {
            org.bukkit.block.data.BlockData realData = w.getBlockAt(bl).getBlockData();
            for (Player p : w.getPlayers()) {
                p.sendBlockChange(bl, realData);
            }
        }
    }

    private void triggerLongNo(Player actor, LivingEntity target, int level, double baseDamage) {
        UUID uid = actor.getUniqueId();
        long now = System.currentTimeMillis();
        if (now > longNoExpire.getOrDefault(uid, 0L)) {
            longNoStacks.put(uid, 0);
        }
        int stacks = Math.min(5, longNoStacks.getOrDefault(uid, 0) + 1);
        longNoStacks.put(uid, stacks);
        longNoExpire.put(uid, now + 8_000L);

        double bonusDmg = baseDamage * (stacks * 0.12);
        if (stacks < 5) {
            applyTrueDamageSafe(actor, target, bonusDmg);
            actor.sendActionBar(Component.text("◈ [Long Nộ] Tích tầng: " + stacks + "/5", NamedTextColor.GOLD));
        } else {
            longNoStacks.put(uid, 0);
            double burst = 4.0 + level * 2.0 + bonusDmg;
            applyTrueDamageSafe(actor, target, burst);
            AttributeInstance attr = actor.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = attr != null ? attr.getValue() : 20.0;
            actor.setHealth(Math.min(maxHp, actor.getHealth() + 4.0));
            target.getWorld().spawnParticle(Particle.EXPLOSION, target.getLocation().add(0, 1.0, 0), 2);
            target.getWorld().playSound(target.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.9f, 1.4f);
            actor.sendActionBar(Component.text("✦ [Long Nộ] BÙNG NỔ LONG UY!", NamedTextColor.RED, TextDecoration.BOLD));
        }
    }

    private void triggerMirrorClone(Player caster, int level) {
        Location spawnLoc = caster.getLocation().clone();
        World w = spawnLoc.getWorld();
        ArmorStand clone = (ArmorStand) w.spawnEntity(spawnLoc, EntityType.ARMOR_STAND);
        clone.setGravity(false);
        clone.setBasePlate(false);
        clone.setArms(true);
        clone.customName(Component.text(caster.getName(), NamedTextColor.AQUA));
        clone.setCustomNameVisible(true);
        if (caster.getInventory().getHelmet() != null) clone.getEquipment().setHelmet(caster.getInventory().getHelmet().clone());
        if (caster.getInventory().getChestplate() != null) clone.getEquipment().setChestplate(caster.getInventory().getChestplate().clone());
        if (caster.getInventory().getLeggings() != null) clone.getEquipment().setLeggings(caster.getInventory().getLeggings().clone());
        if (caster.getInventory().getBoots() != null) clone.getEquipment().setBoots(caster.getInventory().getBoots().clone());
        clone.getPersistentDataContainer().set(mirrorCloneKey, PersistentDataType.BYTE, (byte) 1);

        activeMirrorClones.put(clone.getUniqueId(), new MirrorCloneData(caster.getUniqueId(), System.currentTimeMillis() + 4_000L));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0));
        Vector back = caster.getLocation().getDirection().setY(0).normalize().multiply(-1.05).setY(0.2);
        caster.setVelocity(back);
        w.playSound(spawnLoc, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.0f, 1.2f);
        caster.sendActionBar(Component.text("◈ [Kẻ Mang Gương] Phân thân ảo 4s!", NamedTextColor.AQUA));
    }

    private void triggerBloodDebt(Player caster, LivingEntity target, double initialDamage) {
        UUID tUid = target.getUniqueId();
        if (bloodDebts.containsKey(tUid)) return;
        bloodDebts.put(tUid, new BloodDebtData(caster.getUniqueId(), Math.max(0.0, initialDamage), target.getLocation().clone(), System.currentTimeMillis() + 5_000L));
        target.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, target.getLocation().add(0, 1.2, 0), 10, 0.3, 0.4, 0.3, 0.05);
        caster.sendActionBar(Component.text("☠ [Bom Nợ Máu] Đã gắn ấn nợ 5s!", NamedTextColor.DARK_RED));
    }

    private void detonateBloodDebt(UUID victimUid, BloodDebtData debt) {
        Entity e = Bukkit.getEntity(victimUid);
        if (!(e instanceof LivingEntity victim) || victim.isDead()) return;
        double total = debt.accumulated * 1.15;
        if (victim instanceof Player) total = Math.min(30.0, total);
        Player caster = Bukkit.getPlayer(debt.casterUuid);
        applyTrueDamageSafe(caster, victim, total);
        victim.getWorld().spawnParticle(Particle.EXPLOSION, victim.getLocation().add(0, 1.0, 0), 2);
        victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f);
    }

    private void triggerMeteorChain(Player caster, LivingEntity target) {
        long now = System.currentTimeMillis();
        UUID cUid = caster.getUniqueId();
        UUID tUid = target.getUniqueId();
        PendingChainHit prev = pendingChainHits.get(cUid);
        if (prev == null || now > prev.expireAt || prev.firstTargetUuid.equals(tUid)) {
            pendingChainHits.put(cUid, new PendingChainHit(tUid, now + 6_000L));
            caster.sendActionBar(Component.text("✦ [Dây Xích Sao Băng] Chờ mục tiêu thứ 2 (6s)!", NamedTextColor.YELLOW));
        } else {
            pendingChainHits.remove(cUid);
            activeMeteorChains.add(new MeteorChainLink(prev.firstTargetUuid, tUid, now + 7_000L));
            caster.playSound(caster.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.8f);
            caster.sendActionBar(Component.text("✦ [Dây Xích Sao Băng] Đã nối xích 2 mục tiêu (7s)!", NamedTextColor.GOLD, TextDecoration.BOLD));
        }
    }

    private void triggerParasiteMount(Player caster, int level) {
        LivingEntity target = findNearestEnemy(caster, 10.0);
        if (target == null) {
            caster.sendActionBar(Component.text("✖ Không có mục tiêu trong 10 block!", NamedTextColor.RED));
            return;
        }
        target.addPassenger(caster);
        parasiteHosts.put(caster.getUniqueId(), target.getUniqueId());
        caster.sendActionBar(Component.text("☠ [Kí Sinh] Đang bám ký sinh hút máu!", NamedTextColor.DARK_PURPLE));
        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                ticks++;
                if (!caster.isOnline() || caster.isDead() || !target.isValid() || target.isDead() || ticks > 4) {
                    parasiteHosts.remove(caster.getUniqueId());
                    cancel();
                    return;
                }
                double drain = 1.5 + level * 0.5;
                applyTrueDamageSafe(caster, target, drain);
                target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 30, 0));
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 0));
                AttributeInstance attr = caster.getAttribute(Attribute.MAX_HEALTH);
                double maxHp = attr != null ? attr.getValue() : 20.0;
                caster.setHealth(Math.min(maxHp, caster.getHealth() + drain));
                target.getWorld().spawnParticle(Particle.HEART, caster.getLocation().add(0, 1.2, 0), 3, 0.2, 0.2, 0.2, 0);
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void triggerWolfSoulPack(Player caster, int level) {
        World w = caster.getWorld();
        LivingEntity target = findNearestEnemy(caster, 16.0);
        int count = 2 + level;
        w.playSound(caster.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7f, 1.8f);
        List<UUID> spawned = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Location loc = caster.getLocation().clone().add(ThreadLocalRandom.current().nextDouble(-1.5, 1.5), 0.2, ThreadLocalRandom.current().nextDouble(-1.5, 1.5));
            Wolf wolf = (Wolf) w.spawnEntity(loc, EntityType.WOLF);
            wolf.setTamed(true);
            wolf.setOwner(caster);
            wolf.setCollarColor(DyeColor.CYAN);
            wolf.customName(Component.text("Lang Hồn", NamedTextColor.AQUA));
            wolf.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 300, 1));
            wolf.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 300, 1));
            wolf.getPersistentDataContainer().set(spiritWolfKey, PersistentDataType.STRING, caster.getUniqueId().toString());
            if (target != null) wolf.setTarget(target);
            spiritWolves.add(wolf.getUniqueId());
            spawned.add(wolf.getUniqueId());
        }
        caster.sendActionBar(Component.text("✦ [Lang Hồn] Triệu hồi " + count + " sói tinh linh (15s)!", NamedTextColor.AQUA));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (UUID u : spawned) {
                spiritWolves.remove(u);
                Entity e = Bukkit.getEntity(u);
                if (e != null) e.remove();
            }
        }, 300L);
    }

    private void triggerGravityFlip(Player caster, LivingEntity target, int level) {
        UUID tUid = target.getUniqueId();
        if (gravityFlipActive.contains(tUid)) return;
        gravityFlipActive.add(tUid);
        target.setVelocity(new Vector(0, 0.85, 0));
        if (target instanceof Player tp) {
            tp.setCooldown(Material.SHIELD, 60);
            tp.sendActionBar(Component.text("✖ [Đảo Lộn Trọng Lực] Bị khóa khiên 3s!", NamedTextColor.LIGHT_PURPLE));
        }
        caster.sendActionBar(Component.text("✦ [Đảo Lộn Trọng Lực] Hất bổng & kéo sầm!", NamedTextColor.LIGHT_PURPLE));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (target.isValid() && !target.isDead()) {
                target.setVelocity(new Vector(0, -1.5, 0));
                double slamDmg = 3.0 + level * 1.5;
                applyTrueDamageSafe(caster, target, slamDmg);
                target.getWorld().playSound(target.getLocation(), Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.0f, 1.0f);
            }
            gravityFlipActive.remove(tUid);
        }, 30L);
    }

    private void triggerEternalPrison(Player caster, int level) {
        LivingEntity target = findNearestEnemy(caster, 12.0);
        if (target == null) {
            caster.sendActionBar(Component.text("✖ Không tìm thấy mục tiêu trong 12 block!", NamedTextColor.RED));
            return;
        }
        long durMs = (4L + level) * 1_000L;
        Location center = target.getLocation().clone();
        activePrisons.put(target.getUniqueId(), new PrisonTrap(center, 2.2, System.currentTimeMillis() + durMs));
        center.getWorld().playSound(center, Sound.BLOCK_BEACON_DEACTIVATE, 1.2f, 0.6f);
        caster.sendActionBar(Component.text("⛓ [Ngục Tù Vĩnh Hằng] Giam giữ " + (4 + level) + "s!", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
    }

    private void triggerMedusaGaze(Player caster, int level) {
        medusaAuraUntil.put(caster.getUniqueId(), System.currentTimeMillis() + 4_000L);
        caster.getWorld().playSound(caster.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7f, 0.5f);
        caster.sendActionBar(Component.text("◈ [Ánh Mắt Medusa] Bật 4s — kẻ nhìn thẳng sẽ hóa đá!", NamedTextColor.GREEN, TextDecoration.BOLD));
    }

    private void triggerSilenceZone(Player caster, int level) {
        activeSilenceZones.add(new SilenceZone(caster.getLocation().clone(), 7.0, System.currentTimeMillis() + 6_000L));
        caster.getWorld().playSound(caster.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.2f, 1.0f);
        caster.sendActionBar(Component.text("🔇 [Vùng Tĩnh Lặng] Khóa kỹ năng bán kính 7 block (6s)!", NamedTextColor.DARK_GRAY, TextDecoration.BOLD));
    }

    private void triggerMirrorSkill(Player caster) {
        CopiedSkillData data = copiedSkills.remove(caster.getUniqueId());
        if (data == null || System.currentTimeMillis() > data.expireAt) {
            caster.sendActionBar(Component.text("✖ Chưa ghi nhớ kỹ năng nào để sao chép!", NamedTextColor.GRAY));
            return;
        }
        CustomEnchant ce = getEnchant(data.enchantId);
        if (ce == null) return;
        if (isForbiddenEnchant(ce.getId())) {
            caster.setHealth(Math.max(1.0, caster.getHealth() * 0.60));
            caster.sendActionBar(Component.text("⚠ [Sao Chép Cấm Kỵ] Mất 40% HP hiện tại!", NamedTextColor.DARK_RED));
        }
        LivingEntity target = findNearestEnemy(caster, 16.0);
        executeActions(caster, target, caster.getInventory().getItemInMainHand(), ce, Math.max(1, data.level), 6.0);
        caster.sendActionBar(Component.text("✦ [Sao Chép Bóng Ma] Tái hiện: " + ce.getDisplayName() + "!", NamedTextColor.LIGHT_PURPLE));
    }

    private void triggerTimeParadox(Player caster) {
        UUID uid = caster.getUniqueId();
        TimeAnchorData existing = timeAnchors.get(uid);
        if (existing != null && System.currentTimeMillis() <= existing.expireAt) {
            triggerTimeRewind(caster);
            return;
        }
        timeAnchors.put(uid, new TimeAnchorData(caster.getLocation().clone(), caster.getHealth(), System.currentTimeMillis() + 5_000L));
        caster.playSound(caster.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1.0f, 1.4f);
        caster.sendActionBar(Component.text("⌛ [Nghịch Lý Thời Gian] Đã lưu điểm neo (5s)!", NamedTextColor.AQUA));
    }

    private void triggerTimeRewind(Player caster) {
        TimeAnchorData anchor = timeAnchors.remove(caster.getUniqueId());
        if (anchor == null) return;
        double lost = Math.max(0.0, anchor.health - caster.getHealth());
        caster.teleport(anchor.loc);
        AttributeInstance attr = caster.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = attr != null ? attr.getValue() : 20.0;
        caster.setHealth(Math.min(maxHp, caster.getHealth() + lost * 0.50));
        caster.getWorld().spawnParticle(Particle.PORTAL, anchor.loc.clone().add(0, 1.0, 0), 25, 0.5, 0.6, 0.5, 0.2);
        caster.playSound(anchor.loc, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.5f);
        caster.sendActionBar(Component.text("⌛ [Nghịch Lý Thời Gian] Tua ngược & hồi 50% máu đã mất!", NamedTextColor.GOLD, TextDecoration.BOLD));
    }

    private void triggerArbiterScale(Player caster) {
        LivingEntity target = findNearestEnemy(caster, 12.0);
        if (target == null) {
            caster.sendActionBar(Component.text("✖ Không có mục tiêu trong 12 block!", NamedTextColor.RED));
            return;
        }
        double avg = (caster.getHealth() + target.getHealth()) / 2.0;
        AttributeInstance cAttr = caster.getAttribute(Attribute.MAX_HEALTH);
        double cMax = cAttr != null ? cAttr.getValue() : 20.0;
        AttributeInstance tAttr = target.getAttribute(Attribute.MAX_HEALTH);
        double tMax = tAttr != null ? tAttr.getValue() : 20.0;
        double tFloor = Math.max(1.0, target.getHealth() - tMax * 0.50);
        double newTargetHp = Math.min(tMax, Math.max(tFloor, avg));
        double newCasterHp = Math.min(cMax, Math.max(1.0, avg));

        caster.setHealth(newCasterHp);
        target.setHealth(newTargetHp);
        caster.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1));
        target.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1));
        caster.getWorld().playSound(caster.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.2f);
        caster.sendActionBar(Component.text("⚖ [Cán Cân Trọng Tài] Đã cân bằng sinh lực!", NamedTextColor.YELLOW, TextDecoration.BOLD));
    }

    private void tickDot2States() {
        long now = System.currentTimeMillis();

        activeSilenceZones.removeIf(z -> {
            if (now > z.expireAt) return true;
            z.center.getWorld().spawnParticle(Particle.SQUID_INK, z.center.clone().add(0, 1.0, 0), 10, z.radius * 0.4, 0.5, z.radius * 0.4, 0.02);
            return false;
        });

        activeSonicSpheres.removeIf(s -> {
            if (now > s.expireAt) return true;
            s.center.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, s.center.clone().add(0, 1.0, 0), 12, s.radius * 0.4, 0.8, s.radius * 0.4, 0.02);
            return false;
        });

        activeSwampTraps.removeIf(z -> {
            if (now > z.expireAt) {
                restoreSwampVisuals(z);
                return true;
            }
            z.center.getWorld().spawnParticle(Particle.SQUID_INK, z.center.clone().add(0, 0.2, 0), 6, 1.5, 0.1, 1.5, 0.01);
            return false;
        });

        activePrisons.entrySet().removeIf(entry -> {
            PrisonTrap trap = entry.getValue();
            Entity e = Bukkit.getEntity(entry.getKey());
            if (now > trap.expireAt || !(e instanceof LivingEntity le) || le.isDead()) return true;
            le.damage(2.0);
            trap.center.getWorld().spawnParticle(Particle.PORTAL, trap.center.clone().add(0, 1.2, 0), 14, 1.1, 1.0, 1.1, 0.05);
            return false;
        });

        activeMirrorClones.entrySet().removeIf(entry -> {
            if (now > entry.getValue().expireAt) {
                Entity e = Bukkit.getEntity(entry.getKey());
                if (e != null) e.remove();
                return true;
            }
            return false;
        });

        Iterator<Map.Entry<UUID, BloodDebtData>> debtIt = bloodDebts.entrySet().iterator();
        while (debtIt.hasNext()) {
            Map.Entry<UUID, BloodDebtData> entry = debtIt.next();
            BloodDebtData d = entry.getValue();
            Entity e = Bukkit.getEntity(entry.getKey());
            boolean escaped = (e != null && e.getWorld().equals(d.startLoc.getWorld()) && e.getLocation().distanceSquared(d.startLoc) > 18.0 * 18.0);
            if (now > d.expireAt || escaped) {
                detonateBloodDebt(entry.getKey(), d);
                debtIt.remove();
            }
        }

        activeMeteorChains.removeIf(link -> {
            if (now > link.expireAt) return true;
            Entity ea = Bukkit.getEntity(link.a);
            Entity eb = Bukkit.getEntity(link.b);
            if (!(ea instanceof LivingEntity la) || !(eb instanceof LivingEntity lb) || la.isDead() || lb.isDead()) return true;
            if (!la.getWorld().equals(lb.getWorld())) return true;
            double dist = la.getLocation().distance(lb.getLocation());
            if (dist > 6.0) {
                Vector pullA = lb.getLocation().toVector().subtract(la.getLocation().toVector()).normalize().multiply(0.45).setY(0.15);
                Vector pullB = la.getLocation().toVector().subtract(lb.getLocation().toVector()).normalize().multiply(0.45).setY(0.15);
                la.setVelocity(pullA);
                lb.setVelocity(pullB);
            }
            Location mid = la.getLocation().toVector().midpoint(lb.getLocation().toVector()).toLocation(la.getWorld()).add(0, 1.0, 0);
            la.getWorld().spawnParticle(Particle.END_ROD, mid, 4, 0.3, 0.3, 0.3, 0.02);
            return false;
        });

        for (Map.Entry<UUID, Long> entry : new ArrayList<>(medusaAuraUntil.entrySet())) {
            if (now > entry.getValue()) {
                medusaAuraUntil.remove(entry.getKey());
                continue;
            }
            Player caster = Bukkit.getPlayer(entry.getKey());
            if (caster == null || !caster.isOnline()) continue;
            for (Entity near : caster.getNearbyEntities(10.0, 5.0, 10.0)) {
                if (!(near instanceof LivingEntity enemy) || enemy.getUniqueId().equals(caster.getUniqueId())) continue;
                Vector toCaster = caster.getEyeLocation().toVector().subtract(enemy.getEyeLocation().toVector()).normalize();
                if (enemy.getLocation().getDirection().dot(toCaster) > 0.72) {
                    petrifiedUntil.put(enemy.getUniqueId(), now + 2_500L);
                    enemy.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 50, 2));
                    enemy.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 50, 1));
                    enemy.getWorld().spawnParticle(Particle.BLOCK, enemy.getLocation().add(0, 1.2, 0), 8, 0.3, 0.4, 0.3, 0.05, Material.STONE.createBlockData());
                }
            }
        }

        petrifiedUntil.entrySet().removeIf(e -> now > e.getValue());
        timeAnchors.entrySet().removeIf(e -> now > e.getValue().expireAt);
        pendingChainHits.entrySet().removeIf(e -> now > e.getValue().expireAt);
        copiedSkills.entrySet().removeIf(e -> now > e.getValue().expireAt);
    }

    private LivingEntity findNearestEnemy(Player caster, double radius) {
        LivingEntity best = null;
        double bestDistSq = radius * radius;
        for (Entity e : caster.getNearbyEntities(radius, radius * 0.6, radius)) {
            if (!(e instanceof LivingEntity le) || le.getUniqueId().equals(caster.getUniqueId()) || le.isDead()) continue;
            if (e instanceof ArmorStand) continue;
            if (e instanceof Wolf wolf && wolf.getPersistentDataContainer().has(spiritWolfKey, PersistentDataType.STRING)) continue;
            double dSq = e.getLocation().distanceSquared(caster.getLocation());
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = le;
            }
        }
        return best;
    }

    private void applyTrueDamageSafe(Player actor, LivingEntity target, double amount) {
        if (target == null || target.isDead() || amount <= 0) return;
        UUID tUid = target.getUniqueId();
        damageRecursionGuard.add(tUid);
        if (actor != null) damageRecursionGuard.add(actor.getUniqueId());
        try {
            if (actor != null) {
                target.damage(amount, actor);
            } else {
                target.damage(amount);
            }
        } finally {
            damageRecursionGuard.remove(tUid);
            if (actor != null) damageRecursionGuard.remove(actor.getUniqueId());
        }
    }

    // === V2.0.1: Xác nhận đổi sách kỹ năng (1 trang bị = 1 kỹ năng) ===
    private final java.util.Map<String, Long> pendingSkillReplace = new java.util.concurrent.ConcurrentHashMap<>();

    public boolean isSkillEnchant(CustomEnchant ce) {
        if (ce == null) return false;
        String t = ce.getTrigger();
        if (t == null) return false;
        String up = t.toUpperCase(java.util.Locale.ROOT);
        return ce.isActiveSkill()
                || up.equals("INTERACT")
                || up.equals("SHIFT_RIGHT_CLICK")
                || up.equals("RIGHT_CLICK")
                || isForbiddenEnchant(ce.getId());
    }

    private String findExistingSkillId(Map<String, Integer> current, String excludeId) {
        for (String existingId : current.keySet()) {
            if (existingId.equalsIgnoreCase(excludeId)) continue;
            CustomEnchant existingCe = getEnchant(existingId);
            if (isSkillEnchant(existingCe)) {
                return existingId;
            }
        }
        return null;
    }

}

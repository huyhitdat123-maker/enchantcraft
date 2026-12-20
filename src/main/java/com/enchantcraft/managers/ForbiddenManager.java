package com.enchantcraft.managers;

import com.enchantcraft.EnchantCraftPlugin;
import com.enchantcraft.EnchantManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class ForbiddenManager implements Listener {

    private final EnchantCraftPlugin plugin;

    // Danh sách 7 tuyệt học Cấm Kỵ độc bản toàn server
    public static final Set<String> FORBIDDEN_IDS = Set.of(
            "vu_dieu_nguyen_tu",
            "van_kiem_trieu_lai",
            "thich_nghi",
            "mat_kiem_soat",
            "sat_thu",
            "hien_te",
            "kiem_chi_cuc_tieu_thien"
    );

    // Lưu chủ sở hữu duy nhất của từng Cấm Kỵ: enchantId -> ownerUUID
    private final Map<String, UUID> claimedForbidden = new HashMap<>();

    // Trạng thái Thích Nghi của từng người chơi
    private final Map<UUID, AdaptationState> adaptationStates = new HashMap<>();

    // Người chơi đang trong trạng thái Mất Kiểm Soát
    private final Set<UUID> rampagingPlayers = new HashSet<>();

    private final File dataFile;

    private static class AdaptationState {
        final Map<String, Integer> stacksBySource = new HashMap<>();
        long lastDamageMillis = System.currentTimeMillis();
    }

    public ForbiddenManager(EnchantCraftPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "forbidden_owners.yml");
        loadData();
    }

    // =========================================================================
    // QUẢN LÝ SỞ HỮU ĐỘC BẢN CẤM KỴ
    // =========================================================================

    public boolean isForbidden(String enchantId) {
        return enchantId != null && FORBIDDEN_IDS.contains(enchantId.toLowerCase(Locale.ROOT));
    }

    public Set<String> getAllForbiddenIds() {
        return Collections.unmodifiableSet(FORBIDDEN_IDS);
    }

    public Map<String, UUID> getAllOwners() {
        return Collections.unmodifiableMap(claimedForbidden);
    }

    public boolean isAlreadyClaimed(String enchantId) {
        if (enchantId == null) return false;
        return claimedForbidden.containsKey(enchantId.toLowerCase(Locale.ROOT));
    }

    public UUID getOwner(String enchantId) {
        if (enchantId == null) return null;
        return claimedForbidden.get(enchantId.toLowerCase(Locale.ROOT));
    }

    public String getOwnerDisplayName(String enchantId) {
        UUID owner = getOwner(enchantId);
        if (owner == null) return null;
        String name = Bukkit.getOfflinePlayer(owner).getName();
        return (name != null && !name.isEmpty()) ? name : "Đã có chủ";
    }

    public String getPlayerForbidden(UUID playerUuid) {
        if (playerUuid == null) return null;
        for (Map.Entry<String, UUID> entry : claimedForbidden.entrySet()) {
            if (playerUuid.equals(entry.getValue())) {
                return entry.getKey();
            }
        }
        return null;
    }

    public boolean canHoldForbidden(Player player, String enchantId) {
        if (player == null || enchantId == null) return false;
        String key = enchantId.toLowerCase(Locale.ROOT);
        if (!FORBIDDEN_IDS.contains(key)) return true;

        UUID currentOwner = claimedForbidden.get(key);
        if (currentOwner != null && !currentOwner.equals(player.getUniqueId())) {
            return false;
        }

        String ownedByPlayer = getPlayerForbidden(player.getUniqueId());
        return ownedByPlayer == null || ownedByPlayer.equals(key);
    }

    public void claimForbidden(Player player, String enchantId) {
        if (player == null || enchantId == null) return;
        String key = enchantId.toLowerCase(Locale.ROOT);
        if (!FORBIDDEN_IDS.contains(key)) return;

        claimedForbidden.put(key, player.getUniqueId());
        saveData();
    }

    public void releaseForbidden(String enchantId) {
        release(enchantId);
    }

    public void releaseForbidden(Player player, String enchantId) {
        if (enchantId == null) return;
        String key = enchantId.toLowerCase(Locale.ROOT);
        UUID owner = claimedForbidden.get(key);
        if (owner == null || player == null || owner.equals(player.getUniqueId()) || player.isOp()) {
            if (claimedForbidden.remove(key) != null) {
                saveData();
            }
        }
    }

    public void releaseForbidden(UUID playerUuid, String enchantId) {
        if (enchantId == null) return;
        String key = enchantId.toLowerCase(Locale.ROOT);
        UUID owner = claimedForbidden.get(key);
        if (owner == null || playerUuid == null || owner.equals(playerUuid)) {
            if (claimedForbidden.remove(key) != null) {
                saveData();
            }
        }
    }

    public boolean release(String enchantId) {
        if (enchantId == null) return false;
        if (claimedForbidden.remove(enchantId.toLowerCase(Locale.ROOT)) != null) {
            saveData();
            return true;
        }
        return false;
    }

    public boolean releaseOwner(String enchantId) {
        return release(enchantId);
    }

    public boolean unclaim(String enchantId) {
        return release(enchantId);
    }

    public boolean reset(String enchantId) {
        return release(enchantId);
    }

    public boolean removeOwner(String enchantId) {
        return release(enchantId);
    }

    public void releasePlayerForbidden(Player player) {
        if (player != null) {
            releasePlayerForbidden(player.getUniqueId());
        }
    }

    public void releasePlayerForbidden(UUID playerUuid) {
        if (playerUuid == null) return;
        if (claimedForbidden.entrySet().removeIf(entry -> playerUuid.equals(entry.getValue()))) {
            saveData();
        }
    }

    public void resetAll() {
        resetAllForbidden();
    }

    public void resetAllForbidden() {
        claimedForbidden.clear();
        adaptationStates.clear();
        rampagingPlayers.clear();
        saveData();
    }

    // =========================================================================
    // CẬP NHẬT TRẠNG THÁI MỖI GIÂY (GỌI TỪ EnchantManager.tickPassives)
    // =========================================================================

    public void tickForbiddenStates() {
        long now = System.currentTimeMillis();

        // v2.0.0: Giảm thời gian reset từ 15s -> 12s để có cửa sổ khắc chế rõ ràng hơn
        adaptationStates.entrySet().removeIf(entry -> {
            if (now - entry.getValue().lastDamageMillis >= 12_000L) {
                Player p = Bukkit.getPlayer(entry.getKey());
                if (p != null && p.isOnline()) {
                    p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 1.3f);
                    p.sendActionBar(Component.text("☸ [Thích Nghi] Đã đặt lại tầng thích nghi sau 12s!", NamedTextColor.GRAY));
                }
                return true;
            }
            return false;
        });
    }

    // =========================================================================
    // KỸ NĂNG CẤM KỴ: MẤT KIỂM SOÁT (OUT OF CONTROL) — v2.0.0 CÂN BẰNG
    // =========================================================================

    public void triggerOutOfControl(Player player) {
        UUID uuid = player.getUniqueId();
        if (rampagingPlayers.contains(uuid)) {
            player.sendActionBar(Component.text("✖ Bạn đang trong trạng thái Mất Kiểm Soát!", NamedTextColor.DARK_RED));
            return;
        }

        rampagingPlayers.add(uuid);
        Location loc = player.getLocation();
        loc.getWorld().playSound(loc, Sound.ENTITY_WITHER_SPAWN, 1.3f, 0.7f);
        loc.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, loc.clone().add(0, 1, 0), 45, 0.8, 1.0, 0.8, 0.08);

        Bukkit.broadcast(Component.text("☠ [Cấm Kỵ] ", NamedTextColor.DARK_RED, TextDecoration.BOLD)
                .append(Component.text(player.getName(), NamedTextColor.RED, TextDecoration.BOLD))
                .append(Component.text(" đã rơi vào trạng thái MẤT KIỂM SOÁT!", NamedTextColor.DARK_RED)));

        // v2.0.0: Đúng 8s (160 ticks), giảm Strength IV -> III, giảm phản phệ 4s -> 3s
        player.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 160, 2));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 2));
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 160, 2));
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 160, 2));
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 160, 3));

        // Tăng tầm quét mục tiêu 16 -> 24 block
        LivingEntity nearest = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : player.getNearbyEntities(24.0, 10.0, 24.0)) {
            if (e instanceof LivingEntity le && le != player && !(le instanceof ArmorStand) && !le.isDead()) {
                double d = le.getLocation().distanceSquared(player.getLocation());
                if (d < bestDist) {
                    bestDist = d;
                    nearest = le;
                }
            }
        }
        plugin.getEnchantManager().forceTriggerAllActiveSkills(player, nearest);

        new BukkitRunnable() {
            @Override
            public void run() {
                rampagingPlayers.remove(uuid);
                if (player.isOnline() && !player.isDead()) {
                    player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                    player.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 1));
                    player.sendActionBar(Component.text("☠ [Mất Kiểm Soát] Hết trạng thái cuồng bạo, phản phệ 3s!", NamedTextColor.RED));
                }
            }
        }.runTaskLater(plugin, 160L);
    }

    // =========================================================================
    // SỰ KIỆN BỊ ĐỘNG CỦA CẤM KỴ (THÍCH NGHI, SÁT THỦ, CHỐNG NHẶT TRÙNG)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAdaptationDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;

        EnchantManager em = plugin.getEnchantManager();
        boolean hasThichNghi = em.hasArmorEnchant(player, "thich_nghi")
                || em.getEnchantLevel(player.getInventory().getItemInMainHand(), "thich_nghi") > 0;
        if (!hasThichNghi || !canHoldForbidden(player, "thich_nghi")) return;

        boolean isPvp = isPlayerAttack(event);
        String sourceKey = resolveDamageSourceKey(event);
        AdaptationState state = adaptationStates.computeIfAbsent(player.getUniqueId(), k -> new AdaptationState());
        state.lastDamageMillis = System.currentTimeMillis();

        // v2.0.0: Tách trần kháng PvP 70% (17.5%/tầng) và PvE 80% (20%/tầng)
        double perStack = isPvp ? 0.175 : 0.20;
        double cap = isPvp ? 0.70 : 0.80;

        int currentStacks = state.stacksBySource.getOrDefault(sourceKey, 0);
        if (currentStacks > 0) {
            double reduction = Math.min(cap, currentStacks * perStack);
            event.setDamage(event.getDamage() * (1.0 - reduction));
        }

        int nextStacks = Math.min(4, currentStacks + 1);
        state.stacksBySource.put(sourceKey, nextStacks);

        player.getWorld().spawnParticle(Particle.WAX_ON, player.getLocation().add(0, 2.3, 0), 8, 0.35, 0.1, 0.35, 0);
        if (nextStacks > currentStacks) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.6f);
        }
        int pct = (int) Math.round(Math.min(cap, nextStacks * perStack) * 100.0);
        player.sendActionBar(Component.text("☸ [Thích Nghi] Kháng " + sourceKey + (isPvp ? " (PvP)" : "") + ": " + pct + "%",
                NamedTextColor.GOLD, TextDecoration.BOLD));
    }

    private boolean isPlayerAttack(EntityDamageEvent event) {
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            if (damager instanceof Player) return true;
            if (damager instanceof Projectile proj && proj.getShooter() instanceof Player) return true;
        }
        return false;
    }

    private String resolveDamageSourceKey(EntityDamageEvent event) {
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) {
                return shooter.getType().name();
            }
            return damager.getType().name();
        }
        return event.getCause().name();
    }

    @EventHandler
    public void onForbiddenKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;

        EnchantManager em = plugin.getEnchantManager();
        ItemStack hand = killer.getInventory().getItemInMainHand();

        if (em.getEnchantLevel(hand, "sat_thu") > 0 && canHoldForbidden(killer, "sat_thu")) {
            killer.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 2));
            killer.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 80, 2));
            // v2.0.0: Thêm tàng hình 3s thoát giao tranh đúng chất Sát Thủ
            killer.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0));
            killer.sendActionBar(Component.text("🗡 [Sát Thủ] Huyết sát bộc phát (+Ẩn thân 3s)!", NamedTextColor.DARK_RED, TextDecoration.BOLD));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickupForbidden(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        ItemStack stack = event.getItem().getItemStack();
        String forbiddenId = plugin.getEnchantManager().getForbiddenKeyOnItem(stack);
        if (forbiddenId == null) return;

        if (!player.isOp() && !player.hasPermission("enchantcraft.admin") && !canHoldForbidden(player, forbiddenId)) {
            event.setCancelled(true);
            player.sendActionBar(Component.text("✖ Bạn không thể nhặt vật phẩm chứa Cấm Kỵ này!", NamedTextColor.RED));
            return;
        }

        if (!isAlreadyClaimed(forbiddenId)) {
            claimForbidden(player, forbiddenId);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onClickForbiddenInChest(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;

        String forbiddenId = plugin.getEnchantManager().getForbiddenKeyOnItem(clicked);
        if (forbiddenId == null) return;

        if (!player.isOp() && !player.hasPermission("enchantcraft.admin") && !canHoldForbidden(player, forbiddenId)) {
            event.setCancelled(true);
            player.sendMessage("§4§l[Cấm Kỵ] §cBạn không đủ tư cách hoặc đã sở hữu một tuyệt học Cấm Kỵ khác!");
            return;
        }

        if (!isAlreadyClaimed(forbiddenId)) {
            claimForbidden(player, forbiddenId);
        }
    }

    // =========================================================================
    // LƯU & TẢI DỮ LIỆU CHỦ SỞ HỮU CẤM KỴ
    // =========================================================================

    public void load() {
        loadData();
    }

    public void reload() {
        loadData();
    }

    public void save() {
        saveData();
    }

    public void loadData() {
        claimedForbidden.clear();
        if (!dataFile.exists()) return;

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection sec = cfg.getConfigurationSection("claimed");
        if (sec == null) return;

        for (String key : sec.getKeys(false)) {
            String rawUuid = sec.getString(key);
            if (rawUuid == null || rawUuid.isEmpty()) continue;
            try {
                claimedForbidden.put(key.toLowerCase(Locale.ROOT), UUID.fromString(rawUuid));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void saveData() {
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            YamlConfiguration cfg = new YamlConfiguration();
            for (Map.Entry<String, UUID> entry : claimedForbidden.entrySet()) {
                cfg.set("claimed." + entry.getKey(), entry.getValue().toString());
            }
            cfg.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Khong the luu file forbidden_owners.yml: " + e.getMessage());
        }
    }
}

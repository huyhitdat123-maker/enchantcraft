package com.enchantcraft.managers;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ForbiddenManager implements Listener {

    private final JavaPlugin plugin;
    private final File file;
    private FileConfiguration config;
    private final NamespacedKey customEnchantsKey;

    // Danh sách toàn bộ tuyệt học Cấm Kỵ độc bản (4 bản cũ + 2 bản mới)
    public static final Set<String> FORBIDDEN_IDS = Set.of(
            "vu_dieu_nguyen_tu",
            "van_kiem_trieu_lai",
            "thich_nghi",
            "mat_kiem_soat",
            "sat_thu",
            "hien_te"
    );

    public static final Set<String> FORBIDDEN_KEYS = FORBIDDEN_IDS;

    private static final Map<String, String> FORBIDDEN_TITLES = Map.of(
            "vu_dieu_nguyen_tu", "&4&l[Vũ Điệu Nguyên Tử] &r",
            "van_kiem_trieu_lai", "&c&l[Vạn Kiếm Triều Lai] &r",
            "thich_nghi", "&5&l[Thích Nghi] &r",
            "mat_kiem_soat", "&4&l[Mất Kiểm Soát] &r",
            "sat_thu", "&8&l[Sát Thủ] &r",
            "hien_te", "&c&l[Hiến Tế] &r"
    );

    // Map<EnchantID, OwnerUUID>
    private final Map<String, UUID> owners = new ConcurrentHashMap<>();

    // Trạng thái cuồng nộ Mất Kiểm Soát (8 giây)
    private final Set<UUID> outOfControlPlayers = ConcurrentHashMap.newKeySet();

    // Trạng thái Thích Nghi: Map<PlayerUUID, Map<SourceKey, HitCount>>
    private final Map<UUID, Map<String, Integer>> adaptCounts = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastDamageTakenTime = new ConcurrentHashMap<>();

    public ForbiddenManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "forbidden_owners.yml");
        this.customEnchantsKey = new NamespacedKey(plugin, "custom_enchants");
        load();
    }

    public void load() {
        if (!file.exists()) {
            try {
                if (file.getParentFile() != null) {
                    file.getParentFile().mkdirs();
                }
                file.createNewFile();
            } catch (IOException ignored) {}
        }
        config = YamlConfiguration.loadConfiguration(file);
        owners.clear();
        for (String id : FORBIDDEN_IDS) {
            String raw = config.getString("owners." + id);
            if (raw != null && !raw.isEmpty()) {
                try {
                    owners.put(id, UUID.fromString(raw));
                } catch (IllegalArgumentException ignored) {}
            }
        }
    }

    public void save() {
        for (String id : FORBIDDEN_IDS) {
            UUID uuid = owners.get(id);
            config.set("owners." + id, uuid != null ? uuid.toString() : null);
        }
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Không thể lưu forbidden_owners.yml: " + e.getMessage());
        }
    }

    public boolean isForbidden(String enchantId) {
        return enchantId != null && FORBIDDEN_IDS.contains(enchantId.toLowerCase(Locale.ROOT));
    }

    /**
     * Kiểm tra sách Cấm Kỵ đã có chủ sở hữu hay chưa (gọi bởi EnchantManager)
     */
    public boolean isAlreadyClaimed(String enchantId) {
        if (enchantId == null) return false;
        return owners.containsKey(enchantId.toLowerCase(Locale.ROOT));
    }

    public boolean hasOwner(String enchantId) {
        return isAlreadyClaimed(enchantId);
    }

    public UUID getOwner(String enchantId) {
        if (enchantId == null) return null;
        return owners.get(enchantId.toLowerCase(Locale.ROOT));
    }

    public String getOwnerName(String enchantId) {
        UUID uuid = getOwner(enchantId);
        if (uuid == null) return null;
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name != null ? name : uuid.toString();
    }

    public String getOwnedForbidden(UUID playerUuid) {
        for (Map.Entry<String, UUID> entry : owners.entrySet()) {
            if (entry.getValue().equals(playerUuid)) {
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * Kiểm tra và xác nhận quyền sở hữu tuyệt học Cấm Kỵ cho người chơi (gọi bởi EnchantManager)
     */
    public boolean canHoldForbidden(Player player, String enchantId) {
        if (enchantId == null) return false;
        String id = enchantId.toLowerCase(Locale.ROOT);
        if (!isForbidden(id)) return true;
        if (player == null) return false;

        UUID owner = owners.get(id);
        if (owner != null) {
            return owner.equals(player.getUniqueId()) || player.isOp();
        }

        // Nếu chưa có chủ: mỗi người chơi thường chỉ giữ tối đa 1 tuyệt học Cấm Kỵ
        if (!player.isOp() && getOwnedForbidden(player.getUniqueId()) != null) {
            return false;
        }

        claimOwner(id, player.getUniqueId());
        updateTabTitle(player);
        return true;
    }

    public boolean canUse(Player player, String enchantId) {
        return canHoldForbidden(player, enchantId);
    }

    /**
     * Gán quyền sở hữu tuyệt học Cấm Kỵ cho người chơi (gọi bởi EnchantManager)
     */
    public void claimForbidden(Player player, String enchantId) {
        if (player == null || enchantId == null) return;
        String id = enchantId.toLowerCase(Locale.ROOT);
        if (!isForbidden(id)) return;
        if (owners.containsKey(id) && !player.isOp()) {
            return;
        }
        claimOwner(id, player.getUniqueId());
        updateTabTitle(player);
    }

    public void claimForbidden(String enchantId, UUID playerUuid) {
        claimOwner(enchantId, playerUuid);
    }

    public void claimOwner(String enchantId, UUID playerUuid) {
        if (enchantId == null || playerUuid == null) return;
        String id = enchantId.toLowerCase(Locale.ROOT);
        if (!isForbidden(id)) return;
        owners.put(id, playerUuid);
        save();
        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null) {
            updateTabTitle(online);
        }
    }

    /**
     * Giải phóng quyền sở hữu tuyệt học Cấm Kỵ khi phân rã/gỡ phép (gọi bởi CentralGuiManager tại dòng 495)
     */
    public void releaseForbidden(Player player, String enchantId) {
        if (enchantId == null) return;
        String id = enchantId.toLowerCase(Locale.ROOT);
        UUID currentOwner = owners.get(id);
        if (currentOwner != null && (player == null || player.isOp() || currentOwner.equals(player.getUniqueId()))) {
            releaseOwner(id);
        }
    }

    public void releaseForbidden(UUID playerUuid, String enchantId) {
        if (enchantId == null) return;
        String id = enchantId.toLowerCase(Locale.ROOT);
        UUID currentOwner = owners.get(id);
        if (currentOwner != null && (playerUuid == null || currentOwner.equals(playerUuid))) {
            releaseOwner(id);
        }
    }

    public void releaseForbidden(String enchantId) {
        releaseOwner(enchantId);
    }

    public void releaseOwner(String enchantId) {
        if (enchantId == null) return;
        UUID oldOwner = owners.remove(enchantId.toLowerCase(Locale.ROOT));
        save();
        if (oldOwner != null) {
            Player online = Bukkit.getPlayer(oldOwner);
            if (online != null) {
                updateTabTitle(online);
            }
        }
    }

    public void resetAll() {
        owners.clear();
        adaptCounts.clear();
        lastDamageTakenTime.clear();
        save();
        for (Player p : Bukkit.getOnlinePlayers()) {
            updateTabTitle(p);
        }
    }

    /**
     * Cập nhật và dọn dẹp trạng thái Thích Nghi mỗi giây (gọi bởi EnchantManager.tickPassives)
     */
    public void tickForbiddenStates() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = lastDamageTakenTime.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            if (now - entry.getValue() >= 15_000L) {
                UUID uuid = entry.getKey();
                it.remove();
                adaptCounts.remove(uuid);
                Player p = Bukkit.getPlayer(uuid);
                if (p != null && p.isOnline()) {
                    p.sendActionBar(Component.text("🌀 Trạng thái Thích Nghi đã đặt lại sau 15 giây không giao tranh.", NamedTextColor.GRAY));
                }
            }
        }
    }

    /**
     * Kích hoạt trạng thái cuồng nộ "Mất Kiểm Soát" trong 8 giây (gọi bởi EnchantManager)
     */
    public void triggerOutOfControl(Player player) {
        if (player == null || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        if (!outOfControlPlayers.add(uuid)) return;

        player.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 160, 2, true, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 1, true, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 160, 1, true, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 160, 0, true, false));

        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.8f);
        player.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, player.getLocation().add(0, 1, 0), 30, 0.6, 0.8, 0.6, 0.08);
        player.sendMessage(Component.text("☠ MẤT KIỂM SOÁT! Bạn rơi vào trạng thái cuồng nộ trong 8 giây!", NamedTextColor.DARK_RED, TextDecoration.BOLD));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || ticks >= 160) {
                    outOfControlPlayers.remove(uuid);
                    cancel();
                    return;
                }
                player.swingMainHand();
                player.getWorld().spawnParticle(Particle.SWEEP_ATTACK, player.getLocation().add(0, 1.1, 0), 3, 1.2, 0.4, 1.2, 0);
                for (Entity entity : player.getNearbyEntities(4.0, 3.0, 4.0)) {
                    if (entity instanceof LivingEntity target && !entity.equals(player)) {
                        target.damage(6.0, player);
                    }
                }
                ticks += 10;
            }
        }.runTaskTimer(plugin, 5L, 10L);
    }

    public boolean isOutOfControl(UUID playerUuid) {
        return outOfControlPlayers.contains(playerUuid);
    }

    /**
     * Cập nhật danh hiệu Cấm Kỵ trên danh sách Tab
     */
    public void updateTabTitle(Player player) {
        if (player == null || !player.isOnline()) return;
        String ownedId = getOwnedForbidden(player.getUniqueId());
        if (ownedId != null && FORBIDDEN_TITLES.containsKey(ownedId)) {
            Component prefix = LegacyComponentSerializer.legacyAmpersand().deserialize(FORBIDDEN_TITLES.get(ownedId));
            player.playerListName(prefix.append(Component.text(player.getName(), NamedTextColor.WHITE)));
        } else {
            player.playerListName(Component.text(player.getName()));
        }
    }

    /**
     * Chuyển nhượng toàn bộ Cấm Kỵ của nạn nhân cho kẻ hạ gục trong PvP
     */
    public List<String> transferOnPvpKill(UUID victimId, UUID killerId) {
        List<String> transferred = new ArrayList<>();
        for (String id : FORBIDDEN_IDS) {
            if (victimId.equals(owners.get(id))) {
                owners.put(id, killerId);
                transferred.add(id);
            }
        }
        if (!transferred.isEmpty()) {
            save();
            Player victim = Bukkit.getPlayer(victimId);
            if (victim != null) updateTabTitle(victim);
            Player killer = Bukkit.getPlayer(killerId);
            if (killer != null) updateTabTitle(killer);
        }
        return transferred;
    }

    public List<String> getUnclaimedForbidden() {
        List<String> list = new ArrayList<>();
        for (String id : FORBIDDEN_IDS) {
            if (!owners.containsKey(id)) {
                list.add(id);
            }
        }
        return list;
    }

    private boolean hasThichNghiEquipped(Player player) {
        if (!canHoldForbidden(player, "thich_nghi")) return false;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (hasEnchant(armor, "thich_nghi")) return true;
        }
        return hasEnchant(player.getInventory().getItemInMainHand(), "thich_nghi")
                || hasEnchant(player.getInventory().getItemInOffHand(), "thich_nghi");
    }

    private boolean hasEnchant(ItemStack item, String enchantId) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String raw = pdc.get(customEnchantsKey, PersistentDataType.STRING);
        if (raw != null && !raw.isEmpty()) {
            for (String token : raw.split("[;,]")) {
                String[] parts = token.trim().split(":");
                if (parts.length == 2 && parts[0].trim().equalsIgnoreCase(enchantId)) {
                    return true;
                }
            }
        }
        Integer single = pdc.get(new NamespacedKey(plugin, "enchant_" + enchantId), PersistentDataType.INTEGER);
        return single != null && single > 0;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAdaptiveDefense(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!hasThichNghiEquipped(player)) return;

        UUID uuid = player.getUniqueId();
        lastDamageTakenTime.put(uuid, System.currentTimeMillis());

        String sourceKey = event.getCause().name();
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            sourceKey = "ENTITY_" + byEntity.getDamager().getType().name();
        }

        Map<String, Integer> playerMap = adaptCounts.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());
        int hits = playerMap.merge(sourceKey, 1, Integer::sum);

        // Mỗi đòn cùng nguồn tăng 15% kháng sát thương, tối đa 90%
        double reduction = Math.min(0.90, hits * 0.15);
        event.setDamage(event.getDamage() * (1.0 - reduction));

        int pct = (int) Math.round(reduction * 100);
        player.sendActionBar(Component.text("🧬 Thích Nghi (" + sourceKey + "): Kháng " + pct + "% sát thương", NamedTextColor.LIGHT_PURPLE));
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        updateTabTitle(event.getPlayer());
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        adaptCounts.remove(victim.getUniqueId());
        lastDamageTakenTime.remove(victim.getUniqueId());

        Player killer = victim.getKiller();
        if (killer != null && !killer.equals(victim)) {
            List<String> transferred = transferOnPvpKill(victim.getUniqueId(), killer.getUniqueId());
            if (!transferred.isEmpty()) {
                killer.sendMessage(Component.text("👑 Bạn đã đoạt được tuyệt học Cấm Kỵ: " + String.join(", ", transferred), NamedTextColor.LIGHT_PURPLE));
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        outOfControlPlayers.remove(uuid);
        adaptCounts.remove(uuid);
        lastDamageTakenTime.remove(uuid);
    }
}

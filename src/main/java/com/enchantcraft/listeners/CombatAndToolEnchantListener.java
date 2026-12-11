package com.enchantcraft.listeners;

import com.enchantcraft.managers.ForbiddenManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class CombatAndToolEnchantListener implements Listener {

    private final JavaPlugin plugin;
    private final ForbiddenManager forbiddenManager;
    private FileConfiguration enchantsConfig;

    private final NamespacedKey customEnchantsKey;
    private final NamespacedKey satThuDamageKey;
    private final NamespacedKey extraArrowKey;

    // Cooldown Map: Map<"uuid:skill", expireTimestampMillis>
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();

    // Khóa chống đệ quy sự kiện & chuỗi Bộc Phá
    private final Set<UUID> activeAoELock = ConcurrentHashMap.newKeySet();
    private final Set<UUID> bocPhaAirborne = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Integer> bocPhaChainCount = new ConcurrentHashMap<>();

    // Tụ lực Sát Thủ
    private final Map<UUID, Long> satThuChargeStart = new ConcurrentHashMap<>();

    // Trạng thái 36s bất tử của Hiến Tế: Map<UUID, expireTimestampMillis>
    private final Map<UUID, Long> hienTeImmortalEnd = new ConcurrentHashMap<>();

    // Bảng chuyển đổi Khối Hóa
    private static final Map<Material, Material> BLOCKIFY_MAP = Map.ofEntries(
            Map.entry(Material.COAL_ORE, Material.COAL_BLOCK),
            Map.entry(Material.DEEPSLATE_COAL_ORE, Material.COAL_BLOCK),
            Map.entry(Material.IRON_ORE, Material.RAW_IRON_BLOCK),
            Map.entry(Material.DEEPSLATE_IRON_ORE, Material.RAW_IRON_BLOCK),
            Map.entry(Material.COPPER_ORE, Material.RAW_COPPER_BLOCK),
            Map.entry(Material.DEEPSLATE_COPPER_ORE, Material.RAW_COPPER_BLOCK),
            Map.entry(Material.GOLD_ORE, Material.RAW_GOLD_BLOCK),
            Map.entry(Material.DEEPSLATE_GOLD_ORE, Material.RAW_GOLD_BLOCK),
            Map.entry(Material.REDSTONE_ORE, Material.REDSTONE_BLOCK),
            Map.entry(Material.DEEPSLATE_REDSTONE_ORE, Material.REDSTONE_BLOCK),
            Map.entry(Material.EMERALD_ORE, Material.EMERALD_BLOCK),
            Map.entry(Material.DEEPSLATE_EMERALD_ORE, Material.EMERALD_BLOCK),
            Map.entry(Material.LAPIS_ORE, Material.LAPIS_BLOCK),
            Map.entry(Material.DEEPSLATE_LAPIS_ORE, Material.LAPIS_BLOCK),
            Map.entry(Material.DIAMOND_ORE, Material.DIAMOND_BLOCK),
            Map.entry(Material.DEEPSLATE_DIAMOND_ORE, Material.DIAMOND_BLOCK),
            Map.entry(Material.NETHER_QUARTZ_ORE, Material.QUARTZ_BLOCK),
            Map.entry(Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP)
    );

    public CombatAndToolEnchantListener(JavaPlugin plugin, ForbiddenManager forbiddenManager) {
        this.plugin = plugin;
        this.forbiddenManager = forbiddenManager;
        this.customEnchantsKey = new NamespacedKey(plugin, "custom_enchants");
        this.satThuDamageKey = new NamespacedKey(plugin, "sat_thu_true_dmg");
        this.extraArrowKey = new NamespacedKey(plugin, "sau_nong_extra_arrow");
        reloadEnchantsConfig();
        startBackgroundTasks();
    }

    public void reloadEnchantsConfig() {
        File file = new File(plugin.getDataFolder(), "enchants.yml");
        if (!file.exists()) {
            plugin.saveResource("enchants.yml", false);
        }
        this.enchantsConfig = YamlConfiguration.loadConfiguration(file);
    }

    // =========================================================================
    // HELPER ĐỌC / GHI PHÙ PHÉP TRÊN PERSISTENT DATA CONTAINER
    // =========================================================================
    public Map<String, Integer> getEnchants(ItemStack item) {
        Map<String, Integer> result = new LinkedHashMap<>();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return result;
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();

        String raw = pdc.get(customEnchantsKey, PersistentDataType.STRING);
        if (raw != null && !raw.isEmpty()) {
            for (String token : raw.split("[;,]")) {
                String[] parts = token.trim().split(":");
                if (parts.length == 2) {
                    try {
                        result.put(parts[0].trim(), Integer.parseInt(parts[1].trim()));
                    } catch (NumberFormatException ignored) {}
                }
            }
        }
        return result;
    }

    public int getValidLevel(Player player, ItemStack item, String enchantId) {
        Map<String, Integer> map = getEnchants(item);
        int level = map.getOrDefault(enchantId, 0);
        if (level <= 0) {
            if (item != null && item.hasItemMeta()) {
                Integer single = item.getItemMeta().getPersistentDataContainer()
                        .get(new NamespacedKey(plugin, "enchant_" + enchantId), PersistentDataType.INTEGER);
                if (single != null && single > 0) level = single;
            }
        }
        if (level <= 0) return 0;
        if (forbiddenManager.isForbidden(enchantId) && !forbiddenManager.canUse(player, enchantId)) {
            return 0;
        }
        return level;
    }

    public void setEnchantLevel(ItemStack item, String enchantId, int newLevel) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        Map<String, Integer> map = getEnchants(item);
        if (newLevel <= 0) {
            map.remove(enchantId);
        } else {
            map.put(enchantId, newLevel);
        }
        List<String> encoded = new ArrayList<>();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            encoded.add(e.getKey() + ":" + e.getValue());
        }
        if (encoded.isEmpty()) {
            meta.getPersistentDataContainer().remove(customEnchantsKey);
        } else {
            meta.getPersistentDataContainer().set(customEnchantsKey, PersistentDataType.STRING, String.join(";", encoded));
        }
        item.setItemMeta(meta);
    }

    private double getTierValue(String path, int level, double fallback) {
        List<Double> list = enchantsConfig.getDoubleList(path);
        if (list.isEmpty()) return enchantsConfig.getDouble(path, fallback);
        int idx = Math.max(0, Math.min(level - 1, list.size() - 1));
        return list.get(idx);
    }

    private boolean isOnCooldown(Player player, String skill) {
        Long exp = cooldowns.get(player.getUniqueId() + ":" + skill);
        return exp != null && exp > System.currentTimeMillis();
    }

    private void setCooldown(Player player, String skill, double seconds) {
        if (seconds <= 0) return;
        cooldowns.put(player.getUniqueId() + ":" + skill, System.currentTimeMillis() + (long) (seconds * 1000L));
    }

    // =========================================================================
    // 1. TÁC VỤ NỀN: CHÚC PHÚC, BẠCH HỔ (TỐC ĐỘ), SÁT THỦ ACTIONBAR, HIẾN TẾ 36S
    // =========================================================================
    private void startBackgroundTasks() {
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();

                satThuChargeStart.entrySet().removeIf(entry -> {
                    Player p = Bukkit.getPlayer(entry.getKey());
                    if (p == null || !p.isOnline() || !p.isHandRaised()) return true;
                    ItemStack hand = p.getInventory().getItemInMainHand();
                    if (hand.getType() != Material.BOW || getValidLevel(p, hand, "sat_thu") <= 0) return true;

                    double sec = (now - entry.getValue()) / 1000.0;
                    double perSec = enchantsConfig.getDouble("enchants.sat_thu.true_damage_per_second", 6.5);
                    double cap = enchantsConfig.getDouble("enchants.sat_thu.max_game_damage", 2048.0);
                    double rawDmg = sec * perSec;
                    double finalDmg = Math.min(rawDmg, cap);

                    String capNote = rawDmg >= cap ? " [ĐẠT TRẦN GAME]" : "";
                    p.sendActionBar(Component.text(
                            String.format("☠ Sát Thủ: %.1fs | +%.1f Sát Thương Chuẩn%s", sec, finalDmg, capNote),
                            NamedTextColor.DARK_RED, TextDecoration.BOLD
                    ));
                    return false;
                });

                Iterator<Map.Entry<UUID, Long>> it = hienTeImmortalEnd.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<UUID, Long> entry = it.next();
                    Player p = Bukkit.getPlayer(entry.getKey());
                    if (p == null || !p.isOnline()) {
                        it.remove();
                        continue;
                    }
                    long remainingMs = entry.getValue() - now;
                    if (remainingMs <= 0) {
                        it.remove();
                        p.sendMessage(Component.text("☠ Hết 36 giây Hiến Tế mà không có vật tế thần — Bạn đã bỏ mạng!", NamedTextColor.DARK_RED));
                        p.setHealth(0.0);
                    } else {
                        double remSec = remainingMs / 1000.0;
                        p.sendActionBar(Component.text(
                                String.format("🩸 HIẾN TẾ BẤT TỬ: %.1fs — Hạ gục 1 kẻ địch để hồi sinh!", remSec),
                                NamedTextColor.RED, TextDecoration.BOLD
                        ));
                    }
                }
            }
        }.runTaskTimer(plugin, 2L, 2L);

        new BukkitRunnable() {
            @Override
            public void run() {
                double healPerLv = enchantsConfig.getDouble("enchants.chuc_phuc.heal_per_second_per_level", 0.4);
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.isDead()) continue;

                    int totalChucPhuc = 0;
                    for (ItemStack armor : p.getInventory().getArmorContents()) {
                        totalChucPhuc += getValidLevel(p, armor, "chuc_phuc");
                    }
                    if (totalChucPhuc > 0) {
                        AttributeInstance maxHpAttr = p.getAttribute(Attribute.MAX_HEALTH);
                        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                        if (p.getHealth() < maxHp) {
                            p.setHealth(Math.min(maxHp, p.getHealth() + (totalChucPhuc * healPerLv)));
                        }
                    }

                    ItemStack mainHand = p.getInventory().getItemInMainHand();
                    int bachHoLv = getValidLevel(p, mainHand, "bach_ho");
                    if (bachHoLv > 0) {
                        int amp = Math.min(2, bachHoLv - 1);
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 30, amp, true, false, false));
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    // =========================================================================
    // 2. CẬN CHIẾN: BỘC PHÁ, BẠCH HỔ, HÚT MÁU, CƯỠNG ÉP, CHẤT LƯỢNG CAO
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMeleeAttack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;

        if (activeAoELock.contains(player.getUniqueId())) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getCause() != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
            return;
        }

        ItemStack weapon = player.getInventory().getItemInMainHand();
        if (weapon.getType().isAir()) return;

        int clcLv = getValidLevel(player, weapon, "chat_luong_cao");
        if (clcLv > 0) {
            double bonus = getTierValue("enchants.chat_luong_cao.stat_bonus", clcLv, 0.15);
            event.setDamage(event.getDamage() * (1.0 + bonus));
        }

        int hutMauLv = getValidLevel(player, weapon, "hut_mau");
        if (hutMauLv > 0) {
            double chance = getTierValue("enchants.hut_mau.passive_chance", hutMauLv, 0.25);
            if (ThreadLocalRandom.current().nextDouble() < chance) {
                double ratio = getTierValue("enchants.hut_mau.passive_lifesteal_ratio", hutMauLv, 0.25);
                healPlayer(player, event.getFinalDamage() * ratio);
                target.getWorld().spawnParticle(Particle.HEART, target.getLocation().add(0, 1.2, 0), 4, 0.3, 0.3, 0.3, 0.02);
            }
        }

        int cuongEpLv = getValidLevel(player, weapon, "cuong_ep");
        if (cuongEpLv > 0 && !isOnCooldown(player, "cuong_ep")) {
            double chance = getTierValue("enchants.cuong_ep.chance", cuongEpLv, 0.15);
            if (ThreadLocalRandom.current().nextDouble() < chance) {
                double cd = enchantsConfig.getDouble("enchants.cuong_ep.cooldown_seconds", 5.0);
                setCooldown(player, "cuong_ep", cd);

                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 2));
                if (target instanceof Player victim) {
                    int currentSlot = victim.getInventory().getHeldItemSlot();
                    int randomSlot = (currentSlot + 1 + ThreadLocalRandom.current().nextInt(8)) % 9;
                    victim.getInventory().setHeldItemSlot(randomSlot);
                    victim.sendMessage(Component.text("⚡ Bạn bị kỹ năng Cưỡng Ép làm rối loạn tay cầm!", NamedTextColor.GOLD));
                }
                player.playSound(target.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.8f, 1.4f);
            }
        }

        int bachHoLv = getValidLevel(player, weapon, "bach_ho");
        if (bachHoLv > 0 && !isOnCooldown(player, "bach_ho")) {
            double cd = enchantsConfig.getDouble("enchants.bach_ho.cooldown_seconds", 6.0);
            setCooldown(player, "bach_ho", cd);
            triggerBachHoSkill(player, bachHoLv);
        }

        if (weapon.getType() == Material.MACE) {
            int bocPhaLv = getValidLevel(player, weapon, "boc_pha");
            if (bocPhaLv > 0) {
                handleBocPha(player, target, event, bocPhaLv);
            }
        }
    }

    private void triggerBachHoSkill(Player player, int level) {
        Location center = player.getLocation();
        World world = player.getWorld();
        double roarRadius = enchantsConfig.getDouble("enchants.bach_ho.roar_radius", 6.0);
        int beamCount = enchantsConfig.getInt("enchants.bach_ho.beam_count", 16);
        double beamLength = enchantsConfig.getDouble("enchants.bach_ho.beam_length", 12.0);
        double beamDamage = getTierValue("enchants.bach_ho.beam_damage", level, 8.0);

        world.playSound(center, Sound.ENTITY_RAVAGER_ROAR, 1.2f, 1.3f);
        world.spawnParticle(Particle.EXPLOSION, center.clone().add(0, 1, 0), 2, 0.3, 0.3, 0.3, 0.05);

        activeAoELock.add(player.getUniqueId());
        try {
            for (Entity entity : world.getNearbyEntities(center, roarRadius, roarRadius, roarRadius)) {
                if (entity instanceof LivingEntity living && !entity.equals(player)) {
                    Vector push = living.getLocation().toVector().subtract(center.toVector());
                    if (push.lengthSquared() < 0.01) push = new Vector(0, 0.5, 1);
                    push.setY(0).normalize().multiply(1.8).setY(0.55);
                    living.setVelocity(push);
                }
            }

            Set<UUID> hitEntities = new HashSet<>();
            Location eyeOrigin = center.clone().add(0, 1.1, 0);
            for (int i = 0; i < beamCount; i++) {
                double angle = (2.0 * Math.PI * i) / beamCount;
                Vector dir = new Vector(Math.cos(angle), 0, Math.sin(angle)).normalize();

                for (double d = 1.0; d <= beamLength; d += 0.75) {
                    Location point = eyeOrigin.clone().add(dir.clone().multiply(d));
                    world.spawnParticle(Particle.SWEEP_ATTACK, point, 1, 0, 0, 0, 0);
                    world.spawnParticle(Particle.CLOUD, point, 1, 0.05, 0.05, 0.05, 0.01);

                    for (Entity e : world.getNearbyEntities(point, 0.85, 1.1, 0.85)) {
                        if (e instanceof LivingEntity living && !e.equals(player) && hitEntities.add(living.getUniqueId())) {
                            living.damage(beamDamage, player);
                        }
                    }
                }
            }
        } finally {
            activeAoELock.remove(player.getUniqueId());
        }
    }

    private void handleBocPha(Player player, LivingEntity target, EntityDamageByEntityEvent event, int level) {
        if (bocPhaAirborne.remove(player.getUniqueId())) {
            player.setFallDistance(0f);
            double radius = enchantsConfig.getDouble("enchants.boc_pha.shockwave_radius", 4.5);

            activeAoELock.add(player.getUniqueId());
            try {
                target.getWorld().playSound(target.getLocation(), Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.2f, 1.0f);
                target.getWorld().spawnParticle(Particle.EXPLOSION, target.getLocation().add(0, 0.5, 0), 2, 0.4, 0.2, 0.4, 0.05);
                double aoeDmg = event.getDamage() * (0.45 + 0.15 * level);
                for (Entity nearby : target.getNearbyEntities(radius, radius, radius)) {
                    if (nearby instanceof LivingEntity living && !nearby.equals(player) && !nearby.equals(target)) {
                        living.damage(aoeDmg, player);
                    }
                }
            } finally {
                activeAoELock.remove(player.getUniqueId());
            }
        }

        double remainingHp = target.getHealth() - event.getFinalDamage();
        if (remainingHp <= 0.0) {
            bocPhaChainCount.remove(player.getUniqueId());
            return;
        }

        int currentChain = bocPhaChainCount.getOrDefault(player.getUniqueId(), 0);
        double chance = (currentChain == 0)
                ? getTierValue("enchants.boc_pha.trigger_chance", level, 0.40)
                : getTierValue("enchants.boc_pha.chain_chance", level, 0.50);

        if (ThreadLocalRandom.current().nextDouble() >= chance) {
            bocPhaChainCount.remove(player.getUniqueId());
            return;
        }

        int nextChain = currentChain + 1;
        bocPhaChainCount.put(player.getUniqueId(), nextChain);
        bocPhaAirborne.add(player.getUniqueId());

        player.setVelocity(new Vector(0, 1.35, 0));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.0f, 1.2f);
        if (nextChain >= 2) {
            player.sendActionBar(Component.text("💥 BỘC PHÁ LIÊN HOÀN x" + nextChain + "!", NamedTextColor.GOLD, TextDecoration.BOLD));
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || !bocPhaAirborne.contains(player.getUniqueId())) return;
                if (!target.isValid() || target.isDead()) {
                    bocPhaAirborne.remove(player.getUniqueId());
                    bocPhaChainCount.remove(player.getUniqueId());
                    return;
                }
                player.setFallDistance(12f);
                Vector dive = target.getLocation().add(0, 0.5, 0).toVector()
                        .subtract(player.getLocation().toVector())
                        .normalize()
                        .multiply(2.45);
                player.setVelocity(dive);
                player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 10, 0.2, 0.2, 0.2, 0.05);
            }
        }.runTaskLater(plugin, 8L);
    }

    // =========================================================================
    // 3. CHUỘT PHẢI: KÉO CUNG SÁT THỦ & LAO TỚI HÚT MÁU ĐỊCH
    // =========================================================================
    @EventHandler
    public void onPlayerRightClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) return;

        if (hand.getType() == Material.BOW && getValidLevel(player, hand, "sat_thu") > 0) {
            satThuChargeStart.put(player.getUniqueId(), System.currentTimeMillis());
            return;
        }

        int hutMauLv = getValidLevel(player, hand, "hut_mau");
        if (hutMauLv > 0 && !isOnCooldown(player, "hut_mau_dash")) {
            double range = enchantsConfig.getDouble("enchants.hut_mau.dash_range", 14.0);
            RayTraceResult ray = player.getWorld().rayTraceEntities(
                    player.getEyeLocation(),
                    player.getEyeLocation().getDirection(),
                    range,
                    1.2,
                    e -> e instanceof LivingEntity && !e.equals(player)
            );

            if (ray != null && ray.getHitEntity() instanceof LivingEntity target) {
                double cd = enchantsConfig.getDouble("enchants.hut_mau.dash_cooldown_seconds", 8.0);
                setCooldown(player, "hut_mau_dash", cd);

                Vector dashVec = target.getLocation().toVector().subtract(player.getLocation().toVector());
                if (dashVec.lengthSquared() > 0.01) {
                    player.setVelocity(dashVec.normalize().multiply(1.85).setY(0.28));
                }

                double dashDmg = getTierValue("enchants.hut_mau.dash_damage", hutMauLv, 7.0);
                double dashHeal = getTierValue("enchants.hut_mau.dash_heal", hutMauLv, 5.0);

                activeAoELock.add(player.getUniqueId());
                try {
                    target.damage(dashDmg, player);
                } finally {
                    activeAoELock.remove(player.getUniqueId());
                }

                healPlayer(player, dashHeal);
                player.getWorld().playSound(target.getLocation(), Sound.ENTITY_PHANTOM_BITE, 1.0f, 1.2f);
                target.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, target.getLocation().add(0, 1, 0), 12, 0.3, 0.4, 0.3, 0.05);
            }
        }
    }

    @EventHandler
    public void onItemHeldChange(PlayerItemHeldEvent event) {
        satThuChargeStart.remove(event.getPlayer().getUniqueId());
    }

    // =========================================================================
    // 4. BẮN CUNG / NỎ: SÁT THỦ & 6 NÒNG (80 MŨI TÊN)
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!(event.getProjectile() instanceof AbstractArrow primaryArrow)) return;

        ItemStack bow = event.getBow();
        if (bow == null) return;

        int clcLv = getValidLevel(player, bow, "chat_luong_cao");
        if (clcLv > 0) {
            double bonus = getTierValue("enchants.chat_luong_cao.stat_bonus", clcLv, 0.15);
            primaryArrow.setDamage(primaryArrow.getDamage() * (1.0 + bonus));
        }

        Long chargeStart = satThuChargeStart.remove(player.getUniqueId());
        if (chargeStart != null && getValidLevel(player, bow, "sat_thu") > 0) {
            double heldSec = (System.currentTimeMillis() - chargeStart) / 1000.0;
            double perSec = enchantsConfig.getDouble("enchants.sat_thu.true_damage_per_second", 6.5);
            double cap = enchantsConfig.getDouble("enchants.sat_thu.max_game_damage", 2048.0);
            double bonusTrueDmg = Math.min(heldSec * perSec, cap);

            if (bonusTrueDmg > 0) {
                primaryArrow.getPersistentDataContainer().set(satThuDamageKey, PersistentDataType.DOUBLE, bonusTrueDmg);
                if (heldSec >= 2.0) {
                    primaryArrow.setVelocity(primaryArrow.getVelocity().multiply(Math.min(2.2, 1.0 + heldSec * 0.05)));
                    player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.7f, 1.5f);
                }
            }
        }

        int sauNongLv = getValidLevel(player, bow, "sau_nong");
        if (sauNongLv > 0 && !isOnCooldown(player, "sau_nong")) {
            double chance = getTierValue("enchants.sau_nong.chance", sauNongLv, 0.20);
            if (ThreadLocalRandom.current().nextDouble() < chance) {
                double cd = enchantsConfig.getDouble("enchants.sau_nong.cooldown_seconds", 4.0);
                setCooldown(player, "sau_nong", cd);
                int totalArrows = enchantsConfig.getInt("enchants.sau_nong.arrow_count", 80);

                player.sendActionBar(Component.text("🔥 6 NÒNG KÍCH HOẠT: Xả " + totalArrows + " mũi tên!", NamedTextColor.GOLD, TextDecoration.BOLD));

                new BukkitRunnable() {
                    int fired = 0;

                    @Override
                    public void run() {
                        if (!player.isOnline() || player.isDead() || fired >= totalArrows) {
                            cancel();
                            return;
                        }
                        for (int i = 0; i < 4 && fired < totalArrows; i++) {
                            Vector dir = player.getEyeLocation().getDirection().normalize();
                            dir.add(new Vector(
                                    ThreadLocalRandom.current().nextDouble(-0.04, 0.04),
                                    ThreadLocalRandom.current().nextDouble(-0.03, 0.03),
                                    ThreadLocalRandom.current().nextDouble(-0.04, 0.04)
                            )).normalize();

                            Arrow extra = player.launchProjectile(Arrow.class, dir.multiply(3.2));
                            extra.setShooter(player);
                            extra.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                            extra.setDamage(primaryArrow.getDamage() * 0.65);
                            extra.getPersistentDataContainer().set(extraArrowKey, PersistentDataType.BYTE, (byte) 1);
                            fired++;
                        }
                        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.45f, 1.7f);
                    }
                }.runTaskTimer(plugin, 1L, 1L);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof AbstractArrow arrow)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;

        if (arrow.getPersistentDataContainer().has(extraArrowKey, PersistentDataType.BYTE)) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (target.isValid()) target.setNoDamageTicks(0);
            });
        }

        Double trueDmg = arrow.getPersistentDataContainer().get(satThuDamageKey, PersistentDataType.DOUBLE);
        if (trueDmg != null && trueDmg > 0 && arrow.getShooter() instanceof Player shooter) {
            DamageSource source = DamageSource.builder(DamageType.OUT_OF_WORLD)
                    .withCausingEntity(shooter)
                    .withDirectEntity(arrow)
                    .build();
            target.damage(trueDmg, source);
            target.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, target.getLocation().add(0, 1, 0), 18, 0.3, 0.5, 0.3, 0.05);
        }
    }

    // =========================================================================
    // 5. ĐÀO KHỐI (KHỐI HÓA) & ĐỘ BỀN (CHẤT LƯỢNG CAO + BẢO HÀNH)
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) return;
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (tool.getType().isAir()) return;

        int khoiHoaLv = getValidLevel(player, tool, "khoi_hoa");
        if (khoiHoaLv <= 0) return;

        Material blockType = event.getBlock().getType();
        Material resultBlock = BLOCKIFY_MAP.get(blockType);
        if (resultBlock == null) return;

        double chance = getTierValue("enchants.khoi_hoa.chance", khoiHoaLv, 0.25);
        if (ThreadLocalRandom.current().nextDouble() < chance) {
            event.setDropItems(false);
            event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation().add(0.5, 0.5, 0.5), new ItemStack(resultBlock, 1));
            event.getBlock().getWorld().spawnParticle(Particle.HAPPY_VILLAGER, event.getBlock().getLocation().add(0.5, 0.5, 0.5), 8, 0.3, 0.3, 0.3, 0.05);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (!(item.getItemMeta() instanceof Damageable damageable)) return;

        int clcLv = getValidLevel(player, item, "chat_luong_cao");
        if (clcLv > 0) {
            double saveChance = enchantsConfig.getDouble("enchants.chat_luong_cao.durability_save_chance", 0.30);
            if (ThreadLocalRandom.current().nextDouble() < saveChance) {
                event.setCancelled(true);
                return;
            }
        }

        int baoHanhLv = getValidLevel(player, item, "bao_hanh");
        if (baoHanhLv > 0) {
            int maxDurability = item.getType().getMaxDurability();
            if (maxDurability > 0) {
                int predictedDamage = damageable.getDamage() + event.getDamage();
                int remaining = maxDurability - predictedDamage;
                if (remaining <= Math.max(1, (int) (maxDurability * 0.05))) {
                    event.setCancelled(true);
                    double restoreRatio = getTierValue("enchants.bao_hanh.restore_ratio", baoHanhLv, 0.50);
                    int restoreAmount = (int) Math.round(maxDurability * restoreRatio);
                    int newDamage = Math.max(0, damageable.getDamage() - restoreAmount);
                    damageable.setDamage(newDamage);
                    item.setItemMeta(damageable);

                    setEnchantLevel(item, "bao_hanh", baoHanhLv - 1);
                    player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.9f, 1.4f);
                    player.sendMessage(Component.text("🛠 Phiếu Bảo Hành đã kích hoạt, phục hồi độ bền trang bị!", NamedTextColor.GREEN));
                }
            }
        }
    }

    // =========================================================================
    // 6. HIẾN TẾ (36 GIÂY BẤT TỬ & HỒI SINH KHI HẠ GỤC ĐỊCH) + CHẤT LƯỢNG CAO GIÁP
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDamaged(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        UUID uuid = player.getUniqueId();

        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && bocPhaAirborne.remove(uuid)) {
            bocPhaChainCount.remove(uuid);
            event.setCancelled(true);
            return;
        }

        Long immortalEnd = hienTeImmortalEnd.get(uuid);
        if (immortalEnd != null && immortalEnd > System.currentTimeMillis()) {
            event.setCancelled(true);
            return;
        }

        int totalClcArmor = 0;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            totalClcArmor += getValidLevel(player, armor, "chat_luong_cao");
        }
        if (totalClcArmor > 0) {
            double reduction = Math.min(0.45, totalClcArmor * 0.04);
            event.setDamage(event.getDamage() * (1.0 - reduction));
        }

        if (player.getHealth() - event.getFinalDamage() <= 0.0 && !isOnCooldown(player, "hien_te")) {
            if (hasHienTeEquipped(player)) {
                event.setCancelled(true);
                int sec = enchantsConfig.getInt("enchants.hien_te.immortal_seconds", 36);
                double cd = enchantsConfig.getDouble("enchants.hien_te.cooldown_seconds", 180.0);

                setCooldown(player, "hien_te", cd);
                hienTeImmortalEnd.put(uuid, System.currentTimeMillis() + (sec * 1000L));
                player.setHealth(1.0);

                player.getWorld().playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 0.75f);
                player.getWorld().spawnParticle(Particle.SOUL, player.getLocation().add(0, 1, 0), 35, 0.5, 0.8, 0.5, 0.08);
                player.sendMessage(Component.text("🩸 HIẾN TẾ KÍCH HOẠT! Bạn bất tử trong " + sec + " giây — Hãy hạ gục 1 mục tiêu để hồi sinh!", NamedTextColor.RED, TextDecoration.BOLD));
            }
        }
    }

    @EventHandler
    public void onEntityKilledByPlayer(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;

        if (hienTeImmortalEnd.remove(killer.getUniqueId()) != null) {
            AttributeInstance maxHpAttr = killer.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            killer.setHealth(maxHp);
            killer.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1));
            killer.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 1));

            killer.getWorld().playSound(killer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
            killer.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, killer.getLocation().add(0, 1, 0), 45, 0.5, 0.8, 0.5, 0.15);
            killer.sendMessage(Component.text("✨ Tế thần thành công! Bạn đã hồi sinh từ cõi chết!", NamedTextColor.GOLD, TextDecoration.BOLD));
        }

        if (event.getEntity() instanceof Player victim) {
            List<String> transferred = forbiddenManager.transferOnPvpKill(victim.getUniqueId(), killer.getUniqueId());
            if (!transferred.isEmpty()) {
                killer.sendMessage(Component.text("👑 Bạn đã đoạt được quyền sở hữu tuyệt học Cấm Kỵ: " + String.join(", ", transferred), NamedTextColor.LIGHT_PURPLE));
            }
        }
    }

    private boolean hasHienTeEquipped(Player player) {
        if (getValidLevel(player, player.getInventory().getItemInMainHand(), "hien_te") > 0) return true;
        if (getValidLevel(player, player.getInventory().getItemInOffHand(), "hien_te") > 0) return true;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (getValidLevel(player, armor, "hien_te") > 0) return true;
        }
        return false;
    }

    private void healPlayer(Player player, double amount) {
        if (amount <= 0 || player.isDead()) return;
        AttributeInstance maxHpAttr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
        player.setHealth(Math.min(maxHp, player.getHealth() + amount));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        satThuChargeStart.remove(uuid);
        bocPhaAirborne.remove(uuid);
        bocPhaChainCount.remove(uuid);
        activeAoELock.remove(uuid);
        hienTeImmortalEnd.remove(uuid);
    }
}

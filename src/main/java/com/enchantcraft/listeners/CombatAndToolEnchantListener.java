package com.enchantcraft.listeners;

import com.enchantcraft.EnchantCraftPlugin;
import com.enchantcraft.managers.ForbiddenManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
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
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class CombatAndToolEnchantListener implements Listener {

    private final JavaPlugin plugin;
    private final com.enchantcraft.EnchantManager em;
    private final Map<UUID, com.enchantcraft.SkillDamage.Cast> slamCasts = new HashMap<>();

    private com.enchantcraft.SkillDamage.Cast cast(Player player, String key, double fallback) {
        return em.hits.percent(player, plugin.getConfig().getDouble("pvp." + key, fallback));
    }
    private final ForbiddenManager forbiddenManager;
    private final NamespacedKey customEnchantsKey;
    private final NamespacedKey satThuArrowKey;

    private FileConfiguration enchantsConfig;

    // Cooldowns (UUID -> timestamp millis)
    private final Map<UUID, Long> bocPhaCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> sauNongCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> hutMauDashCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> hienTeCooldown = new ConcurrentHashMap<>();

    // Cooldown 4 sách Khổ Kiếm Điếu Pháp (ép vào Kiếm)
    private final Map<UUID, Long> tuLongCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> doanLangCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> tungHoanhCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> tieuThienCooldown = new ConcurrentHashMap<>();

    // Trạng thái Bộc Phá (Mace) & chống đệ quy sát thương
    private final Set<UUID> bocPhaAirborne = ConcurrentHashMap.newKeySet();
    private final Set<UUID> dangNoXungKich = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> bocPhaExpire = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> bocPhaChainCount = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> bocPhaTargetMap = new ConcurrentHashMap<>();

    // Trạng thái Sát Thủ (Cung tụ sát khí)
    private final Map<UUID, Long> satThuChargeStart = new ConcurrentHashMap<>();

    // Trạng thái Hiến Tế (Bất tử 36 giây)
    private final Map<UUID, Long> hienTeImmortalUntil = new ConcurrentHashMap<>();

    private static final Map<Material, Material> ORE_TO_BLOCK = Map.ofEntries(
            Map.entry(Material.COAL_ORE, Material.COAL_BLOCK),
            Map.entry(Material.DEEPSLATE_COAL_ORE, Material.COAL_BLOCK),
            Map.entry(Material.IRON_ORE, Material.IRON_BLOCK),
            Map.entry(Material.DEEPSLATE_IRON_ORE, Material.IRON_BLOCK),
            Map.entry(Material.COPPER_ORE, Material.COPPER_BLOCK),
            Map.entry(Material.DEEPSLATE_COPPER_ORE, Material.COPPER_BLOCK),
            Map.entry(Material.GOLD_ORE, Material.GOLD_BLOCK),
            Map.entry(Material.DEEPSLATE_GOLD_ORE, Material.GOLD_BLOCK),
            Map.entry(Material.NETHER_GOLD_ORE, Material.GOLD_BLOCK),
            Map.entry(Material.REDSTONE_ORE, Material.REDSTONE_BLOCK),
            Map.entry(Material.DEEPSLATE_REDSTONE_ORE, Material.REDSTONE_BLOCK),
            Map.entry(Material.LAPIS_ORE, Material.LAPIS_BLOCK),
            Map.entry(Material.DEEPSLATE_LAPIS_ORE, Material.LAPIS_BLOCK),
            Map.entry(Material.DIAMOND_ORE, Material.DIAMOND_BLOCK),
            Map.entry(Material.DEEPSLATE_DIAMOND_ORE, Material.DIAMOND_BLOCK),
            Map.entry(Material.EMERALD_ORE, Material.EMERALD_BLOCK),
            Map.entry(Material.DEEPSLATE_EMERALD_ORE, Material.EMERALD_BLOCK),
            Map.entry(Material.NETHER_QUARTZ_ORE, Material.QUARTZ_BLOCK),
            Map.entry(Material.ANCIENT_DEBRIS, Material.NETHERITE_BLOCK)
    );

    public CombatAndToolEnchantListener(JavaPlugin plugin, ForbiddenManager forbiddenManager) {
        this.plugin = plugin;
        this.em = ((EnchantCraftPlugin) plugin).getEnchantManager();
        this.forbiddenManager = forbiddenManager;
        this.customEnchantsKey = new NamespacedKey(plugin, "ec_item_enchants");
        this.satThuArrowKey = new NamespacedKey(plugin, "sat_thu_true_damage");
        reloadEnchantsConfig();
        em.registerClock("tu_long", tuLongCooldown);
        em.registerClock("doan_lang", doanLangCooldown);
        em.registerClock("tung_hoanh", tungHoanhCooldown);
        em.registerClock("kiem_chi_cuc_tieu_thien", tieuThienCooldown);
        em.registerClock("boc_pha", bocPhaCooldown);
        em.registerClock("sau_nong", sauNongCooldown);
        em.registerClock("hut_mau", hutMauDashCooldown);
        startTasks();
    }

    public void reloadEnchantsConfig() {
        File file = new File(plugin.getDataFolder(), "enchants.yml");
        if (file.exists()) {
            this.enchantsConfig = YamlConfiguration.loadConfiguration(file);
        }
    }

    private boolean isPlayerSilenced(Player player) {
        if (plugin instanceof EnchantCraftPlugin ec && ec.getEnchantManager() != null) {
            return ec.getEnchantManager().isSilenced(player.getUniqueId());
        }
        return false;
    }

    private void applyTrueDamageWithCredit(Player attacker, LivingEntity target, double trueDmg) {
        if (target == null || target.isDead() || trueDmg <= 0) return;
        if (target instanceof Player tp && (tp.getGameMode() == GameMode.CREATIVE || tp.getGameMode() == GameMode.SPECTATOR)) {
            return;
        }
        if (attacker != null) cast(attacker, "sat-thu", 0.45).hit(target, trueDmg);
    }

    private void startTasks() {
        // Task mỗi 2 ticks (0.1s): thanh tụ lực Sát Thủ & kiểm tra chạm mục tiêu Bộc Phá
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();

                for (Player p : Bukkit.getOnlinePlayers()) {
                    UUID uuid = p.getUniqueId();
                    if (satThuChargeStart.containsKey(uuid)) {
                        ItemStack main = p.getInventory().getItemInMainHand();
                        int level = getValidLevel(p, main, "sat_thu");
                        if (level > 0 && p.isHandRaised() && main.getType() == Material.BOW) {
                            long heldMs = now - satThuChargeStart.get(uuid);
                            double ratio = Math.min(1.0, heldMs / 3500.0);
                            double trueDmg = Math.round(ratio * 100.0);
                            int bars = (int) Math.round(ratio * 20);
                            String barStr = "█".repeat(bars) + "░".repeat(20 - bars);
                            p.sendActionBar(Component.text("☠ Sát Thủ [" + barStr + "] Tụ lực: " + (int) trueDmg + "%", NamedTextColor.DARK_RED));
                        } else if (!p.isHandRaised()) {
                            satThuChargeStart.remove(uuid);
                        }
                    }

                    if (bocPhaAirborne.contains(uuid)) {
                        Long expire = bocPhaExpire.get(uuid);
                        if (expire != null && now > expire) {
                            clearBocPhaState(uuid);
                            continue;
                        }
                        ItemStack hand = p.getInventory().getItemInMainHand();
                        int level = getValidLevel(p, hand, "boc_pha");
                        if (level <= 0 || hand.getType() != Material.MACE) {
                            clearBocPhaState(uuid);
                            continue;
                        }

                        UUID targetId = bocPhaTargetMap.get(uuid);
                        LivingEntity locked = null;
                        if (targetId != null) {
                            Entity ent = Bukkit.getEntity(targetId);
                            if (ent instanceof LivingEntity le && le.isValid() && !le.isDead()) {
                                locked = le;
                            }
                        }

                        if (p.getVelocity().getY() < 0.05) {
                            if (locked != null && p.getWorld().equals(locked.getWorld()) && p.getLocation().distanceSquared(locked.getLocation()) <= 10.5) {
                                triggerBocPhaImpact(p, locked, level);
                            } else if (((Entity) p).isOnGround() && p.getFallDistance() > 2.5f) {
                                triggerBocPhaImpact(p, locked, level);
                            }
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 2L, 2L);

        // Task mỗi 20 ticks (1 giây): Chúc Phúc, Bạch Hổ tốc chạy, đếm ngược Hiến Tế
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    UUID uuid = p.getUniqueId();

                    int chucPhucLv = getHighestArmorLevel(p, "chuc_phuc");
                    if (chucPhucLv > 0 && !p.isDead() && p.getHealth() > 0) {
                        healPlayer(p, 0.4 * chucPhucLv);
                    }

                    int bachHoLv = getValidLevel(p, p.getInventory().getItemInMainHand(), "bach_ho");
                    if (bachHoLv > 0) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 35, Math.min(1, bachHoLv - 1), true, false));
                    }

                    Long immortalEnd = hienTeImmortalUntil.get(uuid);
                    if (immortalEnd != null) {
                        long leftMs = immortalEnd - now;
                        if (leftMs <= 0) {
                            hienTeImmortalUntil.remove(uuid);
                            if (p.isOnline() && !p.isDead()) {
                                p.sendMessage(Component.text("☠ Hết 36 giây Hiến Tế mà chưa hạ gục kẻ địch — linh hồn tan biến!", NamedTextColor.DARK_RED, TextDecoration.BOLD));
                                p.setHealth(0.0);
                            }
                        } else {
                            int sec = (int) Math.ceil(leftMs / 1000.0);
                            p.sendActionBar(Component.text("🩸 HIẾN TẾ BẤT TỬ: Còn " + sec + "s — Hạ gục 1 mục tiêu để hồi sinh!", NamedTextColor.RED, TextDecoration.BOLD));
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    // =========================================================================
    // 1. SỰ KIỆN CHUỘT PHẢI: KHỔ KIẾM ĐIẾU PHÁP (KIẾM), BỘC PHÁ, SÁT THỦ, SÁU NÒNG, HÚT MÁU
    // =========================================================================
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = false)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType().isAir()) return;

        // A. 4 SÁCH KHỔ KIẾM ĐIẾU PHÁP (ÉP VÀO KIẾM - SWORD)
        if (item.getType().name().endsWith("_SWORD")) {
            UUID uuid = player.getUniqueId();
            long now = System.currentTimeMillis();
            boolean sneaking = player.isSneaking();

            if (!sneaking) {
                int tuLongLv = getValidLevel(player, item, "tu_long");
                int doanLangLv = getValidLevel(player, item, "doan_lang");

                if (tuLongLv > 0 || doanLangLv > 0) {
                    event.setCancelled(true);
                    if (isPlayerSilenced(player)) {
                        player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể dùng kỹ năng!", NamedTextColor.DARK_GRAY));
                        return;
                    }
                    long tuLongCd = tuLongCooldown.getOrDefault(uuid, 0L);
                    long doanLangCd = doanLangCooldown.getOrDefault(uuid, 0L);

                    if (tuLongLv > 0 && now >= tuLongCd) {
                        em.startCooldown(uuid, "tu_long", 6);
                        castTuLong(player, tuLongLv);
                        return;
                    }
                    if (doanLangLv > 0 && now >= doanLangCd) {
                        em.startCooldown(uuid, "doan_lang", 8);
                        castDoanLang(player, doanLangLv);
                        return;
                    }
                    if (tuLongLv > 0) {
                        player.sendActionBar(Component.text(String.format("⏳ Tù Long hồi chiêu: %.1fs", (tuLongCd - now) / 1000.0), NamedTextColor.AQUA));
                    } else {
                        player.sendActionBar(Component.text(String.format("⏳ Đoạn Lãng hồi chiêu: %.1fs", (doanLangCd - now) / 1000.0), NamedTextColor.DARK_GRAY));
                    }
                    return;
                }
            } else {
                int tieuThienLv = getValidLevel(player, item, "kiem_chi_cuc_tieu_thien");
                int tungHoanhLv = getValidLevel(player, item, "tung_hoanh");

                if (tieuThienLv > 0 || tungHoanhLv > 0) {
                    event.setCancelled(true);
                    if (isPlayerSilenced(player)) {
                        player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể dùng kỹ năng!", NamedTextColor.DARK_GRAY));
                        return;
                    }
                    long tieuThienCd = tieuThienCooldown.getOrDefault(uuid, 0L);
                    long tungHoanhCd = tungHoanhCooldown.getOrDefault(uuid, 0L);

                    if (tieuThienLv > 0 && now >= tieuThienCd) {
                        em.startCooldown(uuid, "kiem_chi_cuc_tieu_thien", 35);
                        castTieuThien(player);
                        return;
                    }
                    if (tungHoanhLv > 0 && now >= tungHoanhCd) {
                        em.startCooldown(uuid, "tung_hoanh", 12);
                        castTungHoanh(player, tungHoanhLv);
                        return;
                    }
                    if (tieuThienLv > 0) {
                        player.sendActionBar(Component.text(String.format("⏳ Kiếm Chi Cực - Tiêu Thiên hồi chiêu: %.1fs", (tieuThienCd - now) / 1000.0), NamedTextColor.RED));
                    } else {
                        player.sendActionBar(Component.text(String.format("⏳ Tung Hoành hồi chiêu: %.1fs", (tungHoanhCd - now) / 1000.0), NamedTextColor.GOLD));
                    }
                    return;
                }
            }
        }

        // B. BỘC PHÁ (MACE)
        if (item.getType() == Material.MACE) {
            int bocPhaLv = getValidLevel(player, item, "boc_pha");
            if (bocPhaLv > 0) {
                event.setCancelled(true);
                if (isPlayerSilenced(player)) {
                    player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể dùng kỹ năng!", NamedTextColor.DARK_GRAY));
                    return;
                }
                UUID uuid = player.getUniqueId();
                if (bocPhaAirborne.contains(uuid)) return;

                long now = System.currentTimeMillis();
                long cdEnd = bocPhaCooldown.getOrDefault(uuid, 0L);
                if (now < cdEnd) {
                    double left = (cdEnd - now) / 1000.0;
                    player.sendActionBar(Component.text(String.format("⏳ Bộc Phá hồi chiêu: %.1fs", left), NamedTextColor.RED));
                    return;
                }

                em.startCooldown(uuid, "boc_pha", 10);
                slamCasts.put(uuid, cast(player, "boc-pha", .40));
                bocPhaChainCount.put(uuid, 1);
                launchBocPhaJump(player, bocPhaLv);
                return;
            }
        }

        // C. SÁT THỦ (CUNG)
        if (item.getType() == Material.BOW) {
            int satThuLv = getValidLevel(player, item, "sat_thu");
            if (satThuLv > 0 && !isPlayerSilenced(player)) {
                satThuChargeStart.put(player.getUniqueId(), System.currentTimeMillis());
            }
        }

        // D. SÁU NÒNG (CUNG / NỎ)
        if (item.getType() == Material.BOW || item.getType() == Material.CROSSBOW) {
            int sauNongLv = getValidLevel(player, item, "sau_nong");
            if (sauNongLv > 0) {
                UUID uuid = player.getUniqueId();
                long now = System.currentTimeMillis();
                long cdEnd = sauNongCooldown.getOrDefault(uuid, 0L);
                if (now >= cdEnd) {
                    if (isPlayerSilenced(player)) {
                        player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể dùng kỹ năng!", NamedTextColor.DARK_GRAY));
                        return;
                    }
                    event.setCancelled(true);
                    em.startCooldown(uuid, "sau_nong", 22);
                    triggerSauNongBarrage(player, sauNongLv);
                    return;
                }
            }
        }

        // E. HÚT MÁU CHỦ ĐỘNG (KIẾM / RÌU)
        if (isMeleeWeapon(item.getType())) {
            int hutMauLv = getValidLevel(player, item, "hut_mau");
            if (hutMauLv > 0) {
                UUID uuid = player.getUniqueId();
                long now = System.currentTimeMillis();
                long cdEnd = hutMauDashCooldown.getOrDefault(uuid, 0L);
                if (now >= cdEnd) {
                    if (isPlayerSilenced(player)) {
                        player.sendActionBar(Component.text("✖ Bạn đang bị Câm Lặng — không thể dùng kỹ năng!", NamedTextColor.DARK_GRAY));
                        return;
                    }
                    em.startCooldown(uuid, "hut_mau", 10);
                    triggerHutMauDash(player, hutMauLv);
                }
            }
        }
    }

    // =========================================================================
    // 4 SÁCH KHỔ KIẾM ĐIẾU PHÁP (ĐỒNG BỘ HÀNH ĐỘNG NHÂN VẬT + HIỆU ỨNG)
    // =========================================================================

    // 1. SÁCH: TÙ LONG (Gồng tụ 6 thủy kiếm -> Hất kiếm mở xoáy thủy mặc -> Giật ngược gọi Hắc Long)
    private void castTuLong(Player player, int level) {
        var skillCast = cast(player, "tu-long", .30);
        player.sendActionBar(Component.text("🐉 TÙ LONG — Hắc Long Xuất Uyên!", NamedTextColor.AQUA, TextDecoration.BOLD));
        World world = player.getWorld();
        Location origin = player.getLocation();
        Vector aimDir = origin.getDirection().normalize();
        Vector flatFwd = aimDir.clone().setY(0);
        if (flatFwd.lengthSquared() < 0.01) flatFwd = new Vector(0, 0, 1);
        else flatFwd.normalize();
        Vector right = new Vector(-flatFwd.getZ(), 0, flatFwd.getX()).normalize();

        RayTraceResult ray = world.rayTraceBlocks(player.getEyeLocation(), aimDir, 15.0, FluidCollisionMode.NEVER, true);
        Location targetCenter = (ray != null && ray.getHitBlock() != null)
                ? ray.getHitBlock().getLocation().add(0.5, 1.0, 0.5)
                : origin.clone().add(aimDir.clone().multiply(11.0));

        // Hành động 1: Khựng nhẹ tụ hai tay giữ kiếm
        player.swingMainHand();
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 10, 2, true, false));
        world.playSound(origin, Sound.ITEM_TRIDENT_RIPTIDE_3, 1.4f, 1.0f);

        List<ItemDisplay> swords = new ArrayList<>();
        List<Location> startLocs = new ArrayList<>();
        double[] offsetsX = {-2.6, -1.7, -0.8, 0.8, 1.7, 2.6};
        double[] offsetsY = {1.4, 2.2, 2.8, 2.8, 2.2, 1.4};

        for (int i = 0; i < 6; i++) {
            Location spawnLoc = origin.clone()
                    .subtract(flatFwd.clone().multiply(0.8))
                    .add(right.clone().multiply(offsetsX[i]))
                    .add(0, offsetsY[i], 0);
            Vector toTarget = targetCenter.toVector().subtract(spawnLoc.toVector()).normalize();
            spawnLoc.setDirection(toTarget);
            startLocs.add(spawnLoc.clone());

            ItemDisplay display = world.spawn(spawnLoc, ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(Material.DIAMOND_SWORD));
                d.setGlowing(true);
                d.setGlowColorOverride(Color.AQUA);
                d.setTransformation(new Transformation(
                        new Vector3f(0, 0, 0),
                        new AxisAngle4f((float) Math.toRadians(-45), 1, 0, 0),
                        new Vector3f(1.85f, 1.85f, 1.85f),
                        new AxisAngle4f(0, 0, 0, 1)
                ));
            });
            swords.add(display);
        }

        double pierceDamage = 9.0 + level * 4.0;
        double vortexDamage = 4.5 + level * 2.0;
        double vortexRadius = 6.0 + level * 1.2;
        Set<UUID> piercedTargets = new HashSet<>();

        new BukkitRunnable() {
            int tick = 0;
            ItemDisplay blackDragonHead = null;

            @Override
            public void run() {
                if (!player.isOnline() || tick >= 32) {
                    swords.forEach(Entity::remove);
                    if (blackDragonHead != null) blackDragonHead.remove();
                    cancel();
                    return;
                }

                // Tick 0..5: Tụ thủy khí quanh 6 đại thủy kiếm
                if (tick < 6) {
                    for (Location sLoc : startLocs) {
                        world.spawnParticle(Particle.SPLASH, sLoc, 4, 0.25, 0.25, 0.25, 0.05);
                        world.spawnParticle(Particle.END_ROD, sLoc, 1, 0.1, 0.1, 0.1, 0.02);
                    }
                }

                // Tick 6..12: Hành động 2 - Hất kiếm ngược lên, phóng 6 thanh kiếm lao thẳng tới mục tiêu
                if (tick >= 6 && tick <= 12) {
                    if (tick == 6) {
                        player.swingMainHand();
                        world.playSound(origin, Sound.ITEM_TRIDENT_THROW, 1.5f, 0.75f);
                        world.playSound(origin, Sound.ENTITY_WITHER_SHOOT, 1.1f, 1.4f);
                    }
                    double progress = (tick - 5) / 7.0;
                    for (int i = 0; i < swords.size(); i++) {
                        ItemDisplay d = swords.get(i);
                        if (!d.isValid()) continue;
                        Location sStart = startLocs.get(i);
                        Location cur = sStart.clone().add(targetCenter.toVector().subtract(sStart.toVector()).multiply(progress));
                        d.teleport(cur);

                        world.spawnParticle(Particle.SPLASH, cur, 6, 0.2, 0.2, 0.2, 0.08);
                        world.spawnParticle(Particle.SWEEP_ATTACK, cur, 1, 0, 0, 0, 0);

                        if (dangNoXungKich.add(player.getUniqueId())) {
                            try {
                                for (Entity ent : world.getNearbyEntities(cur, 2.2, 2.2, 2.2)) {
                                    if (ent instanceof LivingEntity target && !ent.equals(player) && !(target instanceof ArmorStand)) {
                                        if (piercedTargets.add(target.getUniqueId())) {
                                            skillCast.hit(target, pierceDamage);
                                        }
                                        Vector drag = targetCenter.toVector().subtract(target.getLocation().toVector());
                                        if (drag.lengthSquared() > 0.05) {
                                            target.setVelocity(drag.normalize().multiply(0.9).setY(0.25));
                                        }
                                    }
                                }
                            } finally {
                                dangNoXungKich.remove(player.getUniqueId());
                            }
                        }
                    }
                }

                // Tick 13..31: Vòi rồng thủy mặc + Hành động 3 - Giật ngược kéo Hắc Long trồi lên!
                if (tick >= 13) {
                    if (tick == 13) {
                        swords.forEach(Entity::remove);
                        world.playSound(targetCenter, Sound.ENTITY_GENERIC_EXPLODE, 1.4f, 0.85f);
                    }

                    // Tick 18: Nhân vật giật ngược kiếm về sau -> Hắc Long trồi lên từ đáy vòi rồng!
                    if (tick == 18) {
                        player.swingMainHand();
                        world.playSound(targetCenter, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.5f, 0.85f);
                        Location dragonSpawn = targetCenter.clone().add(0, 0.5, 0);
                        dragonSpawn.setDirection(player.getLocation().toVector().subtract(dragonSpawn.toVector()));
                        blackDragonHead = world.spawn(dragonSpawn, ItemDisplay.class, disp -> {
                            disp.setItemStack(new ItemStack(Material.DRAGON_HEAD));
                            disp.setGlowing(true);
                            disp.setGlowColorOverride(Color.BLACK);
                            disp.setTransformation(new Transformation(
                                    new Vector3f(0, 0, 0),
                                    new AxisAngle4f(0, 0, 1, 0),
                                    new Vector3f(3.2f, 3.2f, 3.2f),
                                    new AxisAngle4f(0, 0, 0, 1)
                            ));
                        });
                    }

                    if (blackDragonHead != null && blackDragonHead.isValid()) {
                        double rise = Math.min(5.0, (tick - 18) * 0.45);
                        Location dLoc = targetCenter.clone().add(0, 0.5 + rise, 0);
                        dLoc.setDirection(player.getLocation().toVector().subtract(dLoc.toVector()));
                        blackDragonHead.teleport(dLoc);
                        world.spawnParticle(Particle.SQUID_INK, dLoc, 10, 0.8, 0.8, 0.8, 0.05);
                    }

                    for (int h = 0; h < 6; h++) {
                        double radius = 1.2 + h * 0.55;
                        for (int k = 0; k < 4; k++) {
                            double angle = (tick * 0.7) + (h * 0.6) + (k * Math.PI / 2);
                            Location pLoc = targetCenter.clone().add(Math.cos(angle) * radius, h * 0.9, Math.sin(angle) * radius);
                            if ((h + k) % 2 == 0) {
                                world.spawnParticle(Particle.SQUID_INK, pLoc, 2, 0.15, 0.15, 0.15, 0.02);
                            } else {
                                world.spawnParticle(Particle.CLOUD, pLoc, 2, 0.15, 0.15, 0.15, 0.02);
                            }
                            world.spawnParticle(Particle.SPLASH, pLoc, 2, 0.2, 0.2, 0.2, 0.1);
                        }
                    }

                    if (tick % 4 == 1 && dangNoXungKich.add(player.getUniqueId())) {
                        try {
                            for (Entity ent : world.getNearbyEntities(targetCenter, vortexRadius, 5.5, vortexRadius)) {
                                if (ent instanceof LivingEntity target && !ent.equals(player) && !(target instanceof ArmorStand)) {
                                    // Giật ngược mục tiêu về phía người thi triển khi Hắc Long trồi lên
                                    Vector pullTarget = (tick >= 18) ? player.getLocation().toVector() : targetCenter.toVector();
                                    Vector pull = pullTarget.subtract(target.getLocation().toVector());
                                    if (pull.lengthSquared() > 0.05) {
                                        target.setVelocity(pull.normalize().multiply(0.85).setY(0.45));
                                    }
                                    skillCast.hit(target, vortexDamage);
                                }
                            }
                        } finally {
                            dangNoXungKich.remove(player.getUniqueId());
                        }
                    }
                }

                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // 2. SÁCH: ĐOẠN LÃNG (Tụ thế Bạt Kiếm -> Thuấn Di Xuyên Tâm -> Treo Không Tra Kiếm nổ Tứ Tinh ✦)
    private void castDoanLang(Player player, int level) {
        var skillCast = cast(player, "doan-lang", .30);
        player.sendActionBar(Component.text("🖤 ĐOẠN LÃNG — Bạt Kiếm Thuấn Trảm!", NamedTextColor.DARK_GRAY, TextDecoration.BOLD));
        World world = player.getWorld();

        // HÀNH ĐỘNG 1 (Tick 0..7): Hạ thấp trọng tâm, ghìm chặt tại chỗ vào tư thế Bạt Kiếm (rút kiếm ngang mặt)
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 10, 5, true, false));
        world.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1.2f, 1.4f);
        world.playSound(player.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.8f, 1.6f);

        double waveTrueDmg = 8.0 + level * 3.5;
        double wavePhysDmg = 6.0 + level * 2.5;
        double crossTrueDmg = 10.0 + level * 4.5;

        new BukkitRunnable() {
            int tick = 0;
            Location slashOrigin = null;
            Location impactCenter = null;
            Vector dashDir = null;
            Vector rightVec = null;
            Vector upVec = null;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead()) {
                    cancel();
                    return;
                }

                // Pha 1 (Tick 0..7): Tụ hắc khí + tia điện quanh người trong tư thế cúi thấp Bạt Kiếm
                if (tick < 8) {
                    Location pLoc = player.getLocation().add(0, 0.9, 0);
                    world.spawnParticle(Particle.SQUID_INK, pLoc, 14, 0.45, 0.35, 0.45, 0.03);
                    world.spawnParticle(Particle.SMOKE, pLoc, 8, 0.35, 0.25, 0.35, 0.02);
                    world.spawnParticle(Particle.ELECTRIC_SPARK, pLoc, 4, 0.4, 0.3, 0.4, 0.05);
                    tick++;
                    return;
                }

                // Pha 2 (Tick 8): THUẤN DI XUYÊN TÂM — Vung kiếm, dịch chuyển tức thời xuyên qua mục tiêu!
                if (tick == 8) {
                    player.swingMainHand();
                    slashOrigin = player.getLocation().clone();
                    dashDir = player.getLocation().getDirection().normalize();
                    rightVec = new Vector(-dashDir.getZ(), 0, dashDir.getX());
                    if (rightVec.lengthSquared() < 0.01) rightVec = new Vector(1, 0, 0);
                    else rightVec.normalize();
                    upVec = rightVec.clone().crossProduct(dashDir).normalize();

                    // Tính quãng đường thuấn di tối đa 12 block (dừng trước tường để không kẹt)
                    double maxBlink = 12.0;
                    RayTraceResult wallRay = world.rayTraceBlocks(player.getEyeLocation(), dashDir, maxBlink, FluidCollisionMode.NEVER, true);
                    double safeDist = (wallRay != null && wallRay.getHitPosition() != null)
                            ? Math.max(2.0, wallRay.getHitPosition().distance(player.getEyeLocation().toVector()) - 1.2)
                            : maxBlink;

                    // Tâm vụ nổ Tứ Tinh nằm ở giữa đường lướt (nơi chém xuyên qua kẻ địch)
                    impactCenter = slashOrigin.clone().add(dashDir.clone().multiply(safeDist * 0.55)).add(0, 1.2, 0);

                    // Điểm đáp sau cú thuấn di: vượt qua mục tiêu và nâng nhẹ lên không trung (+1.3 block)
                    Location blinkDest = slashOrigin.clone().add(dashDir.clone().multiply(safeDist)).add(0, 1.3, 0);
                    if (!blinkDest.getBlock().isPassable() || !blinkDest.clone().add(0, 1, 0).getBlock().isPassable()) {
                        blinkDest = slashOrigin.clone().add(dashDir.clone().multiply(Math.max(1.5, safeDist - 1.5))).add(0, 1.3, 0);
                    }
                    blinkDest.setYaw(player.getLocation().getYaw());
                    blinkDest.setPitch(player.getLocation().getPitch());

                    // Vẽ Lưỡi Liềm Kiếm Khí Đen Tuyền trải dọc toàn bộ đường thuấn di & chém mọi kẻ địch trên đường
                    Set<UUID> hitAlongLine = new HashSet<>();
                    for (double d = 0.5; d <= safeDist; d += 0.45) {
                        Location stepLoc = slashOrigin.clone().add(0, 1.1, 0).add(dashDir.clone().multiply(d));
                        double arcWidth = Math.sin((d / safeDist) * Math.PI) * 2.8;
                        for (double w = -arcWidth; w <= arcWidth; w += 0.45) {
                            Location arcPt = stepLoc.clone().add(rightVec.clone().multiply(w));
                            world.spawnParticle(Particle.SQUID_INK, arcPt, 3, 0.08, 0.15, 0.08, 0.02);
                            world.spawnParticle(Particle.SMOKE, arcPt, 1, 0.05, 0.1, 0.05, 0.01);
                        }
                        if (((int) (d * 2)) % 3 == 0) {
                            world.spawnParticle(Particle.SWEEP_ATTACK, stepLoc, 1, 0.3, 0.3, 0.3, 0);
                        }

                        if (dangNoXungKich.add(player.getUniqueId())) {
                            try {
                                for (Entity ent : world.getNearbyEntities(stepLoc, 2.8, 2.5, 2.8)) {
                                    if (ent instanceof LivingEntity target && !ent.equals(player) && !(target instanceof ArmorStand)) {
                                        if (hitAlongLine.add(target.getUniqueId())) {
                                            skillCast.hit(target, waveTrueDmg);
                                            if (!target.isDead()) {
                                                skillCast.hit(target, wavePhysDmg);
                                                target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 50, 0, true, false));
                                            }
                                        }
                                    }
                                }
                            } finally {
                                dangNoXungKich.remove(player.getUniqueId());
                            }
                        }
                    }

                    // Dịch chuyển tức thời nhân vật tới điểm treo không sau lưng mục tiêu!
                    player.teleport(blinkDest);
                    player.setVelocity(new Vector(0, 0.05, 0));
                    player.setFallDistance(0f);
                    world.playSound(slashOrigin, Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f, 0.65f);
                    world.playSound(blinkDest, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.5f, 0.5f);
                    tick++;
                    return;
                }

                // Pha 3 (Tick 9..14): TREO MÌNH GIỮA KHÔNG TRUNG (tư thế tra kiếm vào vỏ)
                if (tick >= 9 && tick <= 14) {
                    player.setVelocity(new Vector(0, 0.03, 0));
                    player.setFallDistance(0f);
                    if (tick == 11) {
                        // Tiếng chốt kiếm vào vỏ giữa không trung
                        world.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1.4f, 1.6f);
                        world.spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1.0, 0), 8, 0.25, 0.25, 0.25, 0.02);
                    }
                    tick++;
                    return;
                }

                // Pha 4 (Tick 15): Kích nổ DẤU TRẢM KÍCH SAO 4 CÁNH (✦) + VÒNG SÓNG XUNG KÍCH hất tung mục tiêu!
                player.swingMainHand();
                Location burstLoc = (impactCenter != null) ? impactCenter : player.getLocation();
                world.playSound(burstLoc, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 1.2f);
                world.playSound(burstLoc, Sound.ITEM_TRIDENT_THUNDER, 1.2f, 1.5f);

                for (double d = -3.6; d <= 3.6; d += 0.2) {
                    Location hLoc = burstLoc.clone().add(rightVec.clone().multiply(d));
                    Location vLoc = burstLoc.clone().add(upVec.clone().multiply(d));
                    world.spawnParticle(Particle.END_ROD, hLoc, 2, 0.03, 0.03, 0.03, 0);
                    world.spawnParticle(Particle.SQUID_INK, hLoc, 2, 0.08, 0.08, 0.08, 0.01);
                    world.spawnParticle(Particle.END_ROD, vLoc, 2, 0.03, 0.03, 0.03, 0);
                    world.spawnParticle(Particle.SQUID_INK, vLoc, 2, 0.08, 0.08, 0.08, 0.01);
                }

                for (int deg = 0; deg < 360; deg += 12) {
                    double rad = Math.toRadians(deg);
                    Location ringLoc = burstLoc.clone()
                            .add(rightVec.clone().multiply(Math.cos(rad) * 2.6))
                            .add(upVec.clone().multiply(Math.sin(rad) * 2.6));
                    world.spawnParticle(Particle.SQUID_INK, ringLoc, 2, 0.05, 0.05, 0.05, 0.02);
                    world.spawnParticle(Particle.CLOUD, ringLoc, 1, 0.04, 0.04, 0.04, 0.01);
                }

                if (dangNoXungKich.add(player.getUniqueId())) {
                    try {
                        for (Entity ent : world.getNearbyEntities(burstLoc, 5.2, 4.5, 5.2)) {
                            if (ent instanceof LivingEntity target && !ent.equals(player) && !(target instanceof ArmorStand)) {
                                skillCast.hit(target, crossTrueDmg);
                                if (!target.isDead()) {
                                    skillCast.hit(target, wavePhysDmg);
                                    target.setVelocity(dashDir.clone().multiply(0.75).setY(1.1));
                                }
                            }
                        }
                    } finally {
                        dangNoXungKich.remove(player.getUniqueId());
                    }
                }

                cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // 3. SÁCH: TUNG HOÀNH (Cắm kiếm mở trận 8 hướng -> Nhổ kiếm bộc hỏa -> Bật lùi nổ cột dung nham)
    private void castTungHoanh(Player player, int level) {
        var skillCast = cast(player, "tung-hoanh", .35);
        player.sendActionBar(Component.text("🔥 TUNG HOÀNH — Bát Phương Liệt Diễm!", NamedTextColor.GOLD, TextDecoration.BOLD));
        World world = player.getWorld();
        Location center = player.getLocation();

        // Hành động 1: Cắm kiếm xuống đất, ghìm chặt vị trí
        player.swingMainHand();
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 12, 5, true, false));
        world.playSound(center, Sound.BLOCK_ANVIL_PLACE, 1.4f, 0.65f);
        world.playSound(center, Sound.ENTITY_BLAZE_SHOOT, 1.3f, 0.8f);

        List<ItemDisplay> ringSwords = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            double rad = Math.toRadians(i * 45.0);
            Vector dir8 = new Vector(Math.cos(rad), 0, Math.sin(rad));
            Location sLoc = center.clone().add(dir8.clone().multiply(2.8)).add(0, 0.5, 0);
            sLoc.setDirection(dir8);

            ItemDisplay sword = world.spawn(sLoc, ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(Material.GOLDEN_SWORD));
                d.setGlowing(true);
                d.setGlowColorOverride(Color.YELLOW);
                d.setTransformation(new Transformation(
                        new Vector3f(0, 0, 0),
                        new AxisAngle4f((float) Math.toRadians(90), 1, 0, 0),
                        new Vector3f(2.2f, 2.2f, 2.2f),
                        new AxisAngle4f(0, 0, 0, 1)
                ));
            });
            ringSwords.add(sword);

            for (double dist = 1.0; dist <= 8.0; dist += 0.4) {
                Location rayLoc = center.clone().add(dir8.clone().multiply(dist)).add(0, 0.35, 0);
                world.spawnParticle(Particle.END_ROD, rayLoc, 1, 0.04, 0.04, 0.04, 0);
                world.spawnParticle(Particle.FLAME, rayLoc, 2, 0.08, 0.05, 0.08, 0.01);
            }
        }

        double blastRadius = 7.5 + level * 1.2;
        double blastDamage = 18.0 + level * 5.5;

        new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    ringSwords.forEach(Entity::remove);
                    cancel();
                    return;
                }

                if (tick < 10) {
                    world.spawnParticle(Particle.FLAME, player.getLocation().add(0, 1.0, 0), 18, 0.6, 0.8, 0.6, 0.05);
                    world.spawnParticle(Particle.LAVA, player.getLocation().add(0, 0.5, 0), 5, 0.5, 0.3, 0.5, 0.05);
                    tick++;
                    return;
                }

                // Hành động 2 (Tick 10): Nhổ kiếm từ dưới đất lên, bốc hỏa và bật nhảy lùi về sau!
                ringSwords.forEach(Entity::remove);
                player.swingMainHand();
                Vector backstep = player.getLocation().getDirection().setY(0);
                if (backstep.lengthSquared() < 0.01) backstep = new Vector(0, 0, -1);
                else backstep.normalize().multiply(-1.05);
                backstep.setY(0.45);
                player.setVelocity(backstep);

                world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.8f, 0.65f);
                world.playSound(center, Sound.ENTITY_GHAST_SHOOT, 1.5f, 0.7f);

                // Phun trào cột lửa dung nham cao 8 block từ tâm kiếm trận
                for (double y = 0; y <= 8.0; y += 0.5) {
                    double colRadius = 1.8 + (y * 0.25);
                    world.spawnParticle(Particle.FLAME, center.clone().add(0, y, 0), 18, colRadius * 0.5, 0.2, colRadius * 0.5, 0.06);
                    world.spawnParticle(Particle.LAVA, center.clone().add(0, y, 0), 8, colRadius * 0.4, 0.2, colRadius * 0.4, 0.08);
                }
                world.spawnParticle(Particle.EXPLOSION, center.clone().add(0, 1.2, 0), 8, 2.8, 1.0, 2.8, 0);

                if (dangNoXungKich.add(player.getUniqueId())) {
                    try {
                        for (Entity ent : world.getNearbyEntities(center, blastRadius, 5.0, blastRadius)) {
                            if (ent instanceof LivingEntity target && !ent.equals(player) && !(target instanceof ArmorStand)) {
                                skillCast.hit(target, blastDamage);
                                target.setFireTicks(80 + level * 20);
                                Vector kb = target.getLocation().toVector().subtract(center.toVector());
                                if (kb.lengthSquared() > 0.01) {
                                    target.setVelocity(kb.normalize().multiply(1.4).setY(0.85));
                                } else {
                                    target.setVelocity(new Vector(0, 0.95, 0));
                                }
                            }
                        }
                    } finally {
                        dangNoXungKich.remove(player.getUniqueId());
                    }
                }
                cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // 4. SÁCH CẤM KỴ: KIẾM CHI CỰC - TIÊU THIÊN (Cấm Kỵ - Lv 1)
    private void castTieuThien(Player player) {
        var skillCast = cast(player, "tieu-thien", .45);
        em.protectSkill(player.getUniqueId(), 1800);
        Bukkit.broadcast(Component.text("☀ [CẤM KỴ] " + player.getName() + " khai mở KIẾM CHI CỰC: TIÊU THIÊN!", NamedTextColor.GOLD, TextDecoration.BOLD));
        World world = player.getWorld();

        RayTraceResult ray = world.rayTraceBlocks(player.getEyeLocation(), player.getLocation().getDirection(), 30.0, FluidCollisionMode.NEVER, true);
        Location impactLoc = (ray != null && ray.getHitBlock() != null)
                ? ray.getHitBlock().getLocation().add(0.5, 1.0, 0.5)
                : player.getLocation().add(player.getLocation().getDirection().multiply(18.0));

        player.swingMainHand();
        player.setVelocity(new Vector(0, 1.35, 0));
        player.setFallDistance(0f);
        world.playSound(player.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1.5f, 0.6f);

        List<ItemDisplay> goldenSwords = new ArrayList<>();
        new BukkitRunnable() {
            int tick = 0;
            ItemDisplay giantSword = null;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead()) {
                    goldenSwords.forEach(Entity::remove);
                    if (giantSword != null) giantSword.remove();
                    cancel();
                    return;
                }

                if (tick >= 6 && tick <= 22) {
                    player.setVelocity(new Vector(0, 0.04, 0));
                    player.setFallDistance(0f);
                    world.spawnParticle(Particle.FLAME, player.getLocation().add(0, 1.0, 0), 15, 0.5, 0.8, 0.5, 0.03);
                }

                if (tick == 6) {
                    player.swingMainHand();
                    Location pLoc = player.getLocation();
                    Vector fwd = pLoc.getDirection().setY(0);
                    if (fwd.lengthSquared() < 0.01) fwd = new Vector(0, 0, 1);
                    else fwd.normalize();
                    Vector right = new Vector(-fwd.getZ(), 0, fwd.getX()).normalize();

                    for (int side : new int[]{-1, 1}) {
                        for (int idx = 1; idx <= 4; idx++) {
                            Location sLoc = pLoc.clone()
                                    .add(right.clone().multiply(side * (1.2 + idx * 0.65)))
                                    .add(0, 1.2 + (idx % 2) * 0.5, 0);
                            sLoc.setDirection(fwd);
                            ItemDisplay d = world.spawn(sLoc, ItemDisplay.class, disp -> {
                                disp.setItemStack(new ItemStack(Material.GOLDEN_SWORD));
                                disp.setGlowing(true);
                                disp.setGlowColorOverride(Color.ORANGE);
                                disp.setTransformation(new Transformation(
                                        new Vector3f(0, 0, 0),
                                        new AxisAngle4f((float) Math.toRadians(-45), 0, 0, 1),
                                        new Vector3f(2.2f, 2.2f, 2.2f),
                                        new AxisAngle4f(0, 0, 0, 1)
                                ));
                            });
                            goldenSwords.add(d);
                        }
                    }
                    world.playSound(pLoc, Sound.ITEM_TRIDENT_THUNDER, 1.3f, 1.2f);
                }

                if (tick == 18) {
                    player.swingMainHand();
                    goldenSwords.forEach(Entity::remove);
                    goldenSwords.clear();

                    Location skySwordLoc = impactLoc.clone().add(0, 14.0, 0);
                    giantSword = world.spawn(skySwordLoc, ItemDisplay.class, disp -> {
                        disp.setItemStack(new ItemStack(Material.GOLDEN_SWORD));
                        disp.setGlowing(true);
                        disp.setGlowColorOverride(Color.ORANGE);
                        disp.setTransformation(new Transformation(
                                new Vector3f(0, 0, 0),
                                new AxisAngle4f((float) Math.toRadians(135), 0, 0, 1),
                                new Vector3f(5.5f, 5.5f, 5.5f),
                                new AxisAngle4f(0, 0, 0, 1)
                        ));
                    });
                    world.playSound(skySwordLoc, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.4f, 1.1f);
                }

                if (tick >= 19 && tick <= 24 && giantSword != null) {
                    double progress = (tick - 18) / 6.0;
                    Location currentPos = impactLoc.clone().add(0, 14.0 * (1.0 - progress), 0);
                    giantSword.teleport(currentPos);
                    world.spawnParticle(Particle.FLAME, currentPos, 25, 0.8, 1.2, 0.8, 0.05);
                    world.spawnParticle(Particle.END_ROD, currentPos, 10, 0.5, 0.8, 0.5, 0.05);
                }

                if (tick >= 25) {
                    player.swingMainHand();
                    if (giantSword != null) giantSword.remove();
                    world.playSound(impactLoc, Sound.ENTITY_GENERIC_EXPLODE, 2.0f, 0.55f);
                    world.playSound(impactLoc, Sound.ITEM_MACE_SMASH_GROUND, 2.0f, 0.7f);
                    world.spawnParticle(Particle.EXPLOSION, impactLoc.clone().add(0, 1.0, 0), 10, 3.5, 1.5, 3.5, 0);
                    world.spawnParticle(Particle.FLAME, impactLoc.clone().add(0, 1.0, 0), 160, 5.5, 1.2, 5.5, 0.18);
                    world.spawnParticle(Particle.LAVA, impactLoc.clone().add(0, 0.8, 0), 80, 4.5, 0.8, 4.5, 0.15);

                    if (dangNoXungKich.add(player.getUniqueId())) {
                        try {
                            for (Entity ent : world.getNearbyEntities(impactLoc, 12.0, 6.0, 12.0)) {
                                if (ent instanceof LivingEntity target && !ent.equals(player) && !(target instanceof ArmorStand)) {
                                    skillCast.hit(target, 45.0);
                                    if (!target.isDead()) {
                                        skillCast.hit(target, 30.0);
                                        target.setFireTicks(160);
                                        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 3, true, true));
                                    }
                                }
                            }
                        } finally {
                            dangNoXungKich.remove(player.getUniqueId());
                        }
                    }
                    cancel();
                    return;
                }

                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // =========================================================================
    // CÁC KỸ NĂNG KHÁC (BỘC PHÁ, SÁU NÒNG, HÚT MÁU)
    // =========================================================================
    private void launchBocPhaJump(Player player, int level) {
        UUID uuid = player.getUniqueId();
        bocPhaAirborne.add(uuid);
        bocPhaExpire.put(uuid, System.currentTimeMillis() + 5_000L);

        // Cấp 1: 10 block | Cấp 2: 15 block | Cấp 3+: 20 block
        double targetHeight = (level <= 1) ? 10.0 : (level == 2 ? 15.0 : 20.0);
        double vy = (level <= 1) ? 1.28 : (level == 2 ? 1.65 : 2.02);
        long diveDelayTicks = (level <= 1) ? 14L : (level == 2 ? 18L : 22L);
        Vector jump = player.getLocation().getDirection().setY(0);
        if (jump.lengthSquared() > 0.001) {
            jump.normalize().multiply(0.35);
        }
        jump.setY(vy);
        player.setVelocity(jump);
        player.setFallDistance(0f);
        player.sendActionBar(Component.text("⚡ [Bộc Phá Lv." + level + "] BẬT CAO " + (int) targetHeight + " BLOCK!", NamedTextColor.GOLD, TextDecoration.BOLD));

        World world = player.getWorld();
        world.playSound(player.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.2f, 0.85f);
        world.spawnParticle(Particle.CLOUD, player.getLocation(), 25, 0.5, 0.2, 0.5, 0.12);

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || !bocPhaAirborne.contains(uuid)) {
                    clearBocPhaState(uuid);
                    return;
                }

                LivingEntity target = findBestBocPhaTarget(player, 30.0);
                if (target != null) {
                    bocPhaTargetMap.put(uuid, target.getUniqueId());
                    Location targetLoc = target.getLocation().add(0, 0.8, 0);
                    Vector dive = targetLoc.toVector().subtract(player.getLocation().toVector());
                    if (dive.lengthSquared() > 0.01) {
                        dive.normalize().multiply(2.45);
                    }
                    if (dive.getY() > -0.8) {
                        dive.setY(-1.45);
                    }
                    player.setVelocity(dive);
                    player.setFallDistance(12.0f);
                } else {
                    Vector dive = player.getLocation().getDirection().normalize().multiply(2.1);
                    dive.setY(-1.65);
                    player.setVelocity(dive);
                    player.setFallDistance(12.0f);
                }
                world.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1.0f, 1.3f);
            }
        }.runTaskLater(plugin, diveDelayTicks);
    }

    private LivingEntity findBestBocPhaTarget(Player caster, double radius) {
        Player bestPlayer = null;
        double bestPlayerDist = Double.MAX_VALUE;
        LivingEntity bestMob = null;
        double bestMobDist = Double.MAX_VALUE;

        Location origin = caster.getLocation();
        for (Entity entity : caster.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof LivingEntity living)) continue;
            if (entity.equals(caster) || !living.isValid() || living.isDead()) continue;
            if (living instanceof ArmorStand) continue;
            if (living instanceof Tameable tameable && tameable.isTamed() && caster.getUniqueId().equals(tameable.getOwnerUniqueId())) {
                continue;
            }

            double dist = origin.distanceSquared(living.getLocation());
            if (living instanceof Player targetPlayer) {
                if (targetPlayer.getGameMode() == GameMode.CREATIVE || targetPlayer.getGameMode() == GameMode.SPECTATOR) {
                    continue;
                }
                if (dist < bestPlayerDist) {
                    bestPlayerDist = dist;
                    bestPlayer = targetPlayer;
                }
            } else if (dist < bestMobDist) {
                bestMobDist = dist;
                bestMob = living;
            }
        }
        return bestPlayer != null ? bestPlayer : bestMob;
    }

    private void triggerBocPhaImpact(Player caster, LivingEntity primaryTarget, int level) {
        UUID uuid = caster.getUniqueId();
        bocPhaAirborne.remove(uuid);
        bocPhaExpire.remove(uuid);
        bocPhaTargetMap.remove(uuid);
        caster.setFallDistance(0f);

        if (!dangNoXungKich.add(uuid)) return;

        Location impactLoc = (primaryTarget != null && primaryTarget.isValid())
                ? primaryTarget.getLocation()
                : caster.getLocation();
        World world = impactLoc.getWorld();

        try {
            world.playSound(impactLoc, Sound.ITEM_MACE_SMASH_GROUND, 1.4f, 0.9f);
            world.spawnParticle(Particle.EXPLOSION, impactLoc.clone().add(0, 0.5, 0), 2, 0.3, 0.2, 0.3, 0);
            world.spawnParticle(Particle.CLOUD, impactLoc.clone().add(0, 0.2, 0), 40, 2.2, 0.3, 2.2, 0.15);

            double directBonus = 12.0 + level * 6.0;
            double shockwaveDmg = 7.0 + level * 3.5;

            if (primaryTarget != null && primaryTarget.isValid() && !primaryTarget.isDead()) {
                slamCasts.computeIfAbsent(uuid, k -> cast(caster, "boc-pha", .40)).hit(primaryTarget, directBonus);
                primaryTarget.setVelocity(new Vector(0, 0.65, 0));
            }

            for (Entity nearby : world.getNearbyEntities(impactLoc, 4.5, 3.0, 4.5)) {
                if (!(nearby instanceof LivingEntity target)) continue;
                if (nearby.equals(caster) || (primaryTarget != null && nearby.equals(primaryTarget))) continue;
                if (target instanceof ArmorStand) continue;
                slamCasts.computeIfAbsent(uuid, k -> cast(caster, "boc-pha", .40)).hit(target, shockwaveDmg);
                Vector push = target.getLocation().toVector().subtract(impactLoc.toVector());
                if (push.lengthSquared() > 0.001) {
                    push.normalize().multiply(0.9).setY(0.45);
                    target.setVelocity(push);
                }
            }
        } finally {
            dangNoXungKich.remove(uuid);
        }

        int chains = bocPhaChainCount.getOrDefault(uuid, 1);
        double resetChance = 0.35 + (level * 0.12);
        if (primaryTarget != null && primaryTarget.isValid() && !primaryTarget.isDead() && primaryTarget.getHealth() > 0
                && chains < 5 && ThreadLocalRandom.current().nextDouble() < resetChance) {
            bocPhaCooldown.put(uuid, System.currentTimeMillis() + 10_000L);
            bocPhaChainCount.put(uuid, chains + 1);
            caster.sendActionBar(Component.text("⚡ BỘC PHÁ LIÊN HOÀN x" + (chains + 1) + "!", NamedTextColor.GOLD, TextDecoration.BOLD));
            new BukkitRunnable() {
                @Override
                public void run() {
                    if (caster.isOnline() && !caster.isDead()
                            && caster.getInventory().getItemInMainHand().getType() == Material.MACE) {
                        launchBocPhaJump(caster, level);
                    } else {
                        bocPhaChainCount.remove(uuid);
                    }
                }
            }.runTaskLater(plugin, 6L);
        } else {
            bocPhaChainCount.remove(uuid);
        }
    }

    private void clearBocPhaState(UUID uuid) {
        slamCasts.remove(uuid);
        bocPhaAirborne.remove(uuid);
        bocPhaExpire.remove(uuid);
        bocPhaTargetMap.remove(uuid);
        bocPhaChainCount.remove(uuid);
    }

    private void triggerSauNongBarrage(Player player, int level) {
        var skillCast = cast(player, "sau-nong", .30);
        player.sendActionBar(Component.text("🔥 SÁU NÒNG: Khai hỏa 80 mũi tên liên thanh!", NamedTextColor.GOLD, TextDecoration.BOLD));
        new BukkitRunnable() {
            int fired = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || fired >= 80) {
                    cancel();
                    return;
                }
                for (int i = 0; i < 2 && fired < 80; i++) {
                    Vector dir = player.getLocation().getDirection().normalize();
                    dir.add(new Vector(
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.08,
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.08,
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.08
                    ));
                    Arrow arrow = player.launchProjectile(Arrow.class, dir.multiply(2.8));
                    arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                    arrow.setDamage(3.5 + level * 1.2);
                    arrow.setPersistent(false);
                    skillCast.track(arrow);
                    arrow.setCritical(true);
                    fired++;
                }
                player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.5f);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void triggerHutMauDash(Player player, int level) {
        var skillCast = cast(player, "hut-mau", .15);
        Vector dash = player.getLocation().getDirection().normalize().multiply(1.65);
        dash.setY(0.35);
        player.setVelocity(dash);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 0.7f);
        player.getWorld().spawnParticle(Particle.CRIMSON_SPORE, player.getLocation().add(0, 1, 0), 25, 0.5, 0.5, 0.5, 0.05);

        new BukkitRunnable() {
            int ticks = 0;
            final Set<UUID> hitEntities = new HashSet<>();

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || ticks >= 8) {
                    cancel();
                    return;
                }
                for (Entity ent : player.getNearbyEntities(2.2, 2.0, 2.2)) {
                    if (ent instanceof LivingEntity target && !ent.equals(player) && !(target instanceof ArmorStand)) {
                        if (hitEntities.add(target.getUniqueId())) {
                            skillCast.hit(target, 5.0 + level * 2.0);
                            healPlayer(player, 2.0 + level * 1.0);
                            player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1.5, 0), 4, 0.3, 0.3, 0.3, 0);
                        }
                    }
                }
                ticks += 2;
            }
        }.runTaskTimer(plugin, 1L, 2L);
    }

    // =========================================================================
    // 2. BẮN CUNG SÁT THỦ
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBowShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;

        ItemStack bow = event.getBow();
        int satThuLv = getValidLevel(shooter, bow, "sat_thu");
        Long start = satThuChargeStart.remove(shooter.getUniqueId());
        if (satThuLv > 0 && start != null && !isPlayerSilenced(shooter)) {
            long heldMs = System.currentTimeMillis() - start;
            double ratio = Math.min(1.0, heldMs / 3500.0);
            double trueDamage = Math.max(10.0, ratio * 2048.0);
            arrow.setDamage(Math.max(2, 4 + ratio * 15));
            arrow.setPersistent(false);
            em.hits.percent(shooter, Math.max(.08, ratio * plugin.getConfig().getDouble("pvp.sat-thu", .45))).track(arrow);
            arrow.setCritical(true);
            shooter.getWorld().playSound(shooter.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.9f, 1.4f);

            new BukkitRunnable() {
                @Override
                public void run() {
                    if (!arrow.isValid() || arrow.isDead() || arrow.isInBlock()) {
                        cancel();
                        return;
                    }
                    arrow.getWorld().spawnParticle(Particle.CRIMSON_SPORE, arrow.getLocation(), 4, 0.05, 0.05, 0.05, 0);
                }
            }.runTaskTimer(plugin, 1L, 1L);
        }
    }

    // =========================================================================
    // 3. CHIẾN ĐẤU: BỘC PHÁ, SÁT THỦ, BẠCH HỔ, HÚT MÁU, CƯỠNG ÉP, CHẤT LƯỢNG CAO
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (em.hits.isSkill(event)) return;
        if (event.getDamager() instanceof AbstractArrow arrow && event.getEntity() instanceof LivingEntity target) {
            Double trueDmg = arrow.getPersistentDataContainer().get(satThuArrowKey, PersistentDataType.DOUBLE);
            if (trueDmg != null && trueDmg > 0) {
                arrow.getPersistentDataContainer().remove(satThuArrowKey);
                Player shooter = (arrow.getShooter() instanceof Player p) ? p : null;
                if (target instanceof Player tp && (tp.getGameMode() == GameMode.CREATIVE || tp.getGameMode() == GameMode.SPECTATOR)) {
                    return;
                }
                if (shooter == null || dangNoXungKich.add(shooter.getUniqueId())) {
                    try {
                        if (trueDmg >= target.getHealth()) {
                            event.setCancelled(true);
                        }
                        applyTrueDamageWithCredit(shooter, target, trueDmg);
                    } finally {
                        if (shooter != null) dangNoXungKich.remove(shooter.getUniqueId());
                    }
                }
                target.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, target.getLocation().add(0, 1, 0), 25, 0.4, 0.6, 0.4, 0.08);
                if (shooter != null) {
                    shooter.sendMessage(Component.text("🗡 Sát Thủ xuyên giáp gây " + (int) Math.round(trueDmg) + " sát thương chuẩn!", NamedTextColor.DARK_RED));
                }
            }
            return;
        }

        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;

        UUID uuid = attacker.getUniqueId();
        if (dangNoXungKich.contains(uuid)) return;

        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        if (weapon.getType().isAir()) return;

        // A. BỘC PHÁ
        if (weapon.getType() == Material.MACE && bocPhaAirborne.contains(uuid)) {
            int bocPhaLv = getValidLevel(attacker, weapon, "boc_pha");
            if (bocPhaLv > 0) {
                event.setCancelled(true);
                triggerBocPhaImpact(attacker, victim, bocPhaLv);
                return;
            }
        }

        // B. CHẤT LƯỢNG CAO
        int clcLv = getValidLevel(attacker, weapon, "chat_luong_cao");
        if (clcLv > 0) {
            double mult = 1.05 + (clcLv * 0.10);
            event.setDamage(event.getDamage() * mult);
        }

        // C. BẠCH HỔ
        int bachHoLv = getValidLevel(attacker, weapon, "bach_ho");
        if (bachHoLv > 0 && ThreadLocalRandom.current().nextDouble() < (0.25 + bachHoLv * 0.10)) {
            if (dangNoXungKich.add(uuid)) {
                try {
                    Location loc = attacker.getLocation();
                    World world = loc.getWorld();
                    world.playSound(loc, Sound.ENTITY_RAVAGER_ROAR, 0.9f, 1.3f);
                    for (int deg = 0; deg < 360; deg += 30) {
                        double rad = Math.toRadians(deg);
                        Location pLoc = loc.clone().add(Math.cos(rad) * 2.5, 1.1, Math.sin(rad) * 2.5);
                        world.spawnParticle(Particle.SWEEP_ATTACK, pLoc, 1, 0, 0, 0, 0);
                    }
                    double aoeDmg = 5.0 + bachHoLv * 2.5;
                    for (Entity near : world.getNearbyEntities(loc, 4.5, 2.5, 4.5)) {
                        if (near instanceof LivingEntity target && !near.equals(attacker) && !(target instanceof ArmorStand)) {
                            cast(attacker, "bach-ho", .20).hit(target, aoeDmg);
                            Vector kb = target.getLocation().toVector().subtract(loc.toVector());
                            if (kb.lengthSquared() > 0.001) {
                                kb.normalize().multiply(1.1).setY(0.35);
                                target.setVelocity(kb);
                            }
                        }
                    }
                } finally {
                    dangNoXungKich.remove(uuid);
                }
            }
        }

        // D. HÚT MÁU BỊ ĐỘNG
        int hutMauLv = getValidLevel(attacker, weapon, "hut_mau");
        if (hutMauLv > 0 && ThreadLocalRandom.current().nextDouble() < (0.30 + hutMauLv * 0.10)) {
            healPlayer(attacker, 1.5 + hutMauLv * 1.0);
            attacker.getWorld().spawnParticle(Particle.HEART, attacker.getLocation().add(0, 1.6, 0), 3, 0.3, 0.2, 0.3, 0);
        }

        // E. CƯỠNG ÉP
        int cuongEpLv = getValidLevel(attacker, weapon, "cuong_ep");
        if (cuongEpLv > 0 && victim instanceof Player targetPlayer
                && ThreadLocalRandom.current().nextDouble() < (0.20 + cuongEpLv * 0.10)) {
            int currentSlot = targetPlayer.getInventory().getHeldItemSlot();
            int newSlot = (currentSlot + 1 + ThreadLocalRandom.current().nextInt(8)) % 9;
            targetPlayer.getInventory().setHeldItemSlot(newSlot);
            targetPlayer.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1 + cuongEpLv, true, true));
            targetPlayer.getWorld().playSound(targetPlayer.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.0f, 1.0f);
            targetPlayer.sendActionBar(Component.text("🌀 Bạn bị Cưỡng Ép loạn ô trang bị!", NamedTextColor.DARK_PURPLE));
        }
    }

    // =========================================================================
    // 4. HIẾN TẾ + GIÁP CHẤT LƯỢNG CAO
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDefend(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        Long immortalEnd = hienTeImmortalUntil.get(uuid);
        if (immortalEnd != null && now < immortalEnd) {
            event.setCancelled(true);
            return;
        }

        int armorClcLv = getHighestArmorLevel(player, "chat_luong_cao");
        if (armorClcLv > 0) {
            double reduction = 0.05 + (armorClcLv * 0.05);
            event.setDamage(event.getDamage() * (1.0 - reduction));
        }

        if (event.getFinalDamage() >= player.getHealth()) {
            int hienTeLv = getHighestEquippedLevel(player, "hien_te");
            if (hienTeLv > 0) {
                long cdEnd = hienTeCooldown.getOrDefault(uuid, 0L);
                if (now >= cdEnd) {
                    event.setDamage(0.0);
                    player.setHealth(1.0);
                    hienTeCooldown.put(uuid, now + 120_000L);
                    hienTeImmortalUntil.put(uuid, now + 36_000L);

                    player.getWorld().playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 1.2f, 0.85f);
                    player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 40, 0.6, 0.8, 0.6, 0.15);
                    player.sendMessage(Component.text("🩸 HIẾN TẾ KÍCH HOẠT! Bạn bất tử trong 36 giây — hãy hạ gục 1 mục tiêu để hồi sinh!", NamedTextColor.RED, TextDecoration.BOLD));
                }
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        UUID uuid = killer.getUniqueId();
        if (hienTeImmortalUntil.remove(uuid) != null) {
            AttributeInstance maxHpAttr = killer.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            killer.setHealth(maxHp);
            killer.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 2, true, true));
            killer.getWorld().playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.2f, 1.0f);
            killer.getWorld().spawnParticle(Particle.HEART, killer.getLocation().add(0, 1.2, 0), 20, 0.6, 0.6, 0.6, 0.1);
            killer.sendMessage(Component.text("✨ HIẾN TẾ THÀNH CÔNG! Bạn đã đoạt mạng kẻ địch và hồi sinh trọn vẹn!", NamedTextColor.GREEN, TextDecoration.BOLD));
        }
    }

    // =========================================================================
    // 5. CÔNG CỤ & ĐỘ BỀN: KHỐI HÓA, BẢO HÀNH, CHẤT LƯỢNG CAO
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) return;

        ItemStack tool = player.getInventory().getItemInMainHand();
        int khoiHoaLv = getValidLevel(player, tool, "khoi_hoa");
        if (khoiHoaLv <= 0) return;

        Block block = event.getBlock();
        Material resultBlock = ORE_TO_BLOCK.get(block.getType());
        if (resultBlock == null) return;

        if (!event.isDropItems() || !Set.of(Material.COAL_BLOCK, Material.IRON_BLOCK, Material.COPPER_BLOCK, Material.REDSTONE_BLOCK, Material.LAPIS_BLOCK).contains(resultBlock)) return;
        if (block.getDrops(tool, player).isEmpty()) return;
        double chance = Math.min(1.0, 0.06 + khoiHoaLv * 0.03);
        if (ThreadLocalRandom.current().nextDouble() < chance) {
            event.setDropItems(false);
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), new ItemStack(resultBlock, 1));
            block.getWorld().spawnParticle(Particle.CRIT, block.getLocation().add(0.5, 0.5, 0.5), 10, 0.3, 0.3, 0.3, 0.05);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (item.getType().isAir() || !item.hasItemMeta()) return;

        int clcLv = getValidLevel(player, item, "chat_luong_cao");
        if (clcLv > 0 && ThreadLocalRandom.current().nextDouble() < 0.30) {
            event.setCancelled(true);
            return;
        }

        int baoHanhLv = getValidLevel(player, item, "bao_hanh");
        if (baoHanhLv > 0 && item.getItemMeta() instanceof Damageable damageable) {
            int maxDur = item.getType().getMaxDurability();
            if (maxDur > 0) {
                int remaining = maxDur - (damageable.getDamage() + event.getDamage());
                if (remaining <= Math.max(1, (int) Math.floor(maxDur * 0.05))) {
                    event.setCancelled(true);
                    double restoreRatio = (baoHanhLv >= 2) ? 1.0 : 0.50;
                    int newDamage = Math.max(0, (int) Math.round(maxDur * (1.0 - restoreRatio)));
                    damageable.setDamage(newDamage);
                    item.setItemMeta(damageable);

                    setEnchantLevel(item, "bao_hanh", baoHanhLv - 1);
                    player.getWorld().playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0f, 1.2f);
                    player.sendMessage(Component.text("🔧 Bảo Hành đã kích hoạt, khôi phục độ bền trang bị (tiêu hao 1 cấp sách)!", NamedTextColor.AQUA));
                }
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        clearBocPhaState(uuid);
        satThuChargeStart.remove(uuid);
        if (hienTeImmortalUntil.remove(uuid) != null && !event.getPlayer().isDead()) event.getPlayer().setHealth(0);
    }

    // =========================================================================
    // TIỆN ÍCH ĐỌC / GHI PDC
    // =========================================================================
    public int getValidLevel(Player player, ItemStack item, String enchantId) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return 0;
        String targetId = enchantId.toLowerCase(Locale.ROOT);
        if (forbiddenManager != null && forbiddenManager.isForbidden(targetId)) {
            if (!forbiddenManager.isCurrent(item, targetId) || !player.getUniqueId().equals(forbiddenManager.getOwner(targetId))) {
                return 0;
            }
        }

        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String raw = pdc.get(customEnchantsKey, PersistentDataType.STRING);
        if (raw != null && !raw.isEmpty()) {
            for (String token : raw.split("[;,]")) {
                String[] parts = token.trim().split(":");
                if (parts.length == 2 && parts[0].trim().equalsIgnoreCase(targetId)) {
                    try {
                        return Integer.parseInt(parts[1].trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return 0;
    }

    @SuppressWarnings("deprecation")
    private void setEnchantLevel(ItemStack item, String enchantId, int newLevel) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String raw = pdc.get(customEnchantsKey, PersistentDataType.STRING);
        Map<String, Integer> map = new LinkedHashMap<>();
        if (raw != null && !raw.isEmpty()) {
            for (String token : raw.split("[;,]")) {
                String[] parts = token.trim().split(":");
                if (parts.length == 2) {
                    try {
                        map.put(parts[0].trim().toLowerCase(Locale.ROOT), Integer.parseInt(parts[1].trim()));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        String key = enchantId.toLowerCase(Locale.ROOT);
        if (newLevel <= 0) {
            map.remove(key);
        } else {
            map.put(key, newLevel);
        }
        List<String> entries = new ArrayList<>();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            entries.add(e.getKey() + ":" + e.getValue());
        }
        if (entries.isEmpty()) {
            pdc.remove(customEnchantsKey);
        } else {
            pdc.set(customEnchantsKey, PersistentDataType.STRING, String.join(";", entries));
        }

        if (meta.hasLore() && meta.getLore() != null && key.equals("bao_hanh")) {
            List<String> lore = new ArrayList<>(meta.getLore());
            lore.removeIf(line -> line.contains("[EC]") && line.contains("Bảo Hành"));
            if (newLevel > 0) {
                lore.add("§7[EC] §dBảo Hành " + (newLevel == 1 ? "I" : String.valueOf(newLevel)));
            }
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
    }

    private int getHighestArmorLevel(Player player, String enchantId) {
        int max = 0;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            max = Math.max(max, getValidLevel(player, armor, enchantId));
        }
        return max;
    }

    private int getHighestEquippedLevel(Player player, String enchantId) {
        int max = getHighestArmorLevel(player, enchantId);
        max = Math.max(max, getValidLevel(player, player.getInventory().getItemInMainHand(), enchantId));
        max = Math.max(max, getValidLevel(player, player.getInventory().getItemInOffHand(), enchantId));
        return max;
    }

    private void healPlayer(Player player, double amount) {
        if (player == null || player.isDead() || player.getHealth() <= 0) return;
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = attr != null ? attr.getValue() : 20.0;
        em.heal(player, amount);
    }

    private boolean isMeleeWeapon(Material mat) {
        String name = mat.name();
        return name.endsWith("_SWORD") || name.endsWith("_AXE") || mat == Material.MACE || mat == Material.TRIDENT;
    }
}

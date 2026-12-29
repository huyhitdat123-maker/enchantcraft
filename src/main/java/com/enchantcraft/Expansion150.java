package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.GenericGameEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * EnchantCraft 2.1.0
 * Expansion: enchantments 127-150.
 *
 * Paper 1.21.11 - Java 21.
 * All mutable gameplay state is accessed on the server thread.
 */
public final class Expansion150 implements Listener {

    private final EnchantCraftPlugin plugin;
    private final EnchantManager em;

    private long ticks;
    private boolean stopping;

    private final Map<UUID, State> states = new HashMap<>();
    private final Map<UUID, Wound> wounds = new HashMap<>();
    private final Map<UUID, Spear> spears = new HashMap<>();
    private final Map<UUID, Bounce> bounces = new HashMap<>();
    private final Map<UUID, Shadow> shadows = new HashMap<>();
    private final Map<UUID, Long> portalDelay = new HashMap<>();
    private final Map<Location, BridgeBlock> bridges = new HashMap<>();

    private static final BlockFace[] FACES = {
            BlockFace.UP, BlockFace.DOWN,
            BlockFace.NORTH, BlockFace.SOUTH,
            BlockFace.EAST, BlockFace.WEST
    };

    private static final Set<Material> CROPS = Set.of(
            Material.WHEAT,
            Material.CARROTS,
            Material.POTATOES,
            Material.BEETROOTS,
            Material.NETHER_WART,
            Material.COCOA,
            Material.SWEET_BERRY_BUSH
    );

    private static final List<EquipmentSlot> EQUIPMENT = List.of(
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET,
            EquipmentSlot.HAND,
            EquipmentSlot.OFF_HAND
    );

    private static final class State {
        int rain;
        double walked;

        long parryUntil;
        long drinkUntil = -1;
        long movingUntil = -1;
        long pushedUntil = -1;
        long lastHarvest = -1;

        UUID attackTarget;
        long attackTick = -1;
        boolean fullAttack;

        Rod rod;
        Volley volley;
        Banner banner;
        Mask mask;
        Gate gate;
        Wave quake;
        Bells bells;

        Location firstGate;
        long firstGateUntil;

        final Map<UUID, Long> attackers = new HashMap<>();
        final Map<UUID, Long> guarded = new HashMap<>();

        final Map<UUID, LinkedHashMap<String, Long>> observed =
                new HashMap<>();
    }

    private static final class Rod {
        final UUID hook;
        final int grapple;
        final boolean portal;
        final boolean moody;

        boolean bitten;
        boolean attached;
        boolean swinging;
        boolean used;

        Location anchor;
        long swingUntil;
        double length;

        Rod(UUID hook, int grapple, boolean portal, boolean moody) {
            this.hook = hook;
            this.grapple = grapple;
            this.portal = portal;
            this.moody = moody;
        }
    }

    private static final class Wound {
        final double ratio;
        final long end;
        double prevented;

        Wound(double ratio, long end) {
            this.ratio = ratio;
            this.end = end;
        }
    }

    private static final class Spear {
        final UUID owner;
        final int level;
        final SkillDamage.Cast damage;
        final Set<UUID> touched = new HashSet<>();
        final long expiry;

        int bannerLevel;
        int returnedHits;
        boolean returning;

        Spear(Player p, int level, int bannerLevel,
              SkillDamage.Cast damage, long expiry) {
            this.owner = p.getUniqueId();
            this.level = level;
            this.bannerLevel = bannerLevel;
            this.damage = damage;
            this.expiry = expiry;
        }
    }

    private static final class Volley {
        final List<HeldArrow> arrows = new ArrayList<>();
        final SkillDamage.Cast damage;
        final long expiry;

        Volley(SkillDamage.Cast damage, long expiry) {
            this.damage = damage;
            this.expiry = expiry;
        }
    }

    private static final class Banner {
        final Location center;
        final int level;
        final long expiry;

        final Map<UUID, Long> capturing = new HashMap<>();

        Banner(Location center, int level, long expiry) {
            this.center = center;
            this.level = level;
            this.expiry = expiry;
        }
    }

    private static final class Wave {
        final Location center;
        final int level;
        final long start;
        final SkillDamage.Cast damage;
        final Set<UUID> touched = new HashSet<>();

        Wave(Location center, int level, long start,
             SkillDamage.Cast damage) {
            this.center = center;
            this.level = level;
            this.start = start;
            this.damage = damage;
        }
    }

    private record HeldArrow(
            AbstractArrow arrow,
            Vector velocity,
            boolean gravity,
            Location position
    ) {}

    private record Bounce(
            int remaining,
            double loss,
            long expiry
    ) {}

    private record Gate(
            Location a,
            Location b,
            long expiry
    ) {}

    private record BridgeBlock(
            UUID owner,
            Material original,
            long expiry
    ) {}

    private record Mask(
            Location origin,
            BlockDisplay display,
            long expiry
    ) {}

    private record Shadow(
            UUID owner,
            UUID victim,
            ArmorStand stand,
            double ratio,
            long expiry,
            SkillDamage.Cast damage
    ) {}

    private record Bells(
            Location center,
            ItemDisplay display,
            long start,
            SkillDamage.Cast damage
    ) {}

    public Expansion150(EnchantCraftPlugin plugin, EnchantManager em) {
        this.plugin = Objects.requireNonNull(plugin);
        this.em = Objects.requireNonNull(em);
    }

    // =========================================================
    // COMMON FUNCTIONS
    // =========================================================

    public static boolean owns(CustomEnchant ce) {
        if (ce == null || ce.getActions() == null) return false;

        for (String action : ce.getActions()) {
            if (action != null && action.startsWith("EC150_")) {
                return true;
            }
        }

        return false;
    }

    public static boolean ally(Player a, Player b) {
        if (a == null || b == null) return false;
        if (a.getUniqueId().equals(b.getUniqueId())) return true;

        Team team = a.getScoreboard().getEntryTeam(a.getName());

        return team != null && team.hasEntry(b.getName());
    }

    private State state(Player p) {
        return states.computeIfAbsent(
                p.getUniqueId(), key -> new State());
    }

    private static long now() {
        return System.currentTimeMillis();
    }

    private static double random() {
        return ThreadLocalRandom.current().nextDouble();
    }

    private int level(ItemStack item, String id) {
        if (item == null || item.getType().isAir()
                || !item.hasItemMeta()) return 0;

        CustomEnchant ce = em.getEnchant(id);

        if (!owns(ce)
                || !ce.getTargetType().matches(item.getType())) {
            return 0;
        }

        return Math.max(0, Math.min(3, Math.min(
                ce.getMaxLevel(), em.getEnchantLevel(item, id))));
    }

    private int hand(Player p, String id) {
        return level(p.getInventory().getItemInMainHand(), id);
    }

    private boolean ready(Player p, String id) {
        return !stopping && p.isOnline() && !p.isDead()
                && p.getGameMode() != GameMode.SPECTATOR
                && !em.isSilenced(p.getUniqueId())
                && em.cooldownUntil(p.getUniqueId(), id) <= now();
    }

    private void start(Player p, String id) {
        CustomEnchant ce = em.getEnchant(id);
        if (ce == null || stopping) return;

        em.startCooldown(p.getUniqueId(), id, ce.getCooldown());
    }

    private boolean allowed(World world) {
        return plugin.getConfig()
                .getStringList("expansion.allowed-worlds")
                .contains(world.getName());
    }

    private static boolean near(Location a, Location b, double r) {
        return a != null && b != null
                && a.getWorld() != null
                && a.getWorld().equals(b.getWorld())
                && a.distanceSquared(b) <= r * r;
    }

    private static boolean loaded(Location l) {
        if (l == null || l.getWorld() == null) return false;

        World w = l.getWorld();

        return l.getBlockY() >= w.getMinHeight()
                && l.getBlockY() + 1 < w.getMaxHeight()
                && w.isChunkLoaded(
                        l.getBlockX() >> 4,
                        l.getBlockZ() >> 4);
    }

    private static boolean clear(Location l) {
        if (!loaded(l) || !l.getWorld()
                .getWorldBorder().isInside(l)) return false;

        Block feet = l.getBlock();
        Block head = feet.getRelative(BlockFace.UP);

        return feet.isPassable()
                && head.isPassable()
                && feet.getType() != Material.LAVA
                && head.getType() != Material.LAVA
                && feet.getType() != Material.FIRE
                && feet.getType() != Material.SOUL_FIRE;
    }

    private static double maxHealth(LivingEntity e) {
        AttributeInstance a = e.getAttribute(Attribute.MAX_HEALTH);
        return a == null ? 20.0 : a.getValue();
    }

    private static boolean target(Player p, LivingEntity e) {
        if (e == null || e.equals(p) || !e.isValid()
                || e.isDead() || e instanceof ArmorStand
                || !p.getWorld().equals(e.getWorld())) {
            return false;
        }

        if (e instanceof Player other) {
            return other.getGameMode() != GameMode.CREATIVE
                    && other.getGameMode() != GameMode.SPECTATOR
                    && p.getWorld().getPVP()
                    && p.canSee(other)
                    && !ally(p, other);
        }

        if (e instanceof Tameable tame
                && tame.getOwner() != null
                && tame.getOwner().getUniqueId()
                .equals(p.getUniqueId())) {
            return false;
        }

        return true;
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;

        if (damager instanceof Projectile proj
                && proj.getShooter() instanceof Player p) {
            return p;
        }

        return null;
    }

    private LivingEntity aim(Player p, double distance) {
        RayTraceResult ray = p.getWorld().rayTrace(
                p.getEyeLocation(),
                p.getEyeLocation().getDirection(),
                distance,
                FluidCollisionMode.NEVER,
                true,
                .30,
                e -> e instanceof LivingEntity le && target(p, le));

        return ray != null && ray.getHitEntity() instanceof LivingEntity le
                ? le : null;
    }

    private static void bar(Player p, String message) {
        p.sendActionBar(Component.text(message));
    }

    private static void fx(Location l, Particle type, int amount) {
        if (!loaded(l)) return;

        l.getWorld().spawnParticle(
                type, l, Math.min(40, Math.max(1, amount)),
                .23, .30, .23, .02);
    }

    private static void ring(Location center, double radius,
                             Particle particle, int points) {
        if (!loaded(center)) return;

        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;

            Location l = center.clone().add(
                    Math.cos(angle) * radius,
                    .12,
                    Math.sin(angle) * radius);

            center.getWorld().spawnParticle(
                    particle, l, 1, 0, 0, 0, 0);
        }
    }

    // =========================================================
    // 127 - DEP CO COI
    // =========================================================

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onMovement(PlayerMoveEvent event) {
        if (!event.hasChangedPosition()
                || event instanceof PlayerTeleportEvent) return;

        Player p = event.getPlayer();
        Location from = event.getFrom();
        Location to = event.getTo();

        if (to == null || !from.getWorld().equals(to.getWorld())) {
            return;
        }

        State s = state(p);

        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        double distance = Math.hypot(dx, dz);

        if (distance > .01 && distance < 2.5
                && p.isSneaking() && !p.isInsideVehicle()
                && level(p.getInventory().getBoots(),
                "dep_co_coi") > 0) {

            s.walked += distance;

            if (s.walked >= 4) {
                s.walked %= 4.0;

                String sound = plugin.getConfig().getString(
                        "expansion.quack-sound",
                        "entity.chicken.ambient");

                for (Player listener : p.getWorld().getPlayers()) {
                    if (near(to, listener.getLocation(), 10)) {
                        listener.playSound(to, sound, .8f, 1.6f);
                    }
                }
            }
        }

        var input = p.getCurrentInput();

        boolean intentional =
                input.isForward() || input.isBackward()
                        || input.isLeft() || input.isRight()
                        || input.isJump();

        if (intentional && (distance > .015 || dy > .08)) {
            s.movingUntil = ticks + 2;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        State s = states.get(event.getPlayer().getUniqueId());

        if (s != null && event.getVelocity().lengthSquared() > .16) {
            s.pushedUntil = ticks + 6;
        }
    }

    // =========================================================
    // 128 - NON HUNG MUA
    // =========================================================

    private void rainBottle(Player p, State s) {
        if (level(p.getInventory().getHelmet(), "non_hung_mua") <= 0
                || !p.getWorld().hasStorm()
                || !p.isInRain()) {
            s.rain = 0;
            return;
        }

        if (++s.rain < 15) return;

        s.rain = 0;

        PlayerInventory inventory = p.getInventory();

        for (int i = 0; i < 36; i++) {
            ItemStack bottle = inventory.getItem(i);

            if (bottle == null
                    || bottle.getType() != Material.GLASS_BOTTLE
                    || bottle.hasItemMeta()) continue;

            ItemStack water = new ItemStack(Material.POTION);

            if (!(water.getItemMeta() instanceof PotionMeta meta)) {
                return;
            }

            meta.setBasePotionType(PotionType.WATER);
            water.setItemMeta(meta);

            if (bottle.getAmount() == 1) {
                inventory.setItem(i, water);
            } else {
                int empty = inventory.firstEmpty();
                if (empty < 0 || empty >= 36) return;

                bottle.setAmount(bottle.getAmount() - 1);
                inventory.setItem(i, bottle);
                inventory.setItem(empty, water);
            }

            p.playSound(p.getLocation(),
                    Sound.ITEM_BOTTLE_FILL, .8f, 1.2f);

            bar(p, "Nón Hứng Mưa: Đã hứng đầy một chai nước.");
            return;
        }
    }

    // =========================================================
    // 129 - THUOC THO XAY
    // =========================================================

    private void ruler(Player p) {
        if (!p.isSneaking() || hand(p, "thuoc_tho_xay") <= 0) return;

        Block block = p.getTargetBlockExact(64);
        if (block == null) return;

        Location location = block.getLocation().add(.5, .5, .5);

        Vector d = location.toVector()
                .subtract(p.getLocation().toVector());

        double horizontal = Math.hypot(d.getX(), d.getZ());

        bar(p, String.format(Locale.ROOT,
                "Khoảng cách %.1fm | Ngang %.1f | Cao %+.1f",
                d.length(), horizontal, d.getY()));
    }

    // =========================================================
    // 130, 134, 149 - FISHING ROD
    // =========================================================

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onFishing(PlayerFishEvent event) {
        Player p = event.getPlayer();
        State s = state(p);

        switch (event.getState()) {
            case FISHING -> {
                if (event.getHand() == EquipmentSlot.OFF_HAND) {
                    s.rod = null;
                    return;
                }

                int grapple = hand(p, "day_du_vuot_vuc");
                boolean portal = hand(p, "luong_gioi_thien_mon") > 0;
                boolean moody = hand(p, "can_cau_tu_ai") > 0;

                if (grapple > 0 || portal || moody) {
                    s.rod = new Rod(
                            event.getHook().getUniqueId(),
                            grapple, portal, moody);
                } else {
                    s.rod = null;
                }
            }

            case BITE -> {
                if (s.rod != null) s.rod.bitten = true;
            }

            case REEL_IN, IN_GROUND, CAUGHT_ENTITY, CAUGHT_FISH -> {
                Rod rod = s.rod;

                if (rod == null || !rod.hook.equals(
                        event.getHook().getUniqueId())) return;

                if (event.getState() == PlayerFishEvent.State.REEL_IN
                        && rod.moody && !rod.bitten) {

                    CustomEnchant ce = em.getEnchant("can_cau_tu_ai");

                    if (ce != null && random() < ce.getChance()) {
                        p.setCooldown(Material.FISHING_ROD, 60);

                        String[] lines = {
                                "Từ từ, cá đang tới!",
                                "Không câu nữa, nghỉ!",
                                "Bạn thiếu kiên nhẫn quá đấy!"
                        };

                        bar(p, lines[ThreadLocalRandom.current()
                                .nextInt(lines.length)]);
                    }
                }

                s.rod = null;
            }

            default -> {
            }
        }
    }

    private void attach(Player p, Rod rod, Block block, BlockFace face) {
        if (rod.attached || !block.getType().isSolid()) return;

        Location anchor = block.getLocation().add(.5, .5, .5);
        rod.attached = true;
        rod.anchor = anchor;

        if (rod.portal && !rod.used
                && hand(p, "luong_gioi_thien_mon") > 0) {

            rod.used = true;

            BlockFace side = face == null ? BlockFace.UP : face;

            Location gate = block.getRelative(side)
                    .getLocation().add(.5, 0, .5);

            makeGate(p, state(p), gate);
        }
    }

    // =========================================================
    // 131 - TUI TIEP LIEU
    // =========================================================

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!event.canBuild()
                || event.getHand() != EquipmentSlot.HAND) return;

        Player p = event.getPlayer();

        if (p.getGameMode() != GameMode.SURVIVAL
                || level(p.getInventory().getLeggings(),
                "tui_tiep_lieu") <= 0) return;

        ItemStack original = event.getItemInHand().clone();

        if (!original.getType().isBlock()
                || original.getAmount() > 1
                || !original.isSimilar(
                p.getInventory().getItemInMainHand())) return;

        int slot = p.getInventory().getHeldItemSlot();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (stopping || !p.isOnline() || p.isDead()
                    || event.isCancelled()) return;

            PlayerInventory inventory = p.getInventory();

            if (inventory.getHeldItemSlot() != slot
                    || level(inventory.getLeggings(),
                    "tui_tiep_lieu") <= 0) return;

            ItemStack current = inventory.getItem(slot);

            if (current != null && !current.getType().isAir()) return;

            for (int i = 9; i < 36; i++) {
                ItemStack candidate = inventory.getItem(i);

                if (candidate == null
                        || !candidate.isSimilar(original)) continue;

                ItemStack moved = candidate.clone();

                inventory.setItem(i, null);
                inventory.setItem(slot, moved);

                return;
            }
        });
    }

    // =========================================================
    // 132 - LINH CAM DIA NGUC
    // =========================================================

    @EventHandler(priority = EventPriority.LOWEST,
            ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();

        if (bridges.containsKey(block.getLocation())) {
            event.setCancelled(true);
            return;
        }

        Player p = event.getPlayer();

        if (p.isSneaking()
                || hand(p, "linh_cam_dia_nguc") <= 0) return;

        for (BlockFace face : FACES) {
            if (block.getRelative(face).getType() != Material.LAVA) {
                continue;
            }

            event.setCancelled(true);

            fx(block.getLocation().add(.5, .5, .5),
                    Particle.FLAME, 12);

            p.playSound(p.getLocation(),
                    Sound.BLOCK_NOTE_BLOCK_PLING, .9f, .6f);

            bar(p, "⚠ Phát hiện dung nham! Giữ SHIFT để đào.");
            return;
        }
    }

    // =========================================================
    // 133 - TRUYEN MAM
    // =========================================================

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onHarvest(BlockBreakEvent event) {
        Player p = event.getPlayer();

        if (p.getGameMode() == GameMode.CREATIVE) return;

        Block root = event.getBlock();

        if (!CROPS.contains(root.getType())
                || !(root.getBlockData() instanceof Ageable age)
                || age.getAge() < age.getMaximumAge()) return;

        int lv = hand(p, "truyen_mam");
        if (lv <= 0) return;

        State s = state(p);
        if (s.lastHarvest == ticks) return;
        s.lastHarvest = ticks;

        double chance = new double[]{0, .15, .25, .35}[lv];

        if (random() >= chance) return;

        int radius = lv + 1;
        List<Block> choices = new ArrayList<>();

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z > radius * radius) continue;

                Block b = root.getRelative(x, 0, z);

                if (!loaded(b.getLocation())
                        || !CROPS.contains(b.getType())) continue;

                if (b.getBlockData() instanceof Ageable crop
                        && crop.getAge() < crop.getMaximumAge()) {
                    choices.add(b);
                }
            }
        }

        if (choices.isEmpty()) return;

        Block selected = choices.get(ThreadLocalRandom.current()
                .nextInt(choices.size()));

        Material original = selected.getType();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (stopping || event.isCancelled()
                    || !loaded(selected.getLocation())
                    || selected.getType() != original) return;

            if (!(selected.getBlockData() instanceof Ageable crop)
                    || crop.getAge() >= crop.getMaximumAge()) return;

            BlockState snapshot = selected.getState();

            crop.setAge(crop.getAge() + 1);
            snapshot.setBlockData(crop);

            BlockGrowEvent grow = new BlockGrowEvent(
                    selected, snapshot);

            Bukkit.getPluginManager().callEvent(grow);

            if (!grow.isCancelled()
                    && grow.getNewState().update(false, true)) {

                fx(selected.getLocation().add(.5, .7, .5),
                        Particle.HAPPY_VILLAGER, 6);
            }
        });
    }

    // =========================================================
    // 134 - DAY DU VUOT VUC
    // =========================================================

    public boolean usesSneak(Player p) {
        if (p == null) return false;

        ItemStack hand = p.getInventory().getItemInMainHand();

        if (hand.getType().isAir()) {
            return level(p.getInventory().getHelmet(),
                    "thien_dien") > 0
                    || level(p.getInventory().getChestplate(),
                    "thien_luat_tam_hoi_phan_quyet") > 0;
        }

        return switch (hand.getType()) {
            case FISHING_ROD ->
                    level(hand, "day_du_vuot_vuc") > 0
                            || level(hand, "luong_gioi_thien_mon") > 0;

            case BOW, CROSSBOW ->
                    level(hand, "tam_tinh_dinh_tien") > 0
                            || level(hand, "khuc_xa") > 0;

            case TRIDENT ->
                    level(hand, "chien_ky_bat_diet") > 0;

            default ->
                    level(hand, "det_loi_hu_khong") > 0
                            || level(hand, "tram_anh_doat_hon") > 0;
        };
    }

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        Player p = event.getPlayer();
        State s = state(p);

        if (!event.isSneaking()) {
            releaseVolley(p, s, true);

            if (s.rod != null && s.rod.swinging) {
                finishSwing(p, s.rod, true);
            }

            return;
        }

        Rod rod = s.rod;

        if (rod == null || rod.grapple <= 0 || rod.used
                || !rod.attached || rod.anchor == null
                || !ready(p, "day_du_vuot_vuc")
                || em.movementLocked(p.getUniqueId())) return;

        double range = 12 + 4 * rod.grapple;

        if (!near(p.getLocation(), rod.anchor, range)) {
            bar(p, "Điểm móc dây quá xa!");
            return;
        }

        rod.used = true;
        rod.swinging = true;
        rod.swingUntil = ticks + 100;
        rod.length = Math.max(2,
                p.getLocation().distance(rod.anchor) * .8);

        start(p, "day_du_vuot_vuc");
        bar(p, "Dây Đu Vượt Vực: Thả SHIFT để phóng đi!");
    }

    private void finishSwing(Player p, Rod rod, boolean launch) {
        rod.swinging = false;

        if (!launch || p.isDead() || !p.isOnline()) return;

        Vector velocity = p.getVelocity().multiply(1.25);

        if (velocity.lengthSquared() > 4.84) {
            velocity.normalize().multiply(2.2);
        }

        p.setVelocity(velocity);
        p.setFallDistance(0);
    }

    private void tickRod(Player p, State s) {
        Rod rod = s.rod;

        if (rod == null) return;

        Entity entity = Bukkit.getEntity(rod.hook);

        if (!(entity instanceof FishHook hook)
                || !hook.isValid()
                || !p.getWorld().equals(hook.getWorld())
                || p.getInventory().getItemInMainHand().getType()
                != Material.FISHING_ROD) {
            s.rod = null;
            return;
        }

        if (!rod.attached && hook.isOnGround()) {
            Block below = hook.getLocation().getBlock()
                    .getRelative(BlockFace.DOWN);

            if (below.getType().isSolid()) {
                attach(p, rod, below, BlockFace.UP);
            }
        }

        if (!rod.swinging) return;

        if (rod.anchor == null || !loaded(rod.anchor)
                || !rod.anchor.getBlock().getType().isSolid()
                || !near(p.getLocation(), rod.anchor,
                15 + rod.grapple * 4)
                || em.movementLocked(p.getUniqueId())
                || em.isSilenced(p.getUniqueId())
                || hand(p, "day_du_vuot_vuc") <= 0) {

            finishSwing(p, rod, false);
            return;
        }

        if (ticks >= rod.swingUntil || !p.isSneaking()) {
            finishSwing(p, rod, true);
            return;
        }

        Vector rope = rod.anchor.toVector()
                .subtract(p.getLocation().toVector());

        double distance = rope.length();
        if (distance < .1) return;

        Vector normal = rope.normalize();
        Vector velocity = p.getVelocity();

        if (distance > rod.length) {
            double outward = velocity.dot(normal);

            if (outward < 0) {
                velocity.subtract(normal.clone().multiply(outward));
            }

            velocity.add(normal.clone().multiply(
                    Math.min(.65, (distance - rod.length) * .19)));
        }

        velocity.add(p.getEyeLocation().getDirection()
                .setY(0).multiply(.045));

        if (velocity.lengthSquared() > 4) {
            velocity.normalize().multiply(2);
        }

        p.setVelocity(velocity);
        p.setFallDistance(0);

        s.movingUntil = ticks + 4;
    }

    // =========================================================
    // 135 - VO THANH
    // =========================================================

    @EventHandler(ignoreCancelled = true)
    public void onSculk(GenericGameEvent event) {
        if (event.isAsynchronous()
                || event.getEvent() != GameEvent.STEP) return;

        if (!(event.getEntity() instanceof Player p)) return;

        if (p.isOnGround()
                && level(p.getInventory().getBoots(),
                "vo_thanh") > 0) {

            event.setCancelled(true);
        }
    }

    // =========================================================
    // 136 + 143 - HOI THUONG / CHIEN KY
    // =========================================================

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident trident)
                || !(trident.getShooter() instanceof Player p)) return;

        ItemStack item = trident.getItemStack();

        int returning = level(item, "hoi_thuong");
        int banner = level(item, "chien_ky_bat_diet");

        if (trident.getLoyaltyLevel() <= 0) returning = 0;

        if (!p.isSneaking() || !ready(p, "chien_ky_bat_diet")) {
            banner = 0;
        }

        if (returning <= 0 && banner <= 0) return;

        Spear data = new Spear(
                p, returning, banner,
                em.hits.fixed(p, 2), ticks + 600);

        spears.put(trident.getUniqueId(), data);
    }

    private void tickSpears() {
        for (var entry : new ArrayList<>(spears.entrySet())) {
            UUID id = entry.getKey();
            Spear data = entry.getValue();

            Entity raw = Bukkit.getEntity(id);
            Player p = Bukkit.getPlayer(data.owner);

            if (!(raw instanceof Trident trident)
                    || p == null || !trident.isValid()
                    || ticks >= data.expiry
                    || !p.getWorld().equals(trident.getWorld())) {

                spears.remove(id);
                continue;
            }

            if (data.level <= 0 || !data.returning
                    || !trident.hasDealtDamage()
                    || data.returnedHits >= data.level
                    || trident.isInBlock()) continue;

            Vector towardOwner = p.getEyeLocation().toVector()
                    .subtract(trident.getLocation().toVector());

            if (trident.getVelocity().dot(towardOwner) <= 0) {
                continue;
            }

            for (Entity e : trident.getNearbyEntities(1.1, 1.1, 1.1)) {
                if (!(e instanceof LivingEntity victim)
                        || !target(p, victim)
                        || !data.touched.add(victim.getUniqueId())) {
                    continue;
                }

                data.damage.hit(victim,
                        victim instanceof Player ? 2 : 3 + data.level);

                fx(victim.getEyeLocation(), Particle.CRIT, 8);

                if (++data.returnedHits >= data.level) break;
            }
        }
    }

    // =========================================================
    // 137 + 146 - KHUC XA / TAM TINH DINH TIEN
    // Called by EnchantManager.onEntityShootBow().
    // =========================================================

    public boolean shoot(EntityShootBowEvent event) {
        if (event.isCancelled()
                || !(event.getEntity() instanceof Player p)
                || !(event.getProjectile() instanceof AbstractArrow arrow)
                || arrow instanceof Trident
                || !p.isSneaking()) return false;

        ItemStack bow = event.getBow();
        if (bow == null) return false;

        int volleyLevel = level(bow, "tam_tinh_dinh_tien");
        int bounceLevel = level(bow, "khuc_xa");

        if (volleyLevel <= 0 && bounceLevel <= 0) return false;

        if (em.getEnchantLevel(bow, "sa_hoang") > 0) {
            return false;
        }

        if (volleyLevel > 0 && ready(p, "tam_tinh_dinh_tien")) {
            State s = state(p);

            if (s.volley != null
                    && s.volley.arrows.size() >= volleyLevel) {
                event.setCancelled(true);
                bar(p, "Đã đủ tên! Thả SHIFT để phóng.");
                return true;
            }

            Vector velocity = arrow.getVelocity().clone();

            if (velocity.lengthSquared() < .001) {
                velocity = p.getEyeLocation().getDirection()
                        .multiply(Math.max(.4, event.getForce() * 3));
            }

            Location origin = arrow.getLocation().clone();
            Vector direction = velocity.clone().normalize();

            RayTraceResult ray = origin.getWorld().rayTrace(
                    origin, direction, 3,
                    FluidCollisionMode.NEVER, true, .15,
                    e -> e instanceof LivingEntity && !e.equals(p));

            double distance = ray == null ? 3 :
                    Math.max(0, ray.getHitPosition()
                            .distance(origin.toVector()) - .35);

            if (distance < .45) {
                event.setCancelled(true);
                bar(p, "Không đủ khoảng trống để treo tên.");
                return true;
            }

            if (s.volley == null) {
                s.volley = new Volley(
                        em.hits.fixed(p, 6), ticks + 160);
            }

            Location destination = origin.clone().add(
                    direction.multiply(distance));

            HeldArrow held = new HeldArrow(
                    arrow, velocity, arrow.hasGravity(), destination);

            s.volley.arrows.add(held);

            arrow.setVelocity(new Vector());
            arrow.setGravity(false);
            arrow.setPersistent(false);
            arrow.setPickupStatus(
                    AbstractArrow.PickupStatus.DISALLOWED);

            s.volley.damage.track(arrow);

            bar(p, "Tam Tinh Đình Tiễn: "
                    + s.volley.arrows.size() + "/" + volleyLevel);

            return true;
        }

        if (bounceLevel > 0 && ready(p, "khuc_xa")) {
            bounces.put(arrow.getUniqueId(), new Bounce(
                    bounceLevel == 3 ? 2 : 1,
                    bounceLevel == 1 ? .35 : .15,
                    ticks + 400));

            start(p, "khuc_xa");
        }

        return false;
    }

    private void tickVolley(Player p, State s) {
        Volley volley = s.volley;
        if (volley == null) return;

        if (ticks >= volley.expiry || !p.isSneaking()) {
            releaseVolley(p, s, true);
            return;
        }

        if (em.isSilenced(p.getUniqueId())) {
            releaseVolley(p, s, false);
            return;
        }

        volley.arrows.removeIf(held ->
                !held.arrow().isValid() || held.arrow().isDead());

        if (volley.arrows.isEmpty()) {
            s.volley = null;
            return;
        }

        for (HeldArrow held : volley.arrows) {
            AbstractArrow arrow = held.arrow();

            if (!arrow.getWorld().equals(p.getWorld())
                    || !loaded(held.position())) {

                releaseVolley(p, s, false);
                return;
            }

            if (!near(arrow.getLocation(), held.position(), .15)) {
                if (!arrow.teleport(held.position())) {
                    arrow.remove();
                    continue;
                }
            }

            arrow.setVelocity(new Vector());

            if (ticks % 6 == 0) {
                fx(held.position(), Particle.ENCHANT, 5);
            }
        }
    }

    private void releaseVolley(Player p, State s, boolean shoot) {
        Volley volley = s.volley;

        if (volley == null) return;
        s.volley = null;

        for (HeldArrow held : volley.arrows) {
            AbstractArrow arrow = held.arrow();

            if (!arrow.isValid()) continue;

            if (shoot && !stopping && p.isOnline() && !p.isDead()
                    && arrow.getWorld().equals(p.getWorld())
                    && !em.isSilenced(p.getUniqueId())) {

                arrow.setGravity(held.gravity());
                arrow.setVelocity(held.velocity());
                volley.damage.track(arrow);

                fx(arrow.getLocation(), Particle.END_ROD, 5);
            } else {
                arrow.remove();
            }
        }

        if (shoot && p.isOnline() && !stopping) {
            p.playSound(p.getLocation(),
                    Sound.ENTITY_ARROW_SHOOT, 1f, 1.3f);
        }

        if (!volley.arrows.isEmpty()) {
            start(p, "tam_tinh_dinh_tien");
        }
    }

    @EventHandler(priority = EventPriority.HIGH,
            ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        UUID id = projectile.getUniqueId();

        if (projectile instanceof FishHook hook
                && hook.getShooter() instanceof Player p
                && event.getHitBlock() != null) {

            State s = states.get(p.getUniqueId());

            if (s != null && s.rod != null && s.rod.hook.equals(id)) {
                attach(p, s.rod, event.getHitBlock(),
                        event.getHitBlockFace());
            }

            return;
        }

        if (projectile instanceof Trident trident
                && trident.getShooter() instanceof Player p) {

            Spear data = spears.get(id);
            if (data == null) return;

            data.returning = true;

            if (event.getHitEntity() != null) {
                data.touched.add(event.getHitEntity().getUniqueId());
            }

            if (data.bannerLevel > 0
                    && event.getHitBlock() != null
                    && ready(p, "chien_ky_bat_diet")) {

                Location center = event.getHitBlock()
                        .getLocation().add(.5, 1.05, .5);

                state(p).banner = new Banner(
                        center, data.bannerLevel, ticks + 160);

                ring(center, 3 + data.bannerLevel,
                        Particle.END_ROD, 22);

                start(p, "chien_ky_bat_diet");
            }

            data.bannerLevel = 0;
            return;
        }

        Bounce bounce = bounces.remove(id);

        if (bounce == null || bounce.expiry() <= ticks
                || !(projectile instanceof AbstractArrow arrow)
                || event.getHitBlock() == null
                || event.getHitBlockFace() == null
                || !(arrow.getShooter() instanceof Player owner)) {
            return;
        }

        Vector velocity = arrow.getVelocity().clone();

        if (velocity.lengthSquared() < .01) return;

        BlockFace face = event.getHitBlockFace();
        Vector normal = face.getDirection();

        Vector reflected = velocity.clone().subtract(
                normal.clone().multiply(2 * velocity.dot(normal)));

        Block hit = event.getHitBlock();

        RayTraceResult trace = hit.rayTrace(
                arrow.getLocation(),
                velocity.clone().normalize(),
                velocity.length() + 1,
                FluidCollisionMode.NEVER);

        Location origin;

        if (trace != null) {
            origin = trace.getHitPosition().toLocation(hit.getWorld())
                    .add(normal.clone().multiply(.25));
        } else {
            origin = hit.getLocation().add(.5, .5, .5)
                    .add(normal.clone().multiply(.75));
        }

        if (!loaded(origin) || !origin.getBlock().isPassable()) return;

        double damage = arrow.getDamage() * (1 - bounce.loss());
        boolean gravity = arrow.hasGravity();
        boolean critical = arrow.isCritical();
        int fire = arrow.getFireTicks();

        event.setCancelled(true);

        Arrow next = origin.getWorld().spawn(
                origin, Arrow.class, a -> {
                    a.setShooter(owner);
                    a.setGravity(gravity);
                    a.setDamage(damage);
                    a.setCritical(critical);
                    a.setVelocity(reflected);
                    a.setPersistent(false);
                    a.setFireTicks(Math.max(0, fire));

                    a.setPickupStatus(
                            AbstractArrow.PickupStatus.DISALLOWED);
                });

        arrow.remove();

        if (bounce.remaining() > 1) {
            bounces.put(next.getUniqueId(),
                    new Bounce(
                            bounce.remaining() - 1,
                            bounce.loss(),
                            bounce.expiry()));
        }

        fx(origin, Particle.WITCH, 12);

        owner.playSound(origin,
                Sound.ENTITY_ARROW_SHOOT, .8f, 1.7f);
    }

    // =========================================================
    // ACTIVE SKILL DISPATCHER
    // Called by EnchantManager.onPlayerInteract().
    // =========================================================

    public boolean interact(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return false;

        Action action = event.getAction();

        if (action != Action.RIGHT_CLICK_AIR
                && action != Action.RIGHT_CLICK_BLOCK) return false;

        Player p = event.getPlayer();
        PlayerInventory inventory = p.getInventory();

        boolean shift = p.isSneaking();
        String skill = null;
        int lv = 0;

        if (shift && hand(p, "det_loi_hu_khong") > 0) {
            skill = "det_loi_hu_khong";
            lv = hand(p, skill);

        } else if (!shift && hand(p, "nghenh_kiem") > 0) {
            skill = "nghenh_kiem";
            lv = hand(p, skill);

        } else if (!shift && hand(p, "dia_chan_hoan") > 0) {
            skill = "dia_chan_hoan";
            lv = hand(p, skill);

        } else if (shift && hand(p, "tram_anh_doat_hon") > 0) {
            skill = "tram_anh_doat_hon";
            lv = hand(p, skill);

        } else if (shift && inventory.getItemInMainHand()
                .getType().isAir()) {

            int helmet = level(inventory.getHelmet(), "thien_dien");

            int chest = level(inventory.getChestplate(),
                    "thien_luat_tam_hoi_phan_quyet");

            if (helmet > 0
                    && (p.getLocation().getPitch() > 45 || chest <= 0)) {
                skill = "thien_dien";
                lv = helmet;
            } else if (chest > 0) {
                skill = "thien_luat_tam_hoi_phan_quyet";
                lv = chest;
            }
        }

        if (skill == null) {
            return shift && usesSneak(p);
        }

        if (action == Action.RIGHT_CLICK_BLOCK
                && event.useItemInHand() == Event.Result.DENY) {
            return true;
        }

        event.setCancelled(true);

        if (!ready(p, skill)) {
            long remaining = em.cooldownUntil(
                    p.getUniqueId(), skill) - now();

            bar(p, em.isSilenced(p.getUniqueId())
                    ? "Bạn đang bị Câm Lặng!"
                    : "Hồi chiêu: "
                    + Math.max(0, (remaining + 999) / 1000) + "s");

            return true;
        }

        State s = state(p);

        boolean success = switch (skill) {
            case "det_loi_hu_khong" -> makeBridge(p, lv);

            case "nghenh_kiem" -> {
                s.parryUntil = now()
                        + new int[]{0, 200, 280, 350}[lv];

                p.playSound(p.getLocation(),
                        Sound.ITEM_SHIELD_BLOCK, .7f, 1.65f);

                bar(p, "⚔ Nghênh Kiếm!");
                yield true;
            }

            case "dia_chan_hoan" -> {
                if (!p.isOnGround()) {
                    bar(p, "Phải đứng trên mặt đất!");
                    yield false;
                }

                s.quake = new Wave(
                        p.getLocation(), lv, ticks,
                        em.hits.fixed(p, 5));

                p.getWorld().playSound(
                        p.getLocation(),
                        Sound.ITEM_MACE_SMASH_GROUND, 1.2f, .7f);

                yield true;
            }

            case "thien_dien" -> disguise(p, s, lv);
            case "tram_anh_doat_hon" -> createShadow(p, lv);

            case "thien_luat_tam_hoi_phan_quyet" -> {
                createBells(p, s);
                yield true;
            }

            default -> false;
        };

        if (success) start(p, skill);

        return true;
    }

    // =========================================================
    // 138 - DET LOI HU KHONG
    // =========================================================

    private boolean makeBridge(Player p, int lv) {
        if (!allowed(p.getWorld())) {
            bar(p, "Thế giới này chưa cho phép tạo cầu tạm.");
            return false;
        }

        if (p.getGameMode() == GameMode.ADVENTURE
                || em.movementLocked(p.getUniqueId())) return false;

        int max = Math.max(0, Math.min(720, plugin.getConfig()
                .getInt("expansion.max-temporary-blocks", 360)));

        int length = 3 + lv * 2;

        Vector direction = p.getLocation().getDirection().setY(0);

        if (direction.lengthSquared() < .001) {
            bar(p, "Hãy nhìn về phía trước!");
            return false;
        }

        direction.normalize();

        int dx = Math.abs(direction.getX()) > Math.abs(direction.getZ())
                ? (int) Math.signum(direction.getX()) : 0;

        int dz = dx == 0 ? (int) Math.signum(direction.getZ()) : 0;

        Block base = p.getLocation().getBlock()
                .getRelative(BlockFace.DOWN);

        int placed = 0;

        for (int i = 1; i <= length; i++) {
            for (int side = 0; side < 2; side++) {
                if (bridges.size() >= max) return placed > 0;

                Block b = base.getRelative(
                        dx * i - dz * side, 0,
                        dz * i + dx * side);

                Location loc = b.getLocation();

                if (!loaded(loc)
                        || !p.getWorld().getWorldBorder().isInside(loc)
                        || !b.getType().isAir()
                        || bridges.containsKey(loc)) continue;

                BlockState original = b.getState();
                Material material = original.getType();

                boolean accepted = false;

                try {
                    b.setType(Material.LIGHT_BLUE_STAINED_GLASS, false);

                    BlockPlaceEvent check = new BlockPlaceEvent(
                            b, original, base,
                            new ItemStack(Material.LIGHT_BLUE_STAINED_GLASS),
                            p, true, EquipmentSlot.HAND);

                    Bukkit.getPluginManager().callEvent(check);

                    if (check.isCancelled() || !check.canBuild()
                            || b.getType()
                            != Material.LIGHT_BLUE_STAINED_GLASS) {
                        continue;
                    }

                    bridges.put(loc, new BridgeBlock(
                            p.getUniqueId(), material,
                            ticks + 90 + 30L * i / length));

                    accepted = true;
                    placed++;

                    fx(loc.clone().add(.5, 1.1, .5),
                            Particle.END_ROD, 2);

                } finally {
                    if (!accepted && b.getType()
                            == Material.LIGHT_BLUE_STAINED_GLASS) {

                        original.update(true, false);
                    }
                }
            }
        }

        if (placed == 0) {
            bar(p, "Không thể tạo cầu tại vị trí này.");
            return false;
        }

        bar(p, "Dệt Lối Hư Không: Cầu sẽ biến mất sau 6 giây.");
        return true;
    }

    private void restoreBridge(Location l, BridgeBlock data) {
        if (!loaded(l)) return;

        Block b = l.getBlock();

        if (b.getType() == Material.LIGHT_BLUE_STAINED_GLASS) {
            b.setType(data.original(), false);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent event) {
        if (bridges.isEmpty()) return;

        event.blockList().removeIf(
                b -> bridges.containsKey(b.getLocation()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) {
        if (bridges.isEmpty()) return;

        event.blockList().removeIf(
                b -> bridges.containsKey(b.getLocation()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(BlockPistonExtendEvent event) {
        if (bridges.isEmpty()) return;

        if (event.getBlocks().stream()
                .anyMatch(b -> bridges.containsKey(b.getLocation()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onStickyPiston(BlockPistonRetractEvent event) {
        if (bridges.isEmpty()) return;

        if (event.getBlocks().stream()
                .anyMatch(b -> bridges.containsKey(b.getLocation()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        if (bridges.isEmpty()) return;

        bridges.entrySet().removeIf(entry -> {
            Location l = entry.getKey();

            if (l.getWorld().equals(event.getWorld())
                    && (l.getBlockX() >> 4) == event.getChunk().getX()
                    && (l.getBlockZ() >> 4) == event.getChunk().getZ()) {

                restoreBridge(l, entry.getValue());
                return true;
            }

            return false;
        });
    }

    // =========================================================
    // 139 - NGHENH KIEM
    // 140 - DOAN MACH
    // 145 - CO THANH
    // 147 - TRAM ANH DOAT HON
    // =========================================================

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onPreAttack(PrePlayerAttackEntityEvent event) {
        if (!event.willAttack()) return;

        Player p = event.getPlayer();
        State s = state(p);

        s.attackTarget = event.getAttacked().getUniqueId();
        s.attackTick = ticks;
        s.fullAttack = p.getAttackCooldown() >= .95f;

        if (s.mask != null) removeMask(p, s);
    }

    @EventHandler(priority = EventPriority.LOW,
            ignoreCancelled = true)
    public void onCombat(EntityDamageByEntityEvent event) {
        UUID id = event.getEntity().getUniqueId();
        Shadow shadow = shadows.get(id);

        if (shadow != null) {
            event.setCancelled(true);

            if (!(event.getDamager() instanceof Player owner)
                    || !owner.getUniqueId().equals(shadow.owner())
                    || em.hits.isSkill(event)
                    || event.getCause()
                    != EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
                return;
            }

            State state = states.get(owner.getUniqueId());

            if (state == null || state.attackTick != ticks
                    || !id.equals(state.attackTarget)) return;

            Entity raw = Bukkit.getEntity(shadow.victim());

            if (raw instanceof LivingEntity victim
                    && target(owner, victim)
                    && near(owner.getLocation(),
                    shadow.stand().getLocation(), 6)) {

                shadow.damage().hit(victim,
                        Math.max(0, event.getDamage()) * shadow.ratio());

                fx(shadow.stand().getEyeLocation(),
                        Particle.SOUL, 8);
            }

            return;
        }

        if (!(event.getEntity() instanceof Player victim)) return;

        State s = state(victim);
        long time = now();

        if (s.parryUntil > time
                && !em.hits.isSkill(event)
                && event.getCause()
                == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getDamager() instanceof LivingEntity enemy
                && hand(victim, "nghenh_kiem") > 0) {

            boolean ordinary = true;

            if (enemy instanceof Player player) {
                State attack = states.get(player.getUniqueId());

                ordinary = attack != null
                        && attack.attackTick == ticks
                        && id.equals(attack.attackTarget);
            }

            Vector facing = victim.getLocation()
                    .getDirection().setY(0);

            Vector towards = enemy.getLocation().toVector()
                    .subtract(victim.getLocation().toVector()).setY(0);

            if (ordinary && facing.lengthSquared() > .001
                    && towards.lengthSquared() > .001
                    && facing.normalize().dot(towards.normalize()) > .05) {

                event.setCancelled(true);

                s.parryUntil = 0;
                em.startCooldown(id, "nghenh_kiem", 3);

                fx(victim.getEyeLocation(),
                        Particle.ELECTRIC_SPARK, 16);

                victim.playSound(victim.getLocation(),
                        Sound.ITEM_SHIELD_BLOCK, 1f, 1.6f);

                bar(victim, "⚔ Nghênh Kiếm: Đỡ đòn thành công!");
                return;
            }
        }

        Player attacker = attacker(event.getDamager());

        if (attacker == null || attacker.equals(victim)
                || ally(attacker, victim)
                || event.getFinalDamage() <= 0) return;

        int lv = level(victim.getInventory()
                .getLeggings(), "co_thanh");

        if (lv <= 0) return;

        UUID attackerId = attacker.getUniqueId();

        s.attackers.values().removeIf(expiry -> expiry <= time);

        boolean firstHit = !s.attackers.containsKey(attackerId);
        boolean surrounded = !s.attackers.isEmpty();

        s.attackers.put(attackerId, time + 4000);

        if (firstHit && surrounded
                && s.guarded.getOrDefault(attackerId, 0L) <= time) {

            double reduction = new double[]{0, .20, .30, .40}[lv];

            event.setDamage(event.getDamage() * (1 - reduction));

            s.guarded.put(attackerId, time + 12000);

            bar(victim, "Cô Thành: Giảm "
                    + Math.round(reduction * 100) + "% sát thương.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onSuccessfulHit(EntityDamageByEntityEvent event) {
        if (event.getFinalDamage() <= 0) return;

        Player source = attacker(event.getDamager());

        if (source != null) {
            State s = states.get(source.getUniqueId());

            if (s != null && s.mask != null) {
                removeMask(source, s);
            }
        }

        if (em.hits.isSkill(event)
                || !(event.getDamager() instanceof Player p)
                || !(event.getEntity() instanceof LivingEntity victim)
                || event.getCause()
                != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || !target(p, victim)) return;

        int lv = hand(p, "doan_mach");
        if (lv <= 0) return;

        State s = state(p);

        if (!s.fullAttack || s.attackTick != ticks
                || !victim.getUniqueId().equals(s.attackTarget)
                || em.cooldownUntil(p.getUniqueId(),
                "doan_mach") > now()) return;

        s.fullAttack = false;

        double ratio = new double[]{0, .25, .40, .50}[lv];

        wounds.put(victim.getUniqueId(),
                new Wound(ratio, ticks + (2L + lv) * 20));

        start(p, "doan_mach");

        fx(victim.getEyeLocation(), Particle.CRIMSON_SPORE, 12);

        bar(p, "Đoạn Mạch: Giảm "
                + Math.round(ratio * 100) + "% hồi máu.");
    }

    public double reduceHeal(LivingEntity target, double amount) {
        if (amount <= 0 || !Double.isFinite(amount)) return 0;

        Wound wound = wounds.get(target.getUniqueId());

        if (wound == null || wound.end <= ticks) return amount;

        double prevent = amount * wound.ratio;

        if (target instanceof Player) {
            prevent = Math.min(prevent,
                    Math.max(0, 6 - wound.prevented));
        }

        wound.prevented += prevent;

        return Math.max(0, amount - prevent);
    }

    @EventHandler(priority = EventPriority.HIGH,
            ignoreCancelled = true)
    public void onHealing(EntityRegainHealthEvent event) {
        if (!(event.getEntity() instanceof LivingEntity e)
                || !wounds.containsKey(e.getUniqueId())) return;

        event.setAmount(reduceHeal(e, event.getAmount()));
    }

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onResurrect(EntityResurrectEvent event) {
        wounds.remove(event.getEntity().getUniqueId());
    }

    // =========================================================
    // 141 - DIA CHAN HOAN
    // =========================================================

    private void tickWave(Player p, State s) {
        Wave wave = s.quake;
        if (wave == null) return;

        long age = ticks - wave.start;

        if (age > 30 || !loaded(wave.center)
                || !p.getWorld().equals(wave.center.getWorld())) {
            s.quake = null;
            return;
        }

        double radius = (4 + wave.level * 2) * age / 30.0;

        if (age % 2 == 0) {
            ring(wave.center, radius, Particle.CRIT, 24);
        }

        for (Entity entity : wave.center.getWorld().getNearbyEntities(
                wave.center, radius + .6, 2, radius + .6)) {

            if (!(entity instanceof LivingEntity victim)
                    || !target(p, victim)
                    || wave.touched.contains(victim.getUniqueId())) {
                continue;
            }

            double dx = victim.getLocation().getX()
                    - wave.center.getX();

            double dz = victim.getLocation().getZ()
                    - wave.center.getZ();

            if (Math.abs(Math.hypot(dx, dz) - radius) > .55) {
                continue;
            }

            wave.touched.add(victim.getUniqueId());

            if (!victim.isOnGround()) continue;

            wave.damage.hit(victim,
                    victim instanceof Player
                            ? 2 + wave.level
                            : 5 + wave.level * 3);

            fx(victim.getLocation(), Particle.CRIT, 6);
        }
    }

    // =========================================================
    // 142 - HO LO DUOC SU
    // =========================================================

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onDrink(PlayerItemConsumeEvent event) {
        Player p = event.getPlayer();

        if (level(p.getInventory().getChestplate(),
                "ho_lo_duoc_su") <= 0) return;

        ItemStack item = event.getItem();

        if (item.getType() != Material.POTION
                || !(item.getItemMeta() instanceof PotionMeta meta)) {
            return;
        }

        PotionType type = meta.getBasePotionType();

        if (type == PotionType.HEALING
                || type == PotionType.STRONG_HEALING) {

            state(p).drinkUntil = ticks + 3;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onOverheal(EntityRegainHealthEvent event) {
        if (!(event.getEntity() instanceof Player p)
                || event.getRegainReason()
                != EntityRegainHealthEvent.RegainReason.MAGIC) {
            return;
        }

        State s = states.get(p.getUniqueId());

        if (s == null || s.drinkUntil < ticks) return;
        s.drinkUntil = -1;

        int lv = level(p.getInventory()
                .getChestplate(), "ho_lo_duoc_su");

        if (lv <= 0 || em.cooldownUntil(
                p.getUniqueId(), "ho_lo_duoc_su") > now()) return;

        double available = Math.max(0, maxHealth(p) - p.getHealth());

        double extra = Math.max(0, event.getAmount() - available);

        if (extra <= 0) return;

        Player chosen = null;
        double lowest = 1;

        for (Entity entity : p.getNearbyEntities(
                3 + lv, 3 + lv, 3 + lv)) {

            if (!(entity instanceof Player other)
                    || other.equals(p) || other.isDead()
                    || !ally(p, other)
                    || !near(p.getLocation(),
                    other.getLocation(), 3 + lv)) continue;

            double fraction = other.getHealth() / maxHealth(other);

            if (fraction < lowest) {
                lowest = fraction;
                chosen = other;
            }
        }

        if (chosen == null) return;

        double before = chosen.getHealth();

        em.heal(chosen, extra);

        if (chosen.getHealth() > before) {
            start(p, "ho_lo_duoc_su");

            fx(chosen.getEyeLocation(), Particle.HEART, 5);

            bar(p, "Hồ Lô Dược Sư: Đã hỗ trợ "
                    + chosen.getName() + ".");
        }
    }

    // =========================================================
    // 143 - CHIEN KY BAT DIET
    // =========================================================

    private void tickBanner(Player p, State s,
                            Map<UUID, Integer> boosts) {

        Banner banner = s.banner;

        if (banner == null) return;

        if (ticks >= banner.expiry
                || !loaded(banner.center)
                || !p.getWorld().equals(banner.center.getWorld())) {
            s.banner = null;
            return;
        }

        if (ticks % 10 == 0) {
            ring(banner.center, 3 + banner.level,
                    Particle.END_ROD, 20);

            for (int y = 0; y <= 5; y++) {
                Location point = banner.center.clone()
                        .add(0, y * .4, 0);

                point.getWorld().spawnParticle(
                        Particle.END_ROD, point, 1, 0, 0, 0, 0);
            }

            fx(banner.center.clone().add(.35, 1.9, 0),
                    Particle.TOTEM_OF_UNDYING, 7);
        }

        Set<UUID> enemies = new HashSet<>();
        List<UUID> recipients = new ArrayList<>();

        for (Player other : banner.center.getWorld().getPlayers()) {
            if (other.isDead()
                    || other.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }

            if (ally(p, other)) {
                if (near(other.getLocation(),
                        banner.center, 3 + banner.level)) {
                    recipients.add(other.getUniqueId());
                }

                continue;
            }

            if (!target(p, other)
                    || !near(other.getLocation(), banner.center, 1.5)) {
                continue;
            }

            UUID id = other.getUniqueId();
            enemies.add(id);

            long since = banner.capturing.computeIfAbsent(
                    id, key -> ticks);

            if (ticks - since >= 40) {
                s.banner = null;

                fx(banner.center, Particle.CLOUD, 18);

                bar(p, "Chiến Kỳ đã bị đối thủ phá hủy!");
                bar(other, "Bạn đã phá hủy Chiến Kỳ!");

                return;
            }
        }

        banner.capturing.keySet().retainAll(enemies);

        for (UUID id : recipients) {
            boosts.merge(id, banner.level, Math::max);
        }
    }

    // =========================================================
    // 144 - THIEN DIEN
    // =========================================================

    private boolean disguise(Player p, State s, int lv) {
        if (s.mask != null || !p.isOnGround() || p.isInsideVehicle()) {
            return false;
        }

        if (p.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
            bar(p, "Hãy chờ hiệu ứng tàng hình hiện tại kết thúc.");
            return false;
        }

        Block below = p.getLocation().getBlock()
                .getRelative(BlockFace.DOWN);

        if (!below.getType().isSolid()) {
            bar(p, "Phải đứng trên một khối đặc.");
            return false;
        }

        int duration = (3 + 3 * lv) * 20;
        Location origin = p.getLocation().clone();

        BlockDisplay display = p.getWorld().spawn(
                origin.getBlock().getLocation(),
                BlockDisplay.class,
                d -> {
                    d.setGravity(false);
                    d.setPersistent(false);
                    d.setBlock(below.getBlockData());
                });

        boolean applied = p.addPotionEffect(new PotionEffect(
                PotionEffectType.INVISIBILITY,
                duration, 0, false, false, false));

        if (!applied) {
            display.remove();
            return false;
        }

        s.mask = new Mask(origin, display, ticks + duration);

        updateMask(p, s.mask, false);

        bar(p, "Thiên Diện: Đứng yên để duy trì ngụy trang.");
        return true;
    }

    private void updateMask(Player p, Mask mask, boolean restore) {
        Map<EquipmentSlot, ItemStack> real =
                new EnumMap<>(EquipmentSlot.class);

        Map<EquipmentSlot, ItemStack> empty =
                new EnumMap<>(EquipmentSlot.class);

        for (EquipmentSlot slot : EQUIPMENT) {
            ItemStack item = p.getInventory().getItem(slot);

            real.put(slot, item == null
                    ? new ItemStack(Material.AIR) : item.clone());

            empty.put(slot, new ItemStack(Material.AIR));
        }

        for (Player viewer : p.getTrackedBy()) {
            if (viewer.equals(p) || !viewer.canSee(p)) continue;

            boolean eyes = !restore
                    && em.getEnchantLevel(
                    viewer.getInventory().getHelmet(),
                    "hoa_nhan_kim_tinh") > 0
                    && near(p.getLocation(), viewer.getLocation(), 35);

            viewer.sendEquipmentChange(p,
                    restore || eyes ? real : empty);

            if (eyes) {
                viewer.hideEntity(plugin, mask.display());

                viewer.spawnParticle(
                        Particle.END_ROD,
                        p.getEyeLocation(), 4,
                        .2, .25, .2, .01);
            } else {
                viewer.showEntity(plugin, mask.display());
            }
        }
    }

    private void removeMask(Player p, State s) {
        Mask mask = s.mask;

        if (mask == null) return;

        s.mask = null;

        PotionEffect invisibility =
                p.getPotionEffect(PotionEffectType.INVISIBILITY);

        if (invisibility != null
                && invisibility.getAmplifier() == 0
                && !invisibility.isAmbient()
                && !invisibility.hasParticles()
                && !invisibility.hasIcon()
                && invisibility.getDuration() <= 240) {

            p.removePotionEffect(PotionEffectType.INVISIBILITY);
        }

        if (p.isOnline()) {
            updateMask(p, mask, true);
        }

        mask.display().remove();
    }

    @EventHandler(priority = EventPriority.HIGH,
            ignoreCancelled = true)
    public void onMaskMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition()
                || event instanceof PlayerTeleportEvent) return;

        State s = states.get(event.getPlayer().getUniqueId());

        if (s == null || s.mask == null || event.getTo() == null) return;

        Location loc = s.mask.origin().clone();

        loc.setYaw(event.getTo().getYaw());
        loc.setPitch(event.getTo().getPitch());

        event.setTo(loc);
    }

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onMaskTeleport(PlayerTeleportEvent event) {
        State s = states.get(event.getPlayer().getUniqueId());

        if (s != null && s.mask != null) {
            removeMask(event.getPlayer(), s);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onUnmask(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)
                || event.getFinalDamage() <= 0) return;

        State s = states.get(p.getUniqueId());

        if (s != null && s.mask != null) {
            removeMask(p, s);
        }
    }

    // =========================================================
    // 147 - TRAM ANH DOAT HON
    // =========================================================

    private boolean createShadow(Player p, int lv) {
        LivingEntity victim = aim(p, 14);

        if (victim == null) {
            bar(p, "Không tìm thấy mục tiêu!");
            return false;
        }

        for (Shadow shadow : shadows.values()) {
            if (shadow.victim().equals(victim.getUniqueId())) {
                bar(p, "Mục tiêu đã bị tách bóng!");
                return false;
            }
        }

        Location point = null;

        for (int i = 0; i < 8; i++) {
            double angle = Math.toRadians(i * 45);

            Location test = victim.getLocation().clone().add(
                    Math.cos(angle) * 3, 0,
                    Math.sin(angle) * 3);

            if (clear(test)) {
                point = test;
                break;
            }
        }

        if (point == null) {
            bar(p, "Không đủ khoảng trống để tách bóng.");
            return false;
        }

        ArmorStand stand = point.getWorld().spawn(
                point, ArmorStand.class, a -> {
                    a.setGravity(false);
                    a.setPersistent(false);
                    a.setCanPickupItems(false);
                    a.setArms(true);
                    a.setBasePlate(false);
                    a.setGlowing(true);
                    a.setSilent(true);

                    a.customName(Component.text(
                            "Bóng: " + victim.getName()));

                    a.setCustomNameVisible(true);
                });

        double ratio = new double[]{0, .30, .40, .50}[lv];

        shadows.put(stand.getUniqueId(), new Shadow(
                p.getUniqueId(),
                victim.getUniqueId(),
                stand,
                ratio,
                ticks + (2L + lv) * 20,
                em.hits.fixed(p, 6)));

        fx(point, Particle.SQUID_INK, 24);

        bar(p, "Trảm Ảnh Đoạt Hồn: Đã tách bóng đối thủ!");
        return true;
    }

    @EventHandler(ignoreCancelled = true)
    public void onShadowEquipment(PlayerArmorStandManipulateEvent event) {
        if (shadows.containsKey(
                event.getRightClicked().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST,
            ignoreCancelled = true)
    public void onShadowDamage(EntityDamageEvent event) {
        if (event instanceof EntityDamageByEntityEvent) return;

        if (shadows.containsKey(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    private void tickShadows() {
        for (var entry : new ArrayList<>(shadows.entrySet())) {
            Shadow shadow = entry.getValue();

            Player owner = Bukkit.getPlayer(shadow.owner());
            Entity victim = Bukkit.getEntity(shadow.victim());

            if (owner == null || owner.isDead()
                    || victim == null || victim.isDead()
                    || !victim.isValid()
                    || !shadow.stand().isValid()
                    || ticks >= shadow.expiry()
                    || !victim.getWorld().equals(
                    shadow.stand().getWorld())
                    || near(victim.getLocation(),
                    shadow.stand().getLocation(), 1)) {

                shadow.stand().remove();
                shadows.remove(entry.getKey());
                continue;
            }

            fx(shadow.stand().getEyeLocation(),
                    Particle.SQUID_INK, 4);
        }
    }

    // =========================================================
    // 148 - THIEN CO KHA TRAC
    // =========================================================

    public void notice(UUID casterId, String skill, long end) {
        if (stopping || end <= now()) return;

        Player caster = Bukkit.getPlayer(casterId);

        String actualId = switch (skill) {
            case "huyen_vu_shield" -> "huyen_vu";
            case "ky_lan_bless" -> "ky_lan";
            case "hoa_nhan_beam" -> "hoa_nhan_kim_tinh";
            case "tu_thanh_domain" -> "tu_thanh";
            case "cuu_ngu_roar" -> "cuu_ngu_chi_ton";
            case "thanh_long_orb" -> "thanh_long";
            case "chu_tuoc_orb" -> "chu_tuoc";
            default -> skill;
        };

        CustomEnchant ce = em.getEnchant(actualId);

        if (caster == null || ce == null || !ce.isActiveSkill()) return;

        for (Entity entity : caster.getNearbyEntities(24, 24, 24)) {
            if (!(entity instanceof Player viewer)
                    || viewer.equals(caster)
                    || viewer.isDead()
                    || ally(caster, viewer)) continue;

            int lv = level(viewer.getInventory().getHelmet(),
                    "thien_co_kha_trac");

            if (lv <= 0) continue;

            int distance = new int[]{0, 10, 16, 24}[lv];

            if (!near(viewer.getLocation(),
                    caster.getLocation(), distance)
                    || !viewer.canSee(caster)
                    || !viewer.hasLineOfSight(caster)) continue;

            LinkedHashMap<String, Long> known =
                    state(viewer).observed.computeIfAbsent(
                            casterId, key -> new LinkedHashMap<>());

            known.remove(skill);
            known.put(skill, end);

            while (known.size() > lv) {
                known.remove(known.keySet().iterator().next());
            }
        }
    }

    private void showCooldowns(Player p, State s) {
        if (s.observed.isEmpty()) return;

        int lv = level(p.getInventory().getHelmet(),
                "thien_co_kha_trac");

        if (lv <= 0) {
            s.observed.clear();
            return;
        }

        LivingEntity target = aim(p, new int[]{0, 10, 16, 24}[lv]);

        if (!(target instanceof Player enemy)
                || !p.canSee(enemy)
                || !p.hasLineOfSight(enemy)) return;

        LinkedHashMap<String, Long> known =
                s.observed.get(enemy.getUniqueId());

        if (known == null || known.isEmpty()) return;

        long time = now();
        List<String> lines = new ArrayList<>();

        for (var entry : known.entrySet()) {
            String id = entry.getKey();

            long remaining = Math.min(entry.getValue(),
                    em.cooldownUntil(enemy.getUniqueId(), id)) - time;

            if (remaining <= 0) continue;

            String actual = switch (id) {
                case "huyen_vu_shield" -> "huyen_vu";
                case "ky_lan_bless" -> "ky_lan";
                case "hoa_nhan_beam" -> "hoa_nhan_kim_tinh";
                case "tu_thanh_domain" -> "tu_thanh";
                case "cuu_ngu_roar" -> "cuu_ngu_chi_ton";
                case "thanh_long_orb" -> "thanh_long";
                case "chu_tuoc_orb" -> "chu_tuoc";
                default -> id;
            };

            CustomEnchant ce = em.getEnchant(actual);
            if (ce == null) continue;

            lines.add(ce.getDisplayName() + " "
                    + String.format(Locale.ROOT,
                    "%.1fs", remaining / 1000.0));
        }

        if (!lines.isEmpty()) {
            bar(p, enemy.getName() + " | "
                    + String.join(" • ", lines));
        }
    }

    // =========================================================
    // 149 - LUONG GIOI THIEN MON
    // =========================================================

    private void makeGate(Player p, State s, Location destination) {
        String skill = "luong_gioi_thien_mon";

        if (!ready(p, skill)
                || em.movementLocked(p.getUniqueId())
                || em.isInLifeDeathArena(p.getUniqueId())) return;

        if (!allowed(p.getWorld())) {
            bar(p, "Thế giới này chưa cho phép cổng không gian.");
            return;
        }

        if (!clear(destination)) {
            bar(p, "Vị trí cổng không đủ khoảng trống.");
            return;
        }

        if (s.firstGate == null || ticks >= s.firstGateUntil) {
            s.firstGate = destination.clone();
            s.firstGateUntil = ticks + 300;

            fx(destination, Particle.SOUL_FIRE_FLAME, 18);

            bar(p, "Đã đặt Thiên Môn. Hãy đặt cổng thứ hai!");
            return;
        }

        if (!near(s.firstGate, destination, 32)
                || near(s.firstGate, destination, 2)
                || !clear(s.firstGate)) {

            bar(p, "Hai cổng phải cách nhau từ 2 đến 32 block.");
            return;
        }

        int max = Math.max(0, Math.min(50, plugin.getConfig()
                .getInt("expansion.max-active-portals", 30)));

        long count = states.values().stream()
                .filter(other -> other.gate != null).count();

        if (count >= max && s.gate == null) {
            bar(p, "Server đã đạt giới hạn cổng không gian.");
            return;
        }

        s.gate = new Gate(
                s.firstGate.clone(),
                destination.clone(),
                ticks + 200);

        s.firstGate = null;

        start(p, skill);

        p.playSound(p.getLocation(),
                Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.4f);

        bar(p, "Lưỡng Giới Thiên Môn: Đã mở trong 10 giây!");
    }

    private void gateSide(Location input, Location output,
                          Particle color) {

        if (!clear(input) || !clear(output)) return;

        if (ticks % 5 == 0) {
            for (int i = 0; i < 14; i++) {
                double a = Math.PI * 2 * i / 14;

                Location point = input.clone().add(
                        Math.sin(a) * .85,
                        1 + Math.cos(a), 0);

                point.getWorld().spawnParticle(
                        color, point, 1, 0, 0, 0, 0);
            }
        }

        Location center = input.clone().add(0, 1, 0);

        for (Entity entity : input.getWorld().getNearbyEntities(
                center, .9, 1.1, .9)) {

            if (!(entity instanceof Player
                    || entity instanceof Monster
                    || entity instanceof AbstractArrow
                    || entity instanceof Fireball)) continue;

            if (entity instanceof Wither
                    || entity instanceof EnderDragon
                    || entity instanceof Warden
                    || entity.isInsideVehicle()
                    || !entity.getPassengers().isEmpty()
                    || entity.isDead()
                    || !entity.isValid()) continue;

            if (entity instanceof AbstractArrow arrow
                    && arrow.isInBlock()) continue;

            UUID id = entity.getUniqueId();

            if (portalDelay.getOrDefault(id, 0L) > ticks) continue;

            if (entity instanceof Player player) {
                if (player.getGameMode() == GameMode.SPECTATOR
                        || em.movementLocked(id)
                        || em.isInLifeDeathArena(id)) continue;
            }

            Location destination = output.clone();

            destination.setYaw(entity.getLocation().getYaw());
            destination.setPitch(entity.getLocation().getPitch());

            if (entity instanceof Projectile) {
                destination.add(0, 1, 0);
            } else if (entity.getHeight() > 2.0
                    || entity.getWidth() > 1.0) {
                continue;
            }

            if (!clear(destination)) continue;

            Vector velocity = entity.getVelocity().clone();

            if (entity.teleport(destination,
                    PlayerTeleportEvent.TeleportCause.PLUGIN)) {

                portalDelay.put(id, ticks + 20);

                entity.setVelocity(velocity);
                fx(destination, Particle.PORTAL, 12);
            }
        }
    }

    private void tickGate(Player p, State s) {
        if (s.firstGate != null && ticks >= s.firstGateUntil) {
            s.firstGate = null;
        }

        Gate gate = s.gate;
        if (gate == null) return;

        if (ticks >= gate.expiry()
                || !p.getWorld().equals(gate.a().getWorld())
                || !loaded(gate.a()) || !loaded(gate.b())
                || !allowed(p.getWorld())) {

            s.gate = null;
            return;
        }

        gateSide(gate.a(), gate.b(), Particle.SOUL_FIRE_FLAME);
        gateSide(gate.b(), gate.a(), Particle.FLAME);
    }

    // =========================================================
    // 150 - THIEN LUAT: TAM HOI PHAN QUYET
    // =========================================================

    private void createBells(Player p, State s) {
        if (s.bells != null) {
            s.bells.display().remove();
        }

        Location center = p.getLocation().clone();

        ItemDisplay display = p.getWorld().spawn(
                center.clone().add(0, 4.5, 0),
                ItemDisplay.class,
                d -> {
                    d.setItemStack(new ItemStack(Material.BELL));
                    d.setGravity(false);
                    d.setPersistent(false);
                    d.setGlowing(true);
                    d.setGlowColorOverride(Color.YELLOW);

                    var transform = d.getTransformation();
                    transform.getScale().set(3f, 3f, 3f);
                    d.setTransformation(transform);
                });

        s.bells = new Bells(
                center, display, ticks, em.hits.fixed(p, 6));

        for (Player other : center.getWorld().getPlayers()) {
            if (!near(center, other.getLocation(), 12)) continue;

            other.sendMessage("§6§l⚖ THIÊN LUẬT ĐÃ GIÁNG XUỐNG!");
            other.sendMessage(
                    "§eĐứng yên khi tiếng chuông vang lên!");
        }

        ring(center, 12, Particle.END_ROD, 36);
    }

    private void tickBells(Player caster, State s) {
        Bells bells = s.bells;
        if (bells == null) return;

        long age = ticks - bells.start();
        Location center = bells.center();

        if (age > 180 || !loaded(center)
                || !caster.getWorld().equals(center.getWorld())
                || !bells.display().isValid()) {

            bells.display().remove();
            s.bells = null;
            return;
        }

        if (age % 8 == 0) {
            ring(center, 12, Particle.END_ROD, 28);
        }

        if (age == 48 || age == 108 || age == 168) {
            ring(center, 12, Particle.FLAME, 40);

            for (Player other : center.getWorld().getPlayers()) {
                if (near(center, other.getLocation(), 12)) {
                    bar(other, "⚠ DỪNG DI CHUYỂN!");

                    other.playSound(
                            other.getLocation(),
                            Sound.BLOCK_NOTE_BLOCK_PLING,
                            1f, .6f);
                }
            }
        }

        if (age != 60 && age != 120 && age != 180) return;

        int stage = (int) age / 60;

        center.getWorld().playSound(
                center, Sound.BLOCK_BELL_USE,
                2.0f, .65f + stage * .1f);

        ring(center, 12, Particle.ELECTRIC_SPARK, 42);

        for (Entity entity : center.getWorld().getNearbyEntities(
                center, 12, 12, 12)) {

            if (!(entity instanceof LivingEntity target)
                    || target instanceof ArmorStand
                    || target.isDead()
                    || !near(center, target.getLocation(), 12)) {
                continue;
            }

            if (target instanceof Player player) {
                if (player.getGameMode() == GameMode.CREATIVE
                        || player.getGameMode() == GameMode.SPECTATOR) {
                    continue;
                }

                State other = states.get(player.getUniqueId());
                if (other == null) continue;

                var input = player.getCurrentInput();

                boolean intentional =
                        input.isForward() || input.isBackward()
                                || input.isLeft() || input.isRight()
                                || input.isJump();

                boolean moving =
                        other.movingUntil >= ticks
                                && (intentional
                                || other.rod != null
                                && other.rod.swinging);

                if (!moving) continue;

                if (other.pushedUntil >= ticks && !intentional) {
                    continue;
                }

                bells.damage().hit(player, stage);

                bar(player, "⚖ Phán quyết lần " + stage + "!");

                fx(player.getLocation(),
                        Particle.ELECTRIC_SPARK, 12);

            } else if (target instanceof Monster
                    && target.getVelocity().lengthSquared() > .02) {

                bells.damage().hit(target, stage * 4.0);
            }
        }

        if (age == 180) {
            bells.display().remove();
            s.bells = null;
        }
    }

    // =========================================================
    // SHARED TICK LOOP
    // Registered once by EnchantCraftPlugin.onEnable().
    // =========================================================

    public void tick() {
        if (stopping) return;

        ticks++;

        boolean five = ticks % 5 == 0;
        boolean ten = ticks % 10 == 0;
        boolean second = ticks % 20 == 0;

        Map<UUID, Integer> boosts = five
                ? new HashMap<>() : Collections.emptyMap();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.isOnline() || p.isDead()) continue;

            UUID id = p.getUniqueId();

            State s = states.get(id);

            if (s == null) {
                if (!second) continue;

                s = state(p);
            }

            if (s.rod != null) tickRod(p, s);
            if (s.volley != null) tickVolley(p, s);
            if (s.quake != null) tickWave(p, s);
            if (s.bells != null) tickBells(p, s);

            if (s.gate != null || s.firstGate != null) {
                tickGate(p, s);
            }

            if (five && s.banner != null) {
                tickBanner(p, s, boosts);
            }

            if (five && s.mask != null) {
                Mask mask = s.mask;

                if (ticks >= mask.expiry()
                        || !mask.display().isValid()
                        || !near(mask.origin(), p.getLocation(), .85)
                        || !p.hasPotionEffect(
                        PotionEffectType.INVISIBILITY)
                        || level(p.getInventory().getHelmet(),
                        "thien_dien") <= 0) {

                    removeMask(p, s);
                } else if (ten) {
                    updateMask(p, mask, false);
                }
            }

            if (ten) {
                ruler(p);
                showCooldowns(p, s);
            }

            if (second) {
                rainBottle(p, s);

                long time = now();

                s.attackers.values().removeIf(v -> v <= time);
                s.guarded.values().removeIf(v -> v <= time);

                s.observed.entrySet().removeIf(entry -> {
                    UUID otherId = entry.getKey();

                    if (Bukkit.getPlayer(otherId) == null) {
                        return true;
                    }

                    entry.getValue().entrySet().removeIf(record ->
                            record.getValue() <= time
                                    || em.cooldownUntil(
                                    otherId, record.getKey()) <= time);

                    return entry.getValue().isEmpty();
                });
            }
        }

        if (five && !boosts.isEmpty()) {
            boosts.forEach((id, lv) -> {
                double ratio = new double[]{0, .20, .35, .50}[lv];

                em.accelerate(id, Math.round(250 * ratio));
            });
        }

        if (!spears.isEmpty()) tickSpears();

        if (five && !shadows.isEmpty()) tickShadows();

        if (!bridges.isEmpty()) {
            bridges.entrySet().removeIf(entry -> {
                if (entry.getValue().expiry() > ticks) return false;

                restoreBridge(entry.getKey(), entry.getValue());
                return true;
            });
        }

        if (second) {
            wounds.values().removeIf(w -> w.end <= ticks);
            portalDelay.values().removeIf(v -> v <= ticks);

            bounces.entrySet().removeIf(entry -> {
                if (entry.getValue().expiry() <= ticks) return true;

                Entity e = Bukkit.getEntity(entry.getKey());
                return e == null || !e.isValid();
            });
        }
    }

    // =========================================================
    // CLEANUP
    // =========================================================

    private void removePlayer(Player p) {
        UUID id = p.getUniqueId();
        State s = states.get(id);

        if (s != null) {
            if (s.mask != null) removeMask(p, s);

            if (s.volley != null) {
                releaseVolley(p, s, false);
            }

            if (s.bells != null) {
                s.bells.display().remove();
            }

            states.remove(id);
        }

        wounds.remove(id);
        portalDelay.remove(id);

        spears.values().removeIf(data -> data.owner.equals(id));

        shadows.entrySet().removeIf(entry -> {
            Shadow shadow = entry.getValue();

            if (shadow.owner().equals(id)
                    || shadow.victim().equals(id)) {

                shadow.stand().remove();
                return true;
            }

            return false;
        });

        bridges.entrySet().removeIf(entry -> {
            if (!entry.getValue().owner().equals(id)) return false;

            restoreBridge(entry.getKey(), entry.getValue());
            return true;
        });

        for (State other : states.values()) {
            other.observed.remove(id);
            other.attackers.remove(id);
            other.guarded.remove(id);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        removePlayer(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        removePlayer(event.getEntity());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        removePlayer(event.getPlayer());
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        UUID id = event.getEntity().getUniqueId();

        wounds.remove(id);

        if (shadows.remove(id) != null) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    public void cleanup() {
        stopping = true;

        for (var entry : new ArrayList<>(states.entrySet())) {
            Player p = Bukkit.getPlayer(entry.getKey());
            State s = entry.getValue();

            if (s.mask != null) {
                if (p != null) {
                    removeMask(p, s);
                } else {
                    s.mask.display().remove();
                }
            }

            if (s.volley != null) {
                for (HeldArrow held : s.volley.arrows) {
                    held.arrow().remove();
                }
            }

            if (s.bells != null) {
                s.bells.display().remove();
            }
        }

        for (Shadow shadow : shadows.values()) {
            shadow.stand().remove();
        }

        for (var entry : new ArrayList<>(bridges.entrySet())) {
            restoreBridge(entry.getKey(), entry.getValue());
        }

        states.clear();
        wounds.clear();
        spears.clear();
        bounces.clear();
        shadows.clear();
        portalDelay.clear();
        bridges.clear();
    }
}
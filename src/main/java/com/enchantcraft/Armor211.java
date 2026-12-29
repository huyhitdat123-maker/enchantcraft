package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

public final class Armor211 implements Listener {

    private final EnchantCraftPlugin plugin;
    private final EnchantManager em;

    private final Map<UUID, State> players = new HashMap<>();

    private static final List<EquipmentSlot> PRIORITY = List.of(
            EquipmentSlot.LEGS,
            EquipmentSlot.CHEST,
            EquipmentSlot.HEAD,
            EquipmentSlot.FEET
    );

    private static final List<EquipmentSlot> DISPLAY = List.of(
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    );

    private static final Set<String> TAP_SKILLS = Set.of(
            "huyen_vu",
            "ky_lan",
            "hoa_nhan_kim_tinh",
            "tu_thanh",
            "cuu_ngu_chi_ton"
    );

    enum Input {
        TAP, RIGHT, SHIFT_RIGHT, JUMP, NONE
    }

    record Pick(EquipmentSlot slot, Material material,
                String id, int level) {}

    private record Grant(
            String source,
            PotionEffect effect,
            int tick
    ) {}

    private static final class State {
        List<Pick> worn = List.of();
        Pick pending;
        EquipmentSlot preferred;
        final Map<PotionEffectType, Grant> grants = new HashMap<>();
    }

    private UUID castingPlayer;
    private String castingSkill;

    Armor211(EnchantCraftPlugin plugin, EnchantManager em) {
        this.plugin = plugin;
        this.em = em;
    }

    static boolean piece(ItemStack item) {
        return item != null
                && !item.getType().isAir()
                && CustomEnchant.TargetType.ARMOR.matches(item.getType());
    }

    static String slotName(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> "Mũ";
            case CHEST -> "Áo";
            case LEGS -> "Quần";
            case FEET -> "Giày";
            default -> "Khác";
        };
    }

    private boolean correctSlot(ItemStack item, EquipmentSlot slot) {
        if (item == null || item.getType().isAir()) return false;

        Material type = item.getType();

        return switch (slot) {
            case HEAD -> CustomEnchant.TargetType.HELMET.matches(type);
            case CHEST -> CustomEnchant.TargetType.CHESTPLATE.matches(type);
            case LEGS -> CustomEnchant.TargetType.LEGGINGS.matches(type);
            case FEET -> CustomEnchant.TargetType.BOOTS.matches(type);
            default -> false;
        };
    }

    static Input input(CustomEnchant ce) {
        if (ce == null || !ce.isActiveSkill()) return Input.NONE;

        String id = ce.getId();

        if (id.equals("can_dau_van")) return Input.JUMP;
        if (TAP_SKILLS.contains(id)) return Input.TAP;

        return switch (ce.getTrigger().toUpperCase(Locale.ROOT)) {
            case "SNEAK" -> Input.TAP;
            case "INTERACT", "RIGHT_CLICK" -> Input.RIGHT;
            case "SNEAK_INTERACT", "SHIFT_RIGHT_CLICK" ->
                    Input.SHIFT_RIGHT;
            default -> Input.NONE;
        };
    }

    static String clock(String id) {
        return switch (id) {
            case "huyen_vu" -> "huyen_vu_shield";
            case "ky_lan" -> "ky_lan_bless";
            case "hoa_nhan_kim_tinh" -> "hoa_nhan_beam";
            case "tu_thanh" -> "tu_thanh_domain";
            case "cuu_ngu_chi_ton" -> "cuu_ngu_roar";
            default -> id;
        };
    }

    static int cooldown(CustomEnchant ce) {
        return switch (ce.getId()) {
            case "huyen_vu" -> 18;
            case "ky_lan" -> 15;
            case "hoa_nhan_kim_tinh" -> 10;
            case "tu_thanh" -> 20;
            case "cuu_ngu_chi_ton" -> 18;
            case "can_dau_van" -> 20;
            default -> ce.getCooldown();
        };
    }

    static String gesture(CustomEnchant ce) {
        return switch (input(ce)) {
            case TAP -> "Nhấn rồi thả Shift";
            case RIGHT -> "Chuột phải";
            case SHIFT_RIGHT -> "Shift + Chuột phải";
            case JUMP -> "Shift + Nhảy";
            case NONE -> "Theo mô tả sách";
        };
    }

    private List<Pick> read(Player p) {
        List<Pick> result = new ArrayList<>(4);

        for (EquipmentSlot slot : PRIORITY) {
            ItemStack item = p.getInventory().getItem(slot);

            if (!correctSlot(item, slot)) continue;

            var map = em.getItemEnchants(item);

            if (!em.validEquipment(item)) continue;

            for (var entry : map.entrySet()) {
                CustomEnchant ce = em.getEnchant(entry.getKey());

                if (ce == null || !ce.isActiveSkill()
                        || !ce.getTargetType().matches(item.getType())) {
                    continue;
                }

                if (em.isForbiddenEnchant(ce.getId())
                        && !plugin.getForbiddenManager()
                        .mayUse(p, item, ce.getId())) continue;

                int lv = Math.min(ce.getMaxLevel(), entry.getValue());

                if (lv > 0) {
                    result.add(new Pick(
                            slot, item.getType(), ce.getId(), lv));
                }

                break;
            }
        }

        return List.copyOf(result);
    }

    State refresh(Player p) {
        UUID id = p.getUniqueId();

        State s = players.computeIfAbsent(id, k -> new State());

        List<Pick> current = read(p);

        if (s.worn.equals(current)) return s;

        List<Pick> previous = s.worn;

        s.worn = current;
        s.pending = null;

        for (Pick old : previous) {
            if (current.contains(old)) continue;

            em.stopArmor211(p, old.id());
            removeGrants(p, s, old.id());
        }

        return s;
    }

    private Pick choose(State s, Input type) {
        Pick first = null;

        for (Pick pick : s.worn) {
            CustomEnchant ce = em.getEnchant(pick.id());

            if (input(ce) != type) continue;

            if (pick.slot() == s.preferred) return pick;
            if (first == null) first = pick;
        }

        return first;
    }

    private boolean valid(Player p) {
        return p.isOnline()
                && !p.isDead()
                && p.getGameMode() != GameMode.SPECTATOR;
    }

    private boolean cast(Player p, Pick pick) {
        if (pick == null || !valid(p)) return false;

        State s = refresh(p);

        if (!s.worn.contains(pick)) return false;

        ItemStack item = p.getInventory().getItem(pick.slot());

        if (!correctSlot(item, pick.slot())
                || item.getType() != pick.material()
                || em.getEnchantLevel(item, pick.id()) != pick.level()) {
            return false;
        }

        CustomEnchant ce = em.getEnchant(pick.id());

        if (ce == null || !ce.isActiveSkill()) return false;

        if (em.isSilenced(p.getUniqueId())) {
            p.sendActionBar(Component.text(
                    "✖ Đang bị Câm Lặng!"));
            return false;
        }

        if (em.isForbiddenEnchant(pick.id())
                && !plugin.getForbiddenManager()
                .mayUse(p, item, pick.id())) return false;

        long until = em.cooldownUntil(
                p.getUniqueId(), clock(pick.id()));

        long left = until - System.currentTimeMillis();

        if (left > 0 && !em.hasTimeAnchor211(p, pick.id())) {
            p.sendActionBar(Component.text(String.format(
                    Locale.ROOT, "%s • %s còn %.1fs",
                    slotName(pick.slot()),
                    ce.getDisplayName(),
                    left / 1000.0)));
            return false;
        }

        UUID oldCaster = castingPlayer;
        String oldSkill = castingSkill;

        castingPlayer = p.getUniqueId();
        castingSkill = pick.id();

        try {
            return em.castArmor211(
                    p, item, ce, pick.level(),
                    clock(pick.id()), cooldown(ce));
        } finally {
            castingPlayer = oldCaster;
            castingSkill = oldSkill;
        }
    }

    void sneak(PlayerToggleSneakEvent event) {
        if (event.isCancelled()) return;

        Player p = event.getPlayer();

        if (!valid(p)) return;

        State s = refresh(p);

        if (event.isSneaking()) {
            s.pending = null;

            ItemStack hand = p.getInventory().getItemInMainHand();

            if (!hand.getType().isAir() && em.extra.usesSneak(p)) {
                return;
            }

            s.pending = choose(s, Input.TAP);
            return;
        }

        Pick pending = s.pending;
        s.pending = null;

        if (pending != null) cast(p, pending);
    }

    boolean interact(PlayerInteractEvent event) {
        Player p = event.getPlayer();

        if (!valid(p)) return false;

        Action action = event.getAction();

        if (action != Action.RIGHT_CLICK_AIR
                && action != Action.RIGHT_CLICK_BLOCK) return false;

        State s = refresh(p);
        s.pending = null;

        ItemStack hand = p.getInventory().getItemInMainHand();

        // Cầm một món giáp trên tay không có nghĩa là đang mặc nó.
        if (piece(hand)) return true;

        // Ưu tiên cơ chế vũ khí hiện tại của plugin.
        if (!hand.getType().isAir()) {
            for (String id : em.getItemEnchants(hand).keySet()) {
                CustomEnchant ce = em.getEnchant(id);

                if (ce != null && (ce.isActiveSkill()
                        || id.equals("bach_ho"))) return false;
            }
        }

        if (action == Action.RIGHT_CLICK_BLOCK
                && event.useItemInHand() == Event.Result.DENY) {
            return false;
        }

        Input type = p.isSneaking()
                ? Input.SHIFT_RIGHT : Input.RIGHT;

        Pick selected = choose(s, type);

        if (selected == null) return false;

        if ((selected.id().equals("thien_dien")
                || selected.id().equals("thien_luat_tam_hoi_phan_quyet"))
                && !hand.getType().isAir()) {
            return false;
        }

        event.setCancelled(true);
        cast(p, selected);

        return true;
    }

    boolean canJump(Player p) {
        if (!valid(p) || em.isSilenced(p.getUniqueId())
                || em.movementLocked(p.getUniqueId())
                || !p.getCurrentInput().isJump()) {
            return false;
        }

        State s = refresh(p);
        s.pending = null;

        Pick pick = choose(s, Input.JUMP);

        return pick != null
                && pick.slot() == EquipmentSlot.FEET
                && pick.id().equals("can_dau_van");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEquipment(EntityEquipmentChangedEvent event) {
        if (!(event.getEntity() instanceof Player p)
                || !valid(p)) return;

        for (EquipmentSlot slot : event.getEquipmentChanges().keySet()) {
            if (PRIORITY.contains(slot)) {
                refresh(p);
                plugin.getForbiddenManager().refreshArmor211(p);
                break;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityInteraction(PlayerInteractEntityEvent event) {
        State s = players.get(event.getPlayer().getUniqueId());

        if (s != null) s.pending = null;
    }

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void onPotion(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;

        State s = players.get(p.getUniqueId());
        if (s == null) return;

        PotionEffectType type = event.getModifiedType();

        if (event.getAction() == EntityPotionEffectEvent.Action.CHANGED
                && !event.isOverride()) return;

        s.grants.remove(type);

        if (!p.getUniqueId().equals(castingPlayer)
                || castingSkill == null
                || event.getNewEffect() == null
                || event.getOldEffect() != null
                || event.getCause() != EntityPotionEffectEvent.Cause.PLUGIN) {
            return;
        }

        // Chỉ theo dõi hiệu ứng mới, không nhận quyền sở hữu
        // hiệu ứng thuốc đã có từ nguồn khác.
        if (!Set.of(
                "huyen_vu", "ke_mang_guong",
                "can_mon", "ban_co_sinh_co"
        ).contains(castingSkill)) return;

        s.grants.put(type, new Grant(
                castingSkill,
                event.getNewEffect(),
                Bukkit.getCurrentTick()));
    }

    private void removeGrants(Player p, State s, String source) {
        for (var entry : new ArrayList<>(s.grants.entrySet())) {
            Grant grant = entry.getValue();

            if (!grant.source().equals(source)) continue;

            s.grants.remove(entry.getKey());

            PotionEffect current = p.getPotionEffect(entry.getKey());
            PotionEffect expected = grant.effect();

            if (current == null) continue;

            int remaining = expected.getDuration()
                    - (Bukkit.getCurrentTick() - grant.tick());

            if (current.getAmplifier() == expected.getAmplifier()
                    && current.isAmbient() == expected.isAmbient()
                    && current.hasParticles() == expected.hasParticles()
                    && current.hasIcon() == expected.hasIcon()
                    && Math.abs(current.getDuration() - remaining) <= 3) {

                p.removePotionEffect(entry.getKey());
            }
        }
    }

    public void command(Player p, String[] args) {
        State s = refresh(p);

        if (args.length >= 2) {
            String option = args[1].toLowerCase(Locale.ROOT);

            switch (option) {
                case "mu", "helmet" -> s.preferred = EquipmentSlot.HEAD;
                case "ao", "chest" -> s.preferred = EquipmentSlot.CHEST;
                case "quan", "legs" -> s.preferred = EquipmentSlot.LEGS;
                case "giay", "boots" -> s.preferred = EquipmentSlot.FEET;
                case "auto" -> s.preferred = null;

                default -> {
                    p.sendMessage(
                            "§e/ce giap [mu|ao|quan|giay|auto]");
                    return;
                }
            }

            s.pending = null;
        }

        p.sendMessage("§8§m--------------------------------");
        p.sendMessage("§6§lKỸ NĂNG GIÁP ĐANG MẶC");

        for (EquipmentSlot slot : DISPLAY) {
            Pick found = null;

            for (Pick pick : s.worn) {
                if (pick.slot() == slot) {
                    found = pick;
                    break;
                }
            }

            String prefix = "§b" + slotName(slot) + ": ";

            if (found == null) {
                p.sendMessage(prefix + "§7Không có kỹ năng hợp lệ");
                continue;
            }

            CustomEnchant ce = em.getEnchant(found.id());

            long remaining = Math.max(0,
                    em.cooldownUntil(p.getUniqueId(), clock(found.id()))
                            - System.currentTimeMillis());

            p.sendMessage(prefix + "§f" + ce.getDisplayName()
                    + " §e" + found.level()
                    + " §8| §7" + gesture(ce)
                    + (remaining > 0
                    ? " §c" + ((remaining + 999) / 1000) + "s"
                    : " §aSẵn sàng"));
        }

        p.sendMessage("§dƯu tiên: §f"
                + (s.preferred == null
                ? "Tự động" : slotName(s.preferred)));

        p.sendMessage("§6Cộng hưởng: §f"
                + plugin.getCentralGuiManager().resonance211(p));

        p.sendMessage("§7/ce giap mu|ao|quan|giay|auto");
        p.sendMessage("§8§m--------------------------------");
    }

    private void remove(Player p) {
        State s = players.get(p.getUniqueId());

        if (s == null) return;

        for (Pick pick : s.worn) {
            em.stopArmor211(p, pick.id());
            removeGrants(p, s, pick.id());
        }

        players.remove(p.getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        remove(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        remove(event.getEntity());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent event) {
        remove(event.getPlayer());
    }

    void cleanup() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            remove(p);
        }

        players.clear();
    }
}
// END ARMOR211
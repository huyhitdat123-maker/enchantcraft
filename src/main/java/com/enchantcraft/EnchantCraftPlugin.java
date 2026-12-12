package com.enchantcraft;

import com.enchantcraft.listeners.CombatAndToolEnchantListener;
import com.enchantcraft.managers.ForbiddenManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.*;

public class EnchantCraftPlugin extends JavaPlugin implements TabExecutor {

    private EnchantManager enchantManager;
    private ForbiddenManager forbiddenManager;
    private CentralGuiManager centralGuiManager;
    private CombatAndToolEnchantListener combatAndToolListener;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResourceIfMissing("enchants.yml");
        syncMissingEnchants();

        // 1. Khởi tạo các Manager cốt lõi
        this.forbiddenManager = new ForbiddenManager(this);
        this.enchantManager = new EnchantManager(this);
        this.centralGuiManager = new CentralGuiManager(this);

        // 2. Khởi tạo hệ thống 11 sách mới/chỉnh sửa & Cấm Kỵ mới
        this.combatAndToolListener = new CombatAndToolEnchantListener(this, forbiddenManager);

        // 3. Đăng ký Event Listeners
        if (enchantManager instanceof Listener listener) {
            getServer().getPluginManager().registerEvents(listener, this);
        }
        if (centralGuiManager instanceof Listener listener) {
            getServer().getPluginManager().registerEvents(listener, this);
        }
        getServer().getPluginManager().registerEvents(forbiddenManager, this);
        getServer().getPluginManager().registerEvents(combatAndToolListener, this);

        // 4. Đăng ký lệnh /ce, /ec, /phanra
        registerCommand("ce");
        registerCommand("ec");
        registerCommand("phanra");

        // 5. Vòng lặp bị động mỗi 1 giây (20 ticks)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (enchantManager != null) {
                enchantManager.tickPassives();
            }
        }, 20L, 20L);

        getLogger().info("EnchantCraft da bat thanh cong (Paper 1.21.11 - Java 21)!");
    }

    @Override
    public void onDisable() {
        if (forbiddenManager != null) {
            forbiddenManager.save();
        }
        getLogger().info("EnchantCraft da tat.");
    }

    private void registerCommand(String name) {
        PluginCommand cmd = getCommand(name);
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
    }

    private void saveResourceIfMissing(String resourceName) {
        File file = new File(getDataFolder(), resourceName);
        if (!file.exists()) {
            saveResource(resourceName, false);
        }
    }

    /**
     * Tự động đồng bộ 11 sách mới/chỉnh sửa vào enchants.yml và random_tiers (không ghi đè sách cũ)
     */
    public void syncMissingEnchants() {
        File file = new File(getDataFolder(), "enchants.yml");
        if (!file.exists()) return;
        FileConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        boolean changed = false;

        changed |= addEnchantIfMissing(cfg, "boc_pha", "&6&lBộc Phá", "vo_song", "MACE", "RIGHT_CLICK", 1.0, 10, 3, true, false,
                List.of("&7Chuột phải bật nhảy 10 block, khóa mục tiêu", "&7và lao xuống đập liên hoàn (40-60% hồi ngay)."));
        changed |= addEnchantIfMissing(cfg, "sat_thu", "&8&lSát Thủ", "cam_ky", "BOW", "BOW_SHOOT", 1.0, 0, 1, true, true,
                List.of("&7Giữ chuột phải kéo cung tụ sát khí,", "&7gây sát thương chuẩn tối đa 2048."));
        changed |= addEnchantIfMissing(cfg, "hien_te", "&4&lHiến Tế", "cam_ky", "ALL", "DEFEND", 1.0, 120, 1, false, true,
                List.of("&7Bất tử 36 giây khi nhận đòn chí tử,", "&7hạ gục kẻ địch trong 36s để hồi sinh."));
        changed |= addEnchantIfMissing(cfg, "bach_ho", "&f&lBạch Hổ", "truyen_thuyet", "SWORD", "ATTACK", 0.35, 0, 3, false, false,
                List.of("&7Tăng tốc chạy, đánh thường gầm đẩy lùi", "&7và phóng kiếm khí 360 độ."));
        changed |= addEnchantIfMissing(cfg, "sau_nong", "&e&lSáu Nòng", "huyen_thoai", "BOW", "RIGHT_CLICK", 1.0, 22, 3, true, false,
                List.of("&7Chuột phải xả liên thanh 80 mũi tên", "&7tốc độ cao (hồi chiêu 22 giây)."));
        changed |= addEnchantIfMissing(cfg, "chat_luong_cao", "&b&lChất Lượng Cao", "huyen_thoai", "ALL", "PASSIVE", 1.0, 0, 3, false, false,
                List.of("&7Tăng 15-35% chỉ số trang bị", "&7và giảm 30% hao hụt độ bền."));
        changed |= addEnchantIfMissing(cfg, "hut_mau", "&c&lHút Máu", "su_thi", "SWORD", "ATTACK", 0.40, 10, 3, true, false,
                List.of("&7Đánh thường hồi máu, chuột phải", "&7lao tới mục tiêu để hút máu."));
        changed |= addEnchantIfMissing(cfg, "cuong_ep", "&5&lCưỡng Ép", "su_thi", "SWORD", "ATTACK", 0.30, 0, 3, false, false,
                List.of("&7Đánh trúng ép địch đổi ô Hotbar", "&7và gây làm chậm cực mạnh."));
        changed |= addEnchantIfMissing(cfg, "khoi_hoa", "&a&lKhối Hóa", "su_thi", "PICKAXE", "MINE", 0.20, 0, 5, false, false,
                List.of("&7Đào quặng rơi thẳng ra Block nguyên liệu."));
        changed |= addEnchantIfMissing(cfg, "bao_hanh", "&9&lBảo Hành", "hiem", "ALL", "PASSIVE", 1.0, 0, 2, false, false,
                List.of("&7Tự hồi 50-100% độ bền khi dưới 5%", "&7và tiêu hao 1 cấp sách."));
        changed |= addEnchantIfMissing(cfg, "chuc_phuc", "&d&lChúc Phúc", "thuong", "ARMOR", "PASSIVE", 1.0, 0, 5, false, false,
                List.of("&7Hồi phục sinh lực thụ động theo thời gian."));

        if (changed) {
            try {
                cfg.save(file);
                getLogger().info("Da dong bo 11 sach moi vao enchants.yml!");
            } catch (IOException e) {
                getLogger().warning("Khong the luu enchants.yml: " + e.getMessage());
            }
        }
    }

    private boolean addEnchantIfMissing(FileConfiguration cfg, String id, String displayName, String tier,
                                        String target, String trigger, double chance, int cooldown,
                                        int maxLevel, boolean activeSkill, boolean forbidden, List<String> desc) {
        boolean modified = false;
        String path = "enchants." + id;
        if (!cfg.contains(path)) {
            cfg.set(path + ".display_name", displayName);
            cfg.set(path + ".target", target);
            cfg.set(path + ".description", desc);
            cfg.set(path + ".trigger", trigger);
            cfg.set(path + ".chance", chance);
            cfg.set(path + ".cooldown", cooldown);
            cfg.set(path + ".max_level", maxLevel);
            cfg.set(path + ".active_skill", activeSkill);
            if (forbidden) {
                cfg.set(path + ".forbidden", true);
            }
            cfg.set(path + ".actions", Collections.emptyList());
            modified = true;
        }

        String poolPath = "random_tiers." + tier + ".pool";
        if (cfg.contains(poolPath)) {
            List<String> pool = cfg.getStringList(poolPath);
            if (!pool.contains(id)) {
                pool.add(id);
                cfg.set(poolPath, pool);
                modified = true;
            }
        }
        return modified;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        // Lệnh /ce
        if (cmd.equals("ce")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Lệnh này chỉ dành cho người chơi!", NamedTextColor.RED));
                return true;
            }
            centralGuiManager.openMainHub(player);
            return true;
        }

        // Lệnh /phanra
        if (cmd.equals("phanra")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Lệnh này chỉ dành cho người chơi!", NamedTextColor.RED));
                return true;
            }
            try {
                Method method = CentralGuiManager.class.getDeclaredMethod("openSalvageGui", Player.class);
                method.setAccessible(true);
                method.invoke(centralGuiManager, player);
            } catch (Exception e) {
                centralGuiManager.openMainHub(player);
            }
            return true;
        }

        // Lệnh /ec <tên_sách> [cấp_độ] [số_lượng] (hoặc /ec reload | /ec resetforbidden)
        if (cmd.equals("ec")) {
            if (!sender.hasPermission("enchantcraft.admin") && !sender.isOp()) {
                sender.sendMessage(Component.text("Bạn không có quyền sử dụng lệnh này!", NamedTextColor.RED));
                return true;
            }

            if (args.length == 0) {
                sender.sendMessage(Component.text("Sử dụng: /ec <tên_sách> [cấp_độ] [số_lượng] | /ec <reload | resetforbidden>", NamedTextColor.YELLOW));
                return true;
            }

            String sub = args[0].toLowerCase(Locale.ROOT);

            // 1. /ec reload
            if (sub.equals("reload")) {
                reloadConfig();
                syncMissingEnchants();
                forbiddenManager.load();
                enchantManager.loadEnchants();
                combatAndToolListener.reloadEnchantsConfig();
                sender.sendMessage(Component.text("✔ Đã tải lại toàn bộ cấu hình EnchantCraft!", NamedTextColor.GREEN));
                return true;
            }

            // 2. /ec resetforbidden [id_sách]
            if (sub.equals("resetforbidden")) {
                if (args.length >= 2) {
                    String id = args[1].toLowerCase(Locale.ROOT);
                    forbiddenManager.releaseOwner(id);
                    sender.sendMessage(Component.text("✔ Đã đặt lại chủ sở hữu Cấm Kỵ: " + id, NamedTextColor.GREEN));
                } else {
                    forbiddenManager.resetAll();
                    sender.sendMessage(Component.text("✔ Đã đặt lại chủ sở hữu toàn bộ tuyệt học Cấm Kỵ!", NamedTextColor.GREEN));
                }
                return true;
            }

            // 3. Hỗ trợ phụ /ec give <người_chơi> <tên_sách> [cấp_độ] [số_lượng]
            if (sub.equals("give") && args.length >= 3) {
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage(Component.text("Không tìm thấy người chơi: " + args[1], NamedTextColor.RED));
                    return true;
                }
                String enchantId = args[2].toLowerCase(Locale.ROOT);
                int level = args.length >= 4 ? parsePositiveInt(args[3], 1, 10) : 1;
                int amount = args.length >= 5 ? parsePositiveInt(args[4], 1, 64) : 1;
                giveBooksToPlayer(sender, target, enchantId, level, amount);
                return true;
            }

            // 4. Cú pháp chính: /ec <tên_sách> [cấp_độ] [số_lượng]
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Chỉ người chơi trong game mới có thể nhận sách trực tiếp bằng /ec <tên_sách>!", NamedTextColor.RED));
                return true;
            }

            String enchantId = sub;
            int level = 1;
            int amount = 1;

            if (args.length >= 2) {
                try {
                    level = Math.max(1, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Component.text("Cấp độ phải là số nguyên (ví dụ: /ec " + enchantId + " 3 1)!", NamedTextColor.RED));
                    return true;
                }
            }
            if (args.length >= 3) {
                try {
                    amount = Math.min(64, Math.max(1, Integer.parseInt(args[2])));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Component.text("Số lượng phải là số nguyên từ 1 đến 64!", NamedTextColor.RED));
                    return true;
                }
            }

            giveBooksToPlayer(sender, player, enchantId, level, amount);
            return true;
        }

        return false;
    }

    private int parsePositiveInt(String raw, int def, int max) {
        try {
            int val = Integer.parseInt(raw);
            return Math.min(max, Math.max(1, val));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private void giveBooksToPlayer(CommandSender sender, Player target, String enchantId, int level, int amount) {
        ItemStack sample = enchantManager.createEnchantBook(enchantId, level);
        if (sample == null) {
            sender.sendMessage(Component.text("Không tìm thấy ID sách phù phép: " + enchantId, NamedTextColor.RED));
            return;
        }
        for (int i = 0; i < amount; i++) {
            ItemStack book = enchantManager.createEnchantBook(enchantId, level);
            if (book != null) {
                target.getInventory().addItem(book).values()
                        .forEach(drop -> target.getWorld().dropItemNaturally(target.getLocation(), drop));
            }
        }
        sender.sendMessage(Component.text("✔ Đã nhận " + amount + "x sách [" + enchantId + "] cấp " + level + "!", NamedTextColor.GREEN));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("ec")) {
            if (!sender.hasPermission("enchantcraft.admin") && !sender.isOp()) {
                return Collections.emptyList();
            }
            if (args.length == 1) {
                List<String> suggestions = new ArrayList<>(getAllConfiguredEnchantIds());
                suggestions.add("reload");
                suggestions.add("resetforbidden");
                return filterPrefix(suggestions, args[0]);
            }
            if (args.length == 2) {
                if (args[0].equalsIgnoreCase("resetforbidden")) {
                    return filterPrefix(new ArrayList<>(ForbiddenManager.FORBIDDEN_IDS), args[1]);
                }
                if (args[0].equalsIgnoreCase("give")) {
                    List<String> names = new ArrayList<>();
                    for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
                    return filterPrefix(names, args[1]);
                }
                if (!args[0].equalsIgnoreCase("reload")) {
                    return filterPrefix(List.of("1", "2", "3", "4", "5"), args[1]);
                }
            }
            if (args.length == 3) {
                if (args[0].equalsIgnoreCase("give")) {
                    return filterPrefix(getAllConfiguredEnchantIds(), args[2]);
                }
                if (!args[0].equalsIgnoreCase("reload") && !args[0].equalsIgnoreCase("resetforbidden")) {
                    return filterPrefix(List.of("1", "2", "5", "10", "16", "64"), args[2]);
                }
            }
            if (args.length == 4 && args[0].equalsIgnoreCase("give")) {
                return filterPrefix(List.of("1", "2", "3", "4", "5"), args[3]);
            }
            if (args.length == 5 && args[0].equalsIgnoreCase("give")) {
                return filterPrefix(List.of("1", "2", "5", "10", "64"), args[4]);
            }
        }

        return Collections.emptyList();
    }

    private List<String> getAllConfiguredEnchantIds() {
        File file = new File(getDataFolder(), "enchants.yml");
        if (!file.exists()) return Collections.emptyList();
        FileConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = cfg.getConfigurationSection("enchants");
        if (sec == null) return Collections.emptyList();
        return new ArrayList<>(sec.getKeys(false));
    }

    private List<String> filterPrefix(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String opt : options) {
            if (opt.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(opt);
            }
        }
        return result;
    }

    public EnchantManager getEnchantManager() {
        return enchantManager;
    }

    public ForbiddenManager getForbiddenManager() {
        return forbiddenManager;
    }

    public CentralGuiManager getCentralGuiManager() {
        return centralGuiManager;
    }

    public CombatAndToolEnchantListener getCombatAndToolListener() {
        return combatAndToolListener;
    }
}

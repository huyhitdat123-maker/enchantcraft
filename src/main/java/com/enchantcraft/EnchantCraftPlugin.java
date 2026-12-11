package com.enchantcraft;

import com.enchantcraft.gui.DoDenGuiManager;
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
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class EnchantCraftPlugin extends JavaPlugin implements TabExecutor {

    private EnchantManager enchantManager;
    private ForbiddenManager forbiddenManager;
    private CentralGuiManager centralGuiManager;
    private CombatAndToolEnchantListener combatAndToolListener;
    private DoDenGuiManager doDenGuiManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResourceIfMissing("enchants.yml");
        saveResourceIfMissing("doden.yml");

        // 1. Khởi tạo các Manager cốt lõi
        this.forbiddenManager = new ForbiddenManager(this);
        this.enchantManager = new EnchantManager(this);
        this.centralGuiManager = new CentralGuiManager(this);

        // 2. Khởi tạo hệ thống 11 sách mới/chỉnh sửa & Sòng Bạc Đỏ Đen
        this.combatAndToolListener = new CombatAndToolEnchantListener(this, forbiddenManager);
        this.doDenGuiManager = new DoDenGuiManager(this, forbiddenManager);

        // 3. Đăng ký Event Listeners
        if (enchantManager instanceof Listener listener) {
            getServer().getPluginManager().registerEvents(listener, this);
        }
        if (centralGuiManager instanceof Listener listener) {
            getServer().getPluginManager().registerEvents(listener, this);
        }
        getServer().getPluginManager().registerEvents(forbiddenManager, this);
        getServer().getPluginManager().registerEvents(combatAndToolListener, this);
        getServer().getPluginManager().registerEvents(doDenGuiManager, this);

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

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        // Lệnh /ce [doden]
        if (cmd.equals("ce")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Lệnh này chỉ dành cho người chơi!", NamedTextColor.RED));
                return true;
            }
            if (args.length > 0 && args[0].equalsIgnoreCase("doden")) {
                doDenGuiManager.openDoDenGui(player);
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

        // Lệnh /ec <reload|resetforbidden|give>
        if (cmd.equals("ec")) {
            if (!sender.hasPermission("enchantcraft.admin") && !sender.isOp()) {
                sender.sendMessage(Component.text("Bạn không có quyền sử dụng lệnh này!", NamedTextColor.RED));
                return true;
            }

            if (args.length == 0) {
                sender.sendMessage(Component.text("Sử dụng: /ec <reload | resetforbidden | give <người_chơi> <id_sách> [cấp]>", NamedTextColor.YELLOW));
                return true;
            }

            String sub = args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "reload" -> {
                    reloadConfig();
                    forbiddenManager.load();
                    enchantManager.loadEnchants();
                    combatAndToolListener.reloadEnchantsConfig();
                    doDenGuiManager.reloadConfigs();
                    sender.sendMessage(Component.text("✔ Đã tải lại toàn bộ cấu hình EnchantCraft & Sòng Bạc Đỏ Đen!", NamedTextColor.GREEN));
                }
                case "resetforbidden" -> {
                    if (args.length >= 2) {
                        String id = args[1].toLowerCase(Locale.ROOT);
                        forbiddenManager.releaseOwner(id);
                        sender.sendMessage(Component.text("✔ Đã đặt lại chủ sở hữu Cấm Kỵ: " + id, NamedTextColor.GREEN));
                    } else {
                        forbiddenManager.resetAll();
                        sender.sendMessage(Component.text("✔ Đã đặt lại chủ sở hữu toàn bộ tuyệt học Cấm Kỵ!", NamedTextColor.GREEN));
                    }
                }
                case "give" -> {
                    if (args.length < 3) {
                        sender.sendMessage(Component.text("Sử dụng: /ec give <người_chơi> <id_sách> [cấp]", NamedTextColor.RED));
                        return true;
                    }
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) {
                        sender.sendMessage(Component.text("Không tìm thấy người chơi: " + args[1], NamedTextColor.RED));
                        return true;
                    }
                    String enchantId = args[2].toLowerCase(Locale.ROOT);
                    int level = 1;
                    if (args.length >= 4) {
                        try {
                            level = Math.max(1, Integer.parseInt(args[3]));
                        } catch (NumberFormatException e) {
                            sender.sendMessage(Component.text("Cấp độ không hợp lệ!", NamedTextColor.RED));
                            return true;
                        }
                    }

                    ItemStack book = enchantManager.createEnchantBook(enchantId, level);
                    if (book == null) {
                        sender.sendMessage(Component.text("Không tìm thấy ID sách phù phép: " + enchantId, NamedTextColor.RED));
                        return true;
                    }
                    target.getInventory().addItem(book).values()
                            .forEach(drop -> target.getWorld().dropItemNaturally(target.getLocation(), drop));
                    sender.sendMessage(Component.text("✔ Đã trao sách " + enchantId + " cấp " + level + " cho " + target.getName(), NamedTextColor.GREEN));
                }
                default -> sender.sendMessage(Component.text("Sử dụng: /ec <reload | resetforbidden | give>", NamedTextColor.YELLOW));
            }
            return true;
        }

        return false;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("ce")) {
            if (args.length == 1) {
                return filterPrefix(List.of("doden"), args[0]);
            }
            return Collections.emptyList();
        }

        if (cmd.equals("ec")) {
            if (!sender.hasPermission("enchantcraft.admin") && !sender.isOp()) {
                return Collections.emptyList();
            }
            if (args.length == 1) {
                return filterPrefix(List.of("reload", "resetforbidden", "give"), args[0]);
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
            }
            if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
                return filterPrefix(getAllConfiguredEnchantIds(), args[2]);
            }
            if (args.length == 4 && args[0].equalsIgnoreCase("give")) {
                return filterPrefix(List.of("1", "2", "3", "4", "5"), args[3]);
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

    public DoDenGuiManager getDoDenGuiManager() {
        return doDenGuiManager;
    }
}

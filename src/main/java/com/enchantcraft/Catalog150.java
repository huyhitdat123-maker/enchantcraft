package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import com.enchantcraft.managers.ForbiddenManager;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class Catalog150 {

    private Catalog150() {}

    private static final Map<String, Integer> EXPECTED = Map.of(
            "thuong", 32,
            "hiem", 23,
            "su_thi", 28,
            "huyen_thoai", 18,
            "truyen_thuyet", 15,
            "vo_song", 17,
            "thuong_co", 10,
            "cam_ky", 7
    );

    public static YamlConfiguration read(File file) {
        YamlConfiguration cfg = new YamlConfiguration();
        try {
            cfg.load(file);
            return cfg;
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Không đọc được " + file.getName()
                            + ". Không ghi đè tập tin lỗi.", ex);
        }
    }

    public static void saveAtomic(YamlConfiguration cfg, File file)
            throws IOException {
        Path dest = file.toPath().toAbsolutePath();
        Files.createDirectories(dest.getParent());
        Path tmp = Files.createTempFile(
                dest.getParent(), "ec-", ".tmp");

        try {
            cfg.save(tmp.toFile());
            read(tmp.toFile());

            try {
                Files.move(tmp, dest,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, dest,
                        StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    static boolean merge(EnchantCraftPlugin plugin,
                         YamlConfiguration current) {
        YamlConfiguration defaults = new YamlConfiguration();

        try (InputStream in = plugin.getResource("enchants.yml")) {
            if (in == null) throw new IOException("Missing enchants.yml");
            defaults.load(new InputStreamReader(
                    in, StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Không đọc được danh mục trong JAR.", e);
        }

        validate(defaults);

        if (!current.isConfigurationSection("enchants")
                || !current.isConfigurationSection("random_tiers")) {
            throw new IllegalStateException(
                    "Tệp enchants.yml thiếu mục bắt buộc.");
        }

        boolean changed = false;
        ConfigurationSection source =
                Objects.requireNonNull(
                        defaults.getConfigurationSection("enchants"));

        for (String id : source.getKeys(false)) {
            String path = "enchants." + id;

            if (current.contains(path)) continue;

            ConfigurationSection section =
                    Objects.requireNonNull(
                            source.getConfigurationSection(id));

            for (String key : section.getKeys(false)) {
                current.set(path + "." + key, section.get(key));
            }

            changed = true;
        }

        for (String tier : EXPECTED.keySet()) {
            String path = "random_tiers." + tier;

            if (!current.isConfigurationSection(path)) {
                throw new IllegalStateException(
                        "Thiếu nhóm quay: " + tier);
            }

            List<String> pool = new ArrayList<>(
                    current.getStringList(path + ".pool"));

            for (String id : defaults.getStringList(path + ".pool")) {
                if (!pool.contains(id)) {
                    pool.add(id);
                    changed = true;
                }
            }

            current.set(path + ".pool", pool);

            List<String> lore = new ArrayList<>(
                    current.getStringList(path + ".lore"));

            for (int i = 0; i < lore.size(); i++) {
                String old = lore.get(i);
                String updated = old.replaceAll(
                        "\\(\\d+ cuốn\\)",
                        "(" + pool.size() + " cuốn)");

                if (!updated.equals(old)) {
                    lore.set(i, updated);
                    changed = true;
                }
            }

            current.set(path + ".lore", lore);
        }

        String path = "random_tiers.bi_an.lore";
        List<String> mystery = new ArrayList<>(
                current.getStringList(path));

        for (int i = 0; i < mystery.size(); i++) {
            String old = mystery.get(i);
            String updated = old.replace("119 cuốn", "143 cuốn");

            if (!updated.equals(old)) {
                mystery.set(i, updated);
                changed = true;
            }
        }

        current.set(path, mystery);
        validate(current);
        return changed;
    }

    static void validate(YamlConfiguration cfg) {
        ConfigurationSection books =
                cfg.getConfigurationSection("enchants");

        if (books == null || books.getKeys(false).size() != 150) {
            throw new IllegalStateException(
                    "Danh mục phải có đúng 150 phù phép.");
        }

        Set<String> assigned = new HashSet<>();
        Set<Integer> slots = new HashSet<>();
        int expansion = 0;
        int activeExpansion = 0;

        for (String id : books.getKeys(false)) {
            ConfigurationSection s =
                    Objects.requireNonNull(
                            books.getConfigurationSection(id));

            if (s.getString("display_name", "").isBlank()) {
                throw new IllegalStateException("Thiếu tên sách: " + id);
            }

            try {
                CustomEnchant.TargetType.valueOf(
                        s.getString("target", "")
                                .toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(
                        "Sai loại trang bị: " + id);
            }

            double chance = s.getDouble("chance", 1);
            int max = s.getInt("max_level", 1);

            if (!Double.isFinite(chance)
                    || chance < 0 || chance > 1
                    || max < 1 || max > 10
                    || s.getInt("cooldown", 0) < 0) {
                throw new IllegalStateException(
                        "Thông số sách không hợp lệ: " + id);
            }

            if (s.getStringList("actions").stream()
                    .anyMatch(a -> a.startsWith("EC150_"))) {
                expansion++;

                if (s.getBoolean("active_skill")) {
                    activeExpansion++;
                }

                if (max > 3) {
                    throw new IllegalStateException(
                            "Cấp EC150 vượt giới hạn: " + id);
                }
            }

            if (s.getBoolean("forbidden", false)
                    != ForbiddenManager.FORBIDDEN_IDS.contains(id)) {
                throw new IllegalStateException(
                        "Cờ Cấm Kỵ không đúng: " + id);
            }
        }

        if (expansion != 24 || activeExpansion != 11) {
            throw new IllegalStateException(
                    "Cần 24 sách EC150, trong đó có 11 kỹ năng.");
        }

        for (var entry : EXPECTED.entrySet()) {
            String tier = entry.getKey();
            String path = "random_tiers." + tier;
            List<String> pool = cfg.getStringList(path + ".pool");

            if (pool.size() != entry.getValue()) {
                throw new IllegalStateException(
                        "Sai số lượng sách bậc " + tier);
            }

            int slot = cfg.getInt(path + ".slot", -1);

            if (slot < 0 || slot >= 27 || !slots.add(slot)) {
                throw new IllegalStateException(
                        "Slot quay sách không hợp lệ: " + tier);
            }

            if (cfg.getInt(path + ".cost_levels", -1) < 0
                    || cfg.getInt(path + ".salvage_levels", -1) < 0) {
                throw new IllegalStateException(
                        "Chi phí không hợp lệ: " + tier);
            }

            for (String id : pool) {
                if (!books.isConfigurationSection(id)
                        || !assigned.add(id)) {
                    throw new IllegalStateException(
                            "ID thiếu hoặc trùng: " + id);
                }

                if (tier.equals("cam_ky")
                        != ForbiddenManager.FORBIDDEN_IDS.contains(id)) {
                    throw new IllegalStateException(
                            "Sai nhóm Cấm Kỵ: " + id);
                }
            }
        }

        if (!assigned.equals(books.getKeys(false))) {
            throw new IllegalStateException(
                    "Có sách chưa được phân loại.");
        }

        Set<String> weighted = new HashSet<>();
        long total = 0;

        for (String line : cfg.getStringList(
                "random_tiers.bi_an.pool")) {
            String[] args = line.split(":");

            if (args.length != 3 || !args[0].equals("TIER")
                    || !EXPECTED.containsKey(args[1])
                    || args[1].equals("cam_ky")
                    || !weighted.add(args[1])) {
                throw new IllegalStateException(
                        "Túi Mù sai cấu hình: " + line);
            }

            int weight = Integer.parseInt(args[2]);

            if (weight <= 0) {
                throw new IllegalStateException(
                        "Trọng số không hợp lệ.");
            }

            total += weight;
        }

        if (weighted.size() != 7 || total > Integer.MAX_VALUE) {
            throw new IllegalStateException(
                    "Túi Mù phải có đủ 7 phẩm chất.");
        }
    }

    static void write(YamlConfiguration cfg, File file)
            throws IOException {
        validate(cfg);

        File backup = new File(file.getParentFile(),
                "enchants-backup-" + System.currentTimeMillis() + ".yml");

        Files.copy(file.toPath(), backup.toPath());
        saveAtomic(cfg, file);
    }
}
package com.example.myapplication.domain.catalog;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.text.Normalizer;

/** User-selected aisle groups for manually managed shopping items. */
public final class ShoppingCategoryCatalog {
    public static final String VEGETABLES = "Rau củ";
    public static final String MEAT_AND_FISH = "Thịt cá";
    public static final String DAIRY_AND_EGGS = "Sữa và trứng";
    public static final String SEASONINGS = "Gia vị";
    public static final String DRY_GOODS = "Đồ khô";
    public static final String FROZEN = "Đông lạnh";
    public static final String OTHER = "Khác";

    public static final List<String> ORDER = Collections.unmodifiableList(Arrays.asList(
            VEGETABLES, MEAT_AND_FISH, DAIRY_AND_EGGS, SEASONINGS, DRY_GOODS, FROZEN, OTHER));

    private ShoppingCategoryCatalog() { }

    public static boolean contains(String category) { return ORDER.contains(category); }

    /** Infers a shopping aisle from catalog names without requiring optional group metadata. */
    public static String inferForIngredient(String canonicalName, List<String> aliases) {
        String category = categoryForName(normalize(canonicalName));
        if (!OTHER.equals(category)) return category;
        if (aliases != null) {
            for (String alias : aliases) {
                category = categoryForName(normalize(alias));
                if (!OTHER.equals(category)) return category;
            }
        }
        return OTHER;
    }

    private static String categoryForName(String name) {
        if (matches(name, "ca chua", "ca rot", "dua leo", "dua chuot", "dau bap", "gia do",
                "xa lach", "rau", "cai", "hanh", "toi", "nam", "khoai", "bi", "ngo", "bap")) {
            return VEGETABLES;
        }
        if (matches(name, "sua", "trung", "pho mai", "phomai", "kem", "bo lat", "bo thuc vat")) {
            return DAIRY_AND_EGGS;
        }
        if (matches(name, "thit", "bo", "ga", "heo", "lon", "tom", "muc", "cua", "hai san")
                || name.equals("ca") || name.startsWith("ca ")) {
            return MEAT_AND_FISH;
        }
        if (matches(name, "nuoc mam", "muoi", "tieu", "duong", "dau an", "bot ngot", "me", "sa",
                "gung", "ot", "gia vi")) {
            return SEASONINGS;
        }
        if (matches(name, "gao", "com", "mi", "bun", "pho", "bot", "dau xanh", "dau den", "hat")) {
            return DRY_GOODS;
        }
        return OTHER;
    }

    private static boolean matches(String value, String... terms) {
        for (String term : terms) {
            if (value.equals(term) || value.startsWith(term + " ") || value.contains(" " + term + " ")) return true;
        }
        return false;
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd').replaceAll("\\s+", " ");
    }
}

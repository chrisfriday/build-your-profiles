package com.chrisfriday.driverprofiles.profiles;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The languages the car's own System > System > Language page can show, by the word a profile keeps (Android's name for the locale, as the car writes it:
 * "th", "en_AU"), each with the number the car is told beside the Android change. Which of them a car offers is the car's to say ({@link #offered}).
 * Pure Java.
 */
public final class CarLanguages {
    private CarLanguages() {}

    /** In the order the driver reads them: by their English names. */
    private static final Map<String, Integer> NUMBERS = new LinkedHashMap<>();
    static {
        Object[] t = {"ar", 14, "bg", 40, "ca", 34, "zh_CN", 1, "zh_HK", 2, "hr", 35, "cs", 27, "da", 20, "nl", 15, "en_AU", 33, "en_US", 3, "fi", 19, "fr", 10, "fr_CA", 32,
                "de", 11, "el", 37, "iw", 21, "hi", 13, "hu", 25, "in", 30, "it", 12, "ja", 8, "kk", 39, "ko", 9, "ms_MY", 31, "nb", 18, "pl", 28, "pt_BR", 7, "pt_PT", 6,
                "ro", 36, "ru", 22, "sk", 26, "es", 4, "es_LA", 5, "sv", 17, "th", 16, "tr", 24, "uk", 38, "uz_UZ", 23, "vi", 29};
        for (int i = 0; i < t.length; i += 2) NUMBERS.put((String) t[i], (Integer) t[i + 1]);
    }

    static String[] codes() { return NUMBERS.keySet().toArray(new String[0]); }

    /** The car's number for a language, or -1 for one it has no number for. */
    public static int number(Object code) {
        Integer n = code instanceof String ? NUMBERS.get(code) : null;
        return n == null ? -1 : n;
    }

    /** The language behind the car's number, or null. */
    static String code(int number) {
        for (Map.Entry<String, Integer> e : NUMBERS.entrySet()) if (e.getValue() == number) return e.getKey();
        return null;
    }

    /** What Android says is in use ({@code Locale.toString()}), as the word a profile keeps: "zh_CN_#Hans" is "zh_CN". Null for a language the car's page does not have. */
    public static String ofLocale(String locale) {
        if (locale == null) return null;
        int extra = locale.indexOf("_#");
        String c = extra < 0 ? locale : locale.substring(0, extra);
        return NUMBERS.containsKey(c) ? c : null;
    }

    /** For {@code Locale.forLanguageTag}. */
    public static String tag(String code) { return code.replace('_', '-'); }

    /** The car's own list of what it offers (its system setting LANGUAGE_SUPPORT_ARR, "zh_CN,en_US,th"), in the order the driver reads them. Empty when the car gives none. */
    public static List<String> offered(String list) {
        Set<String> has = new LinkedHashSet<>();
        if (list != null) for (String c : list.split(",")) has.add(c.trim());
        List<String> out = new ArrayList<>();
        for (String c : NUMBERS.keySet()) if (has.contains(c)) out.add(c);
        return out;
    }

    /** The car's page gives these the Chinese keyboard, when it is there, and every other language the standard one. */
    public static boolean asianKeyboard(String code) { return Arrays.asList("ja", "ko", "zh_CN", "zh_HK").contains(code); }

    /** The one language Check settings changes to and back from: trying all of them would take the owner through menus they cannot read. */
    static List<Object> toTry(Object was, List<String> offered) {
        List<Object> out = new ArrayList<>();
        for (String c : new String[]{"th", "de", "en_US"}) if (out.isEmpty() && !c.equals(was) && (offered == null || offered.contains(c))) out.add(c);
        if (out.isEmpty() && offered != null) for (String c : offered) if (out.isEmpty() && !c.equals(was)) out.add(c);
        return out;
    }
}

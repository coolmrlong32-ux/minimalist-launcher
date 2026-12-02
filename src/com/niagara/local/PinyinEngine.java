package com.niagara.local;

import android.icu.text.Transliterator;
import android.os.Build;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 100% 纯本地离线拼音与检索索引引擎 (v3.2.0)：
 * - 语境词组多音字表（精准保留每个汉字首字母：招商银行→zsyh、网易云音乐→wyyyy、重庆→cq、滴滴出行→ddcx）；
 * - 线程安全单字拼音缓存 + 扩展 CJK 区间 (0x4E00-0x9FFF)；
 * - 输出 {fullPinyin, initials, t9Initials, t9Full}，全面支持中文首字母/全拼与英文 T9 前缀搜索；
 * - 零 Android TextUtils 依赖，支持纯 JVM 单元测试。
 */
final class PinyinEngine {
    private static Transliterator hanToLatin;
    private static boolean initTried = false;

    // 线程安全单字拼音缓存（加速冷启动与高亮匹配）
    private static final ConcurrentHashMap<Character, String> CHAR_CACHE = new ConcurrentHashMap<>();

    // 语境词组多音字表（在字符循环中按词组逐音节切分，绝不吞掉第二字首字母）
    private static final Map<String, String[]> PHRASE_POLYPHONES = new LinkedHashMap<>();
    static {
        PHRASE_POLYPHONES.put("银行", new String[]{"yin", "hang"});
        PHRASE_POLYPHONES.put("音乐", new String[]{"yin", "yue"});
        PHRASE_POLYPHONES.put("乐队", new String[]{"yue", "dui"});
        PHRASE_POLYPHONES.put("乐器", new String[]{"yue", "qi"});
        PHRASE_POLYPHONES.put("重庆", new String[]{"chong", "qing"});
        PHRASE_POLYPHONES.put("出行", new String[]{"chu", "xing"});
        PHRASE_POLYPHONES.put("步行", new String[]{"bu", "xing"});
        PHRASE_POLYPHONES.put("骑行", new String[]{"qi", "xing"});
        PHRASE_POLYPHONES.put("旅行", new String[]{"lv", "xing"});
        PHRASE_POLYPHONES.put("飞行", new String[]{"fei", "xing"});
        PHRASE_POLYPHONES.put("欢乐", new String[]{"huan", "le"});
        PHRASE_POLYPHONES.put("快乐", new String[]{"kuai", "le"});
        PHRASE_POLYPHONES.put("可乐", new String[]{"ke", "le"});
        PHRASE_POLYPHONES.put("乐视", new String[]{"le", "shi"});
        PHRASE_POLYPHONES.put("体重", new String[]{"ti", "zhong"});
        PHRASE_POLYPHONES.put("重要", new String[]{"zhong", "yao"});
        PHRASE_POLYPHONES.put("成长", new String[]{"cheng", "zhang"});
        PHRASE_POLYPHONES.put("会计", new String[]{"kuai", "ji"});
        PHRASE_POLYPHONES.put("调音", new String[]{"tiao", "yin"});
    }

    // 常用高频汉字读音表（无语境冲突的默认读音）
    private static final Map<Character, String> COMMON_CHARS = new HashMap<>();
    static {
        COMMON_CHARS.put('行', "xing");
        COMMON_CHARS.put('重', "zhong");
        COMMON_CHARS.put('乐', "le");
        COMMON_CHARS.put('淘', "tao");
        COMMON_CHARS.put('微', "wei");
        COMMON_CHARS.put('信', "xin");
        COMMON_CHARS.put('支', "zhi");
        COMMON_CHARS.put('付', "fu");
        COMMON_CHARS.put('宝', "bao");
        COMMON_CHARS.put('抖', "dou");
        COMMON_CHARS.put('音', "yin");
        COMMON_CHARS.put('快', "kuai");
        COMMON_CHARS.put('手', "shou");
        COMMON_CHARS.put('美', "mei");
        COMMON_CHARS.put('团', "tuan");
        COMMON_CHARS.put('京', "jing");
        COMMON_CHARS.put('东', "dong");
        COMMON_CHARS.put('拼', "pin");
        COMMON_CHARS.put('多', "duo");
        COMMON_CHARS.put('网', "wang");
        COMMON_CHARS.put('易', "yi");
        COMMON_CHARS.put('云', "yun");
        COMMON_CHARS.put('高', "gao");
        COMMON_CHARS.put('德', "de");
        COMMON_CHARS.put('地', "di");
        COMMON_CHARS.put('图', "tu");
        COMMON_CHARS.put('哔', "bi");
        COMMON_CHARS.put('哩', "li");
        COMMON_CHARS.put('小', "xiao");
        COMMON_CHARS.put('红', "hong");
        COMMON_CHARS.put('书', "shu");
        COMMON_CHARS.put('知', "zhi");
        COMMON_CHARS.put('乎', "hu");
        COMMON_CHARS.put('设', "she");
        COMMON_CHARS.put('置', "zhi");
        COMMON_CHARS.put('相', "xiang");
        COMMON_CHARS.put('机', "ji");
        COMMON_CHARS.put('册', "ce");
        COMMON_CHARS.put('日', "ri");
        COMMON_CHARS.put('历', "li");
        COMMON_CHARS.put('时', "shi");
        COMMON_CHARS.put('钟', "zhong");
        COMMON_CHARS.put('计', "ji");
        COMMON_CHARS.put('算', "suan");
        COMMON_CHARS.put('器', "qi");
        COMMON_CHARS.put('文', "wen");
        COMMON_CHARS.put('件', "jian");
        COMMON_CHARS.put('管', "guan");
        COMMON_CHARS.put('理', "li");
        COMMON_CHARS.put('电', "dian");
        COMMON_CHARS.put('话', "hua");
        COMMON_CHARS.put('短', "duan");
        COMMON_CHARS.put('浏', "liu");
        COMMON_CHARS.put('览', "lan");
        COMMON_CHARS.put('滴', "di");
        COMMON_CHARS.put('出', "chu");
        COMMON_CHARS.put('招', "zhao");
        COMMON_CHARS.put('商', "shang");
        COMMON_CHARS.put('中', "zhong");
        COMMON_CHARS.put('国', "guo");
        COMMON_CHARS.put('工', "gong");
        COMMON_CHARS.put('建', "jian");
        COMMON_CHARS.put('农', "nong");
        COMMON_CHARS.put('扫', "sao");
        COMMON_CHARS.put('一', "yi");
        COMMON_CHARS.put('斗', "dou");
        COMMON_CHARS.put('主', "zhu");
    }

    private static synchronized Transliterator getTransliterator() {
        if (!initTried) {
            initTried = true;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    hanToLatin = Transliterator.getInstance("Han-Latin; NFD; [[:Nonspacing Mark:]] Remove; Lower");
                }
            } catch (Throwable ignored) {}
        }
        return hanToLatin;
    }

    /** 将单个汉字转为无声调小写拼音；非汉字返回 null。 */
    static String charToPinyin(char ch) {
        if (ch < 0x4E00 || ch > 0x9FFF) return null;
        String cached = CHAR_CACHE.get(ch);
        if (cached != null) return cached.isEmpty() ? null : cached;

        String fixed = COMMON_CHARS.get(ch);
        if (fixed != null) {
            CHAR_CACHE.put(ch, fixed);
            return fixed;
        }
        String resolved = null;
        Transliterator tr = getTransliterator();
        if (tr != null) {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    String res = tr.transliterate(String.valueOf(ch)).trim().toLowerCase(Locale.ROOT);
                    StringBuilder clean = new StringBuilder();
                    for (int i = 0; i < res.length(); i++) {
                        char c = res.charAt(i);
                        if (c >= 'a' && c <= 'z') clean.append(c);
                    }
                    if (clean.length() > 0) resolved = clean.toString();
                }
            } catch (Throwable ignored) {}
        }
        if (resolved == null) {
            resolved = gb2312Fallback(ch);
        }
        CHAR_CACHE.put(ch, resolved == null ? "" : resolved);
        return resolved;
    }

    /** GB2312 常见一级汉字音序兜底。 */
    private static String gb2312Fallback(char ch) {
        try {
            byte[] bytes = String.valueOf(ch).getBytes("GBK");
            if (bytes.length < 2) return null;
            int secPosValue = (bytes[0] & 0xFF) - 160;
            int posValue = (bytes[1] & 0xFF) - 160;
            int code = secPosValue * 100 + posValue;
            int[] secPosValueList = {
                1601, 1637, 1833, 2078, 2274, 2302, 2433, 2594, 2787,
                3106, 3212, 3472, 3635, 3722, 3730, 3858, 4027, 4086,
                4390, 4558, 4684, 4925, 5249, 5600
            };
            String[] firstLetter = {
                "a", "b", "c", "d", "e", "f", "g", "h", "j",
                "k", "l", "m", "n", "o", "p", "q", "r", "s",
                "t", "w", "x", "y", "z"
            };
            for (int i = 0; i < 23; i++) {
                if (code >= secPosValueList[i] && code < secPosValueList[i + 1]) {
                    return firstLetter[i];
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * 生成检索键数组：{fullPinyin, initials, t9Initials, t9Full}
     */
    static String[] buildSearchKeys(String label) {
        if (label == null || label.isEmpty()) return new String[]{"", "", "", ""};

        StringBuilder full = new StringBuilder();
        StringBuilder ini = new StringBuilder();
        boolean wordStart = true;

        int len = label.length();
        for (int i = 0; i < len; i++) {
            // 优先匹配 2 字多音词组，按字保留首字母与完整音节
            if (i + 2 <= len) {
                String pair = label.substring(i, i + 2);
                String[] syllables = PHRASE_POLYPHONES.get(pair);
                if (syllables != null) {
                    for (String syl : syllables) {
                        full.append(syl);
                        if (!syl.isEmpty()) ini.append(syl.charAt(0));
                    }
                    wordStart = true;
                    i++;
                    continue;
                }
            }
            char ch = label.charAt(i);
            String py = charToPinyin(ch);
            if (py != null && !py.isEmpty()) {
                full.append(py);
                ini.append(py.charAt(0));
                wordStart = true;
            } else if (Character.isLetterOrDigit(ch)) {
                char lower = Character.toLowerCase(ch);
                full.append(lower);
                if (wordStart || Character.isUpperCase(ch)) {
                    ini.append(lower);
                }
                wordStart = false;
            } else {
                wordStart = true;
            }
        }
        String fullStr = full.toString();
        String iniStr = ini.toString();
        return new String[]{fullStr, iniStr, toT9(iniStr), toT9(fullStr)};
    }

    /** 获取应用分组首字母 ('A'-'Z' 或 '#')。 */
    static char groupLetter(String label) {
        if (label == null || label.isEmpty()) return '#';
        String trimmed = label.trim();
        if (trimmed.isEmpty()) return '#';
        if (trimmed.length() >= 2) {
            String[] syllables = PHRASE_POLYPHONES.get(trimmed.substring(0, 2));
            if (syllables != null && syllables.length > 0 && !syllables[0].isEmpty()) {
                char c = Character.toUpperCase(syllables[0].charAt(0));
                if (c >= 'A' && c <= 'Z') return c;
            }
        }
        char ch = trimmed.charAt(0);
        String py = charToPinyin(ch);
        if (py != null && !py.isEmpty()) {
            char c = Character.toUpperCase(py.charAt(0));
            if (c >= 'A' && c <= 'Z') return c;
        }
        char up = Character.toUpperCase(ch);
        if (up >= 'A' && up <= 'Z') return up;
        return '#';
    }

    static String toT9(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toLowerCase(s.charAt(i));
            switch (c) {
                case 'a': case 'b': case 'c': sb.append('2'); break;
                case 'd': case 'e': case 'f': sb.append('3'); break;
                case 'g': case 'h': case 'i': sb.append('4'); break;
                case 'j': case 'k': case 'l': sb.append('5'); break;
                case 'm': case 'n': case 'o': sb.append('6'); break;
                case 'p': case 'q': case 'r': case 's': sb.append('7'); break;
                case 't': case 'u': case 'v': sb.append('8'); break;
                case 'w': case 'x': case 'y': case 'z': sb.append('9'); break;
                default:
                    if (Character.isDigit(c)) sb.append(c);
                    break;
            }
        }
        return sb.toString();
    }
}

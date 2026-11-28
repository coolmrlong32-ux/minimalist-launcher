package com.niagara.local;

import android.icu.text.Transliterator;
import android.os.Build;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 100% 纯本地离线拼音与检索索引引擎 (v2.9.2)：
 * - 修正词组替换破坏首字母边界的 Bug，支持词组优先音序 + 多音字多读音展开；
 * - 利用 Android 原生 ICU Transliterator (Han-Latin; Latin-ASCII) 结合高频汉字/多音字修正表；
 * - 同时生成：全拼 (full)、首字母 (initials)、T9 数字序列 (t9)、多音备选与分组首字母 (A-Z/#)，
 *   并提供有序子序列模糊匹配 (isSubsequenceMatch)。
 */
final class PinyinEngine {
    private static Transliterator hanToLatin;
    private static boolean initTried = false;

    private static final int MAX_VARIANTS = 6;

    // 单字首选拼音 + 常用应用汉字直查表（兼顾低版本设备与纯 JVM 单元测试）
    private static final Map<Character, String> PRIMARY_PINYIN = new HashMap<>();
    // 多音字全部常见读音（首项为默认主读音）
    private static final Map<Character, String[]> MULTI_POLYPHONE = new HashMap<>();
    // 词组优先读音覆盖（按词长度匹配，精确生成逐字拼音序列，不破坏字边界）
    private static final Map<String, String[]> PHRASE_PINYIN = new HashMap<>();

    static {
        // 多音字表
        MULTI_POLYPHONE.put('行', new String[]{"xing", "hang"});
        MULTI_POLYPHONE.put('重', new String[]{"chong", "zhong"});
        MULTI_POLYPHONE.put('乐', new String[]{"yue", "le"});
        MULTI_POLYPHONE.put('长', new String[]{"chang", "zhang"});
        MULTI_POLYPHONE.put('调', new String[]{"tiao", "diao"});
        MULTI_POLYPHONE.put('藏', new String[]{"cang", "zang"});
        MULTI_POLYPHONE.put('朝', new String[]{"zhao", "chao"});
        MULTI_POLYPHONE.put('弹', new String[]{"dan", "tan"});
        MULTI_POLYPHONE.put('传', new String[]{"chuan", "zhuan"});
        MULTI_POLYPHONE.put('数', new String[]{"shu", "shuo"});
        MULTI_POLYPHONE.put('省', new String[]{"sheng", "xing"});
        MULTI_POLYPHONE.put('和', new String[]{"he", "huo", "hu"});
        MULTI_POLYPHONE.put('便', new String[]{"bian", "pian"});
        MULTI_POLYPHONE.put('觉', new String[]{"jue", "jiao"});
        MULTI_POLYPHONE.put('解', new String[]{"jie", "xie"});
        MULTI_POLYPHONE.put('厦', new String[]{"sha", "xia"});
        MULTI_POLYPHONE.put('都', new String[]{"du", "dou"});
        MULTI_POLYPHONE.put('秘', new String[]{"mi", "bi"});
        MULTI_POLYPHONE.put('单', new String[]{"dan", "shan"});
        MULTI_POLYPHONE.put('校', new String[]{"xiao", "jiao"});
        MULTI_POLYPHONE.put('卡', new String[]{"ka", "qia"});
        MULTI_POLYPHONE.put('车', new String[]{"che", "ju"});
        MULTI_POLYPHONE.put('给', new String[]{"gei", "ji"});
        MULTI_POLYPHONE.put('率', new String[]{"lv", "shuai"});
        MULTI_POLYPHONE.put('绿', new String[]{"lv", "lu"});
        MULTI_POLYPHONE.put('度', new String[]{"du", "duo"});
        MULTI_POLYPHONE.put('差', new String[]{"cha", "chai"});
        MULTI_POLYPHONE.put('参', new String[]{"can", "shen"});
        MULTI_POLYPHONE.put('奇', new String[]{"qi", "ji"});
        MULTI_POLYPHONE.put('地', new String[]{"di", "de"});
        MULTI_POLYPHONE.put('得', new String[]{"de", "dei"});
        MULTI_POLYPHONE.put('还', new String[]{"huan", "hai"});
        MULTI_POLYPHONE.put('查', new String[]{"cha", "zha"});
        MULTI_POLYPHONE.put('区', new String[]{"qu", "ou"});
        MULTI_POLYPHONE.put('宿', new String[]{"su", "xiu"});
        MULTI_POLYPHONE.put('圈', new String[]{"quan", "juan"});
        MULTI_POLYPHONE.put('系', new String[]{"xi", "ji"});
        MULTI_POLYPHONE.put('盛', new String[]{"sheng", "cheng"});
        MULTI_POLYPHONE.put('降', new String[]{"jiang", "xiang"});
        MULTI_POLYPHONE.put('说', new String[]{"shuo", "shui"});
        MULTI_POLYPHONE.put('读', new String[]{"du", "dou"});
        MULTI_POLYPHONE.put('会', new String[]{"hui", "kuai"});
        MULTI_POLYPHONE.put('露', new String[]{"lu", "lou"});

        // 词组优先覆盖（保证首字母与全拼均逐字对齐）
        PHRASE_PINYIN.put("银行", new String[]{"yin", "hang"});
        PHRASE_PINYIN.put("招商", new String[]{"zhao", "shang"});
        PHRASE_PINYIN.put("出行", new String[]{"chu", "xing"});
        PHRASE_PINYIN.put("旅行", new String[]{"lv", "xing"});
        PHRASE_PINYIN.put("步行", new String[]{"bu", "xing"});
        PHRASE_PINYIN.put("骑行", new String[]{"qi", "xing"});
        PHRASE_PINYIN.put("同行", new String[]{"tong", "xing"});
        PHRASE_PINYIN.put("运行", new String[]{"yun", "xing"});
        PHRASE_PINYIN.put("飞行", new String[]{"fei", "xing"});
        PHRASE_PINYIN.put("航行", new String[]{"hang", "xing"});
        PHRASE_PINYIN.put("随行", new String[]{"sui", "xing"});
        PHRASE_PINYIN.put("畅行", new String[]{"chang", "xing"});
        PHRASE_PINYIN.put("音乐", new String[]{"yin", "yue"});
        PHRASE_PINYIN.put("快乐", new String[]{"kuai", "le"});
        PHRASE_PINYIN.put("欢乐", new String[]{"huan", "le"});
        PHRASE_PINYIN.put("乐高", new String[]{"le", "gao"});
        PHRASE_PINYIN.put("可乐", new String[]{"ke", "le"});
        PHRASE_PINYIN.put("乐园", new String[]{"le", "yuan"});
        PHRASE_PINYIN.put("乐趣", new String[]{"le", "qu"});
        PHRASE_PINYIN.put("重庆", new String[]{"chong", "qing"});
        PHRASE_PINYIN.put("重要", new String[]{"zhong", "yao"});
        PHRASE_PINYIN.put("重量", new String[]{"zhong", "liang"});
        PHRASE_PINYIN.put("重点", new String[]{"zhong", "dian"});
        PHRASE_PINYIN.put("重力", new String[]{"zhong", "li"});
        PHRASE_PINYIN.put("反重力", new String[]{"fan", "zhong", "li"});

        // 高频应用名称汉字表
        PRIMARY_PINYIN.put('行', "hang");
        PRIMARY_PINYIN.put('重', "chong");
        PRIMARY_PINYIN.put('乐', "yue");
        PRIMARY_PINYIN.put('淘', "tao");
        PRIMARY_PINYIN.put('微', "wei");
        PRIMARY_PINYIN.put('信', "xin");
        PRIMARY_PINYIN.put('支', "zhi");
        PRIMARY_PINYIN.put('付', "fu");
        PRIMARY_PINYIN.put('宝', "bao");
        PRIMARY_PINYIN.put('抖', "dou");
        PRIMARY_PINYIN.put('音', "yin");
        PRIMARY_PINYIN.put('快', "kuai");
        PRIMARY_PINYIN.put('手', "shou");
        PRIMARY_PINYIN.put('美', "mei");
        PRIMARY_PINYIN.put('团', "tuan");
        PRIMARY_PINYIN.put('京', "jing");
        PRIMARY_PINYIN.put('东', "dong");
        PRIMARY_PINYIN.put('拼', "pin");
        PRIMARY_PINYIN.put('多', "duo");
        PRIMARY_PINYIN.put('网', "wang");
        PRIMARY_PINYIN.put('易', "yi");
        PRIMARY_PINYIN.put('云', "yun");
        PRIMARY_PINYIN.put('高', "gao");
        PRIMARY_PINYIN.put('德', "de");
        PRIMARY_PINYIN.put('地', "di");
        PRIMARY_PINYIN.put('图', "tu");
        PRIMARY_PINYIN.put('哔', "bi");
        PRIMARY_PINYIN.put('哩', "li");
        PRIMARY_PINYIN.put('小', "xiao");
        PRIMARY_PINYIN.put('红', "hong");
        PRIMARY_PINYIN.put('书', "shu");
        PRIMARY_PINYIN.put('知', "zhi");
        PRIMARY_PINYIN.put('乎', "hu");
        PRIMARY_PINYIN.put('设', "she");
        PRIMARY_PINYIN.put('置', "zhi");
        PRIMARY_PINYIN.put('相', "xiang");
        PRIMARY_PINYIN.put('机', "ji");
        PRIMARY_PINYIN.put('册', "ce");
        PRIMARY_PINYIN.put('日', "ri");
        PRIMARY_PINYIN.put('历', "li");
        PRIMARY_PINYIN.put('时', "shi");
        PRIMARY_PINYIN.put('钟', "zhong");
        PRIMARY_PINYIN.put('计', "ji");
        PRIMARY_PINYIN.put('算', "suan");
        PRIMARY_PINYIN.put('器', "qi");
        PRIMARY_PINYIN.put('文', "wen");
        PRIMARY_PINYIN.put('件', "jian");
        PRIMARY_PINYIN.put('管', "guan");
        PRIMARY_PINYIN.put('理', "li");
        PRIMARY_PINYIN.put('电', "dian");
        PRIMARY_PINYIN.put('话', "hua");
        PRIMARY_PINYIN.put('短', "duan");
        PRIMARY_PINYIN.put('浏', "liu");
        PRIMARY_PINYIN.put('览', "lan");
        PRIMARY_PINYIN.put('招', "zhao");
        PRIMARY_PINYIN.put('商', "shang");
        PRIMARY_PINYIN.put('银', "yin");
        PRIMARY_PINYIN.put('出', "chu");
        PRIMARY_PINYIN.put('庆', "qing");
        PRIMARY_PINYIN.put('反', "fan");
        PRIMARY_PINYIN.put('力', "li");
        PRIMARY_PINYIN.put('飞', "fei");
        PRIMARY_PINYIN.put('猪', "zhu");
        PRIMARY_PINYIN.put('饿', "e");
        PRIMARY_PINYIN.put('了', "le");
        PRIMARY_PINYIN.put('么', "me");
        PRIMARY_PINYIN.put('滴', "di");
        PRIMARY_PINYIN.put('携', "xie");
        PRIMARY_PINYIN.put('程', "cheng");
        PRIMARY_PINYIN.put('百', "bai");
        PRIMARY_PINYIN.put('度', "du");
        PRIMARY_PINYIN.put('腾', "teng");
        PRIMARY_PINYIN.put('讯', "xun");
        PRIMARY_PINYIN.put('视', "shi");
        PRIMARY_PINYIN.put('频', "pin");
        PRIMARY_PINYIN.put('爱', "ai");
        PRIMARY_PINYIN.put('奇', "qi");
        PRIMARY_PINYIN.put('艺', "yi");
        PRIMARY_PINYIN.put('优', "you");
        PRIMARY_PINYIN.put('酷', "ku");
        PRIMARY_PINYIN.put('豆', "dou");
        PRIMARY_PINYIN.put('瓣', "ban");
        PRIMARY_PINYIN.put('博', "bo");
        PRIMARY_PINYIN.put('头', "tou");
        PRIMARY_PINYIN.put('条', "tiao");
        PRIMARY_PINYIN.put('夸', "kua");
        PRIMARY_PINYIN.put('克', "ke");
        PRIMARY_PINYIN.put('闲', "xian");
        PRIMARY_PINYIN.put('鱼', "yu");
        PRIMARY_PINYIN.put('钉', "ding");
        PRIMARY_PINYIN.put('建', "jian");
        PRIMARY_PINYIN.put('工', "gong");
        PRIMARY_PINYIN.put('农', "nong");
        PRIMARY_PINYIN.put('中', "zhong");
        PRIMARY_PINYIN.put('国', "guo");
        PRIMARY_PINYIN.put('交', "jiao");
        PRIMARY_PINYIN.put('通', "tong");
        PRIMARY_PINYIN.put('平', "ping");
        PRIMARY_PINYIN.put('安', "an");
        PRIMARY_PINYIN.put('邮', "you");
        PRIMARY_PINYIN.put('政', "zheng");
        PRIMARY_PINYIN.put('盒', "he");
        PRIMARY_PINYIN.put('马', "ma");
        PRIMARY_PINYIN.put('顺', "shun");
        PRIMARY_PINYIN.put('丰', "feng");
        PRIMARY_PINYIN.put('菜', "cai");
        PRIMARY_PINYIN.put('鸟', "niao");
        PRIMARY_PINYIN.put('铁', "tie");
        PRIMARY_PINYIN.put('路', "lu");
        PRIMARY_PINYIN.put('天', "tian");
        PRIMARY_PINYIN.put('气', "qi");
        PRIMARY_PINYIN.put('录', "lu");
        PRIMARY_PINYIN.put('便', "bian");
        PRIMARY_PINYIN.put('签', "qian");
        PRIMARY_PINYIN.put('备', "bei");
        PRIMARY_PINYIN.put('忘', "wang");
        PRIMARY_PINYIN.put('布', "bu");
        PRIMARY_PINYIN.put('助', "zhu");
        PRIMARY_PINYIN.put('流', "liu");
        PRIMARY_PINYIN.put('光', "guang");
        PRIMARY_PINYIN.put('桌', "zhuo");
        PRIMARY_PINYIN.put('面', "mian");
        PRIMARY_PINYIN.put('剪', "jian");
        PRIMARY_PINYIN.put('映', "ying");
        PRIMARY_PINYIN.put('汽', "qi");
        PRIMARY_PINYIN.put('水', "shui");
        PRIMARY_PINYIN.put('喜', "xi");
        PRIMARY_PINYIN.put('拉', "la");
        PRIMARY_PINYIN.put('雅', "ya");
        PRIMARY_PINYIN.put('狗', "gou");
        PRIMARY_PINYIN.put('旅', "lv");
    }

    private static boolean isEmpty(String s) {
        return s == null || s.isEmpty();
    }

    private static int safeSdkInt() {
        try {
            return Build.VERSION.SDK_INT;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static synchronized Transliterator getTransliterator() {
        if (!initTried) {
            initTried = true;
            if (safeSdkInt() >= 29) {
                try {
                    hanToLatin = Transliterator.getInstance("Han-Latin; NFD; [[:Nonspacing Mark:]] Remove; Lower");
                } catch (Throwable ignored) {}
            }
        }
        return hanToLatin;
    }

    /** 将单个汉字转为无声调小写拼音；非汉字返回 null。 */
    static String charToPinyin(char ch) {
        if (ch < 0x4E00 || ch > 0x9FA5) return null;
        String fixed = PRIMARY_PINYIN.get(ch);
        if (fixed != null) return fixed;
        String[] multi = MULTI_POLYPHONE.get(ch);
        if (multi != null && multi.length > 0) return multi[0];
        Transliterator tr = getTransliterator();
        if (tr != null && safeSdkInt() >= 29) {
            try {
                String res = tr.transliterate(String.valueOf(ch)).trim().toLowerCase(Locale.ROOT);
                StringBuilder clean = new StringBuilder();
                for (int i = 0; i < res.length(); i++) {
                    char c = res.charAt(i);
                    if (c >= 'a' && c <= 'z') clean.append(c);
                }
                if (clean.length() > 0) return clean.toString();
            } catch (Throwable ignored) {}
        }
        return gb2312Fallback(ch);
    }

    /** 返回单个汉字的全部候选拼音（首项为主读音），非汉字返回 null。 */
    static String[] charToPinyins(char ch) {
        if (ch < 0x4E00 || ch > 0x9FA5) return null;
        String[] multi = MULTI_POLYPHONE.get(ch);
        if (multi != null && multi.length > 0) {
            return multi;
        }
        String single = charToPinyin(ch);
        return single != null ? new String[]{single} : null;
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
     * 生成检索键数组（兼容旧 3 元组接口）：{fullPinyin, initials, t9Digits}
     */
    static String[] buildSearchKeys(String label) {
        String[] exp = buildExpandedSearchKeys(label);
        return new String[]{exp[0], exp[1], exp[2]};
    }

    /**
     * 生成扩展检索键数组：{primaryFull, primaryIni, t9Digits, altFullsPipeJoined, altInisPipeJoined}
     * 精确保留汉字边界（如“招商银行” -> zsyh / zhaoshangyinhang），并支持多音字变体（如“网易云音乐” -> wyyy + wyyl）。
     */
    static String[] buildExpandedSearchKeys(String label) {
        if (isEmpty(label)) return new String[]{"", "", "", "", ""};

        List<String[]> tokenChoices = new ArrayList<>();
        List<Boolean> tokenIsHan = new ArrayList<>();

        int n = label.length();
        boolean wordStart = true;
        int i = 0;
        while (i < n) {
            // 优先检查 3 字 / 2 字词组覆盖
            String matchedPhrase = null;
            if (i + 3 <= n) {
                String p3 = label.substring(i, i + 3);
                if (PHRASE_PINYIN.containsKey(p3)) matchedPhrase = p3;
            }
            if (matchedPhrase == null && i + 2 <= n) {
                String p2 = label.substring(i, i + 2);
                if (PHRASE_PINYIN.containsKey(p2)) matchedPhrase = p2;
            }
            if (matchedPhrase != null) {
                String[] phrasePys = PHRASE_PINYIN.get(matchedPhrase);
                for (int k = 0; k < matchedPhrase.length(); k++) {
                    char ch = matchedPhrase.charAt(k);
                    String primary = phrasePys[k];
                    String[] multi = MULTI_POLYPHONE.get(ch);
                    if (multi != null && multi.length > 1) {
                        List<String> ordered = new ArrayList<>(multi.length + 1);
                        ordered.add(primary);
                        for (String m : multi) {
                            if (!m.equals(primary)) ordered.add(m);
                        }
                        tokenChoices.add(ordered.toArray(new String[0]));
                    } else {
                        tokenChoices.add(new String[]{primary});
                    }
                    tokenIsHan.add(Boolean.TRUE);
                }
                wordStart = true;
                i += matchedPhrase.length();
                continue;
            }

            char ch = label.charAt(i);
            String[] pys = charToPinyins(ch);
            if (pys != null && pys.length > 0) {
                tokenChoices.add(pys);
                tokenIsHan.add(Boolean.TRUE);
                wordStart = true;
            } else if (Character.isLetterOrDigit(ch)) {
                char lower = Character.toLowerCase(ch);
                String s = String.valueOf(lower);
                tokenChoices.add(new String[]{s});
                tokenIsHan.add(wordStart || Character.isUpperCase(ch));
                wordStart = false;
            } else {
                wordStart = true;
            }
            i++;
        }

        List<StringBuilder> fullVars = new ArrayList<>();
        List<StringBuilder> iniVars = new ArrayList<>();
        fullVars.add(new StringBuilder());
        iniVars.add(new StringBuilder());

        for (int t = 0; t < tokenChoices.size(); t++) {
            String[] opts = tokenChoices.get(t);
            boolean addIni = tokenIsHan.get(t);
            if (opts.length == 1 || fullVars.size() >= MAX_VARIANTS) {
                String py = opts[0];
                for (int v = 0; v < fullVars.size(); v++) {
                    fullVars.get(v).append(py);
                    if (addIni && !py.isEmpty()) iniVars.get(v).append(py.charAt(0));
                }
            } else {
                int curCount = fullVars.size();
                List<StringBuilder> nextFull = new ArrayList<>(MAX_VARIANTS);
                List<StringBuilder> nextIni = new ArrayList<>(MAX_VARIANTS);
                for (int o = 0; o < opts.length; o++) {
                    String py = opts[o];
                    for (int v = 0; v < curCount; v++) {
                        if (nextFull.size() >= MAX_VARIANTS) break;
                        StringBuilder fb = new StringBuilder(fullVars.get(v)).append(py);
                        StringBuilder ib = new StringBuilder(iniVars.get(v));
                        if (addIni && !py.isEmpty()) ib.append(py.charAt(0));
                        nextFull.add(fb);
                        nextIni.add(ib);
                    }
                    if (nextFull.size() >= MAX_VARIANTS) break;
                }
                fullVars = nextFull;
                iniVars = nextIni;
            }
        }

        String primaryFull = fullVars.get(0).toString();
        String primaryIni = iniVars.get(0).toString();
        String t9 = toT9(primaryIni);

        Set<String> altFullSet = new LinkedHashSet<>();
        Set<String> altIniSet = new LinkedHashSet<>();
        for (int v = 1; v < fullVars.size(); v++) {
            String f = fullVars.get(v).toString();
            String in = iniVars.get(v).toString();
            if (!f.equals(primaryFull)) altFullSet.add(f);
            if (!in.equals(primaryIni)) altIniSet.add(in);
        }

        return new String[]{
            primaryFull,
            primaryIni,
            t9,
            joinPipe(altFullSet),
            joinPipe(altIniSet)
        };
    }

    private static String joinPipe(Set<String> set) {
        if (set == null || set.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (sb.length() > 0) sb.append('|');
            sb.append(s);
        }
        return sb.toString();
    }

    /** 有序子序列模糊匹配：query 字符依次在 text 中出现（不要求连续）。 */
    static boolean isSubsequenceMatch(String text, String query) {
        if (isEmpty(text) || isEmpty(query)) return false;
        int ti = 0, qi = 0;
        int tn = text.length(), qn = query.length();
        if (qn > tn) return false;
        while (ti < tn && qi < qn) {
            if (text.charAt(ti) == query.charAt(qi)) {
                qi++;
            }
            ti++;
        }
        return qi == qn;
    }

    /** 获取应用分组首字母 ('A'-'Z' 或 '#')。 */
    static char groupLetter(String label) {
        if (isEmpty(label)) return '#';
        String trimmed = label.trim();
        if (trimmed.isEmpty()) return '#';
        if (trimmed.length() >= 2) {
            String p2 = trimmed.substring(0, 2);
            String[] phrase = PHRASE_PINYIN.get(p2);
            if (phrase != null && phrase.length > 0 && !phrase[0].isEmpty()) {
                char c = Character.toUpperCase(phrase[0].charAt(0));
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
        if (isEmpty(s)) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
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

package com.niagara.local;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 纯 JVM 零 Android 依赖的极速搜索打分、排序与高亮区间引擎 (AppSearchEngine v3.2.0)：
 * - 支持中文/英文前缀、拼音首字母、T9 数字（含英文单词 T9 前缀如 247→Chrome）、全拼与包名检索；
 * - 同档 matchRank 按「启动频次 + 近期使用顺序」决胜排序，常用高频应用永远居首；
 * - 支持「应用名 + 快捷方式名」多词联合检索（如「微信 扫一扫」「wx sys」）；
 * - 纯逻辑返回高亮字符区间 [start, end]，方便 100% 纯 JVM 单元测试覆盖。
 */
final class AppSearchEngine {

    static final class Candidate {
        final String idKey;
        final String label;
        final String iniPy;
        final String fullPy;
        final String t9Ini;
        final String t9Full;
        final String pkgName;
        final int rank;
        final int launchCount;
        final int recentOrder;

        Candidate(String idKey, String label, String iniPy, String fullPy,
                  String t9Ini, String t9Full, String pkgName,
                  int rank, int launchCount, int recentOrder) {
            this.idKey = idKey;
            this.label = label;
            this.iniPy = iniPy;
            this.fullPy = fullPy;
            this.t9Ini = t9Ini;
            this.t9Full = t9Full;
            this.pkgName = pkgName;
            this.rank = rank;
            this.launchCount = launchCount;
            this.recentOrder = recentOrder;
        }
    }

    private AppSearchEngine() {}

    static boolean isAllDigits(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    /**
     * 计算应用匹配优先级（越小越靠前，-1 表示不匹配）：
     * 0: 标题前缀；1: 拼音首字母前缀；2: T9 前缀（首字母或纯数字英文全词 T9）；
     * 3: 全拼前缀；4: 标题包含；5: 首字母包含；6: 全拼包含；7: 包名包含。
     */
    static int matchRank(String label, String iniPy, String fullPy,
                         String t9Ini, String t9Full, String pkgName, String cleanQuery) {
        if (cleanQuery == null || cleanQuery.isEmpty()) return -1;
        String q = cleanQuery.toLowerCase(Locale.ROOT);
        String lb = label != null ? label.toLowerCase(Locale.ROOT) : "";
        String ini = iniPy != null ? iniPy : "";
        String full = fullPy != null ? fullPy : "";
        String t9i = t9Ini != null ? t9Ini : "";
        String t9f = t9Full != null ? t9Full : "";

        if (lb.startsWith(q)) return 0;
        if (ini.startsWith(q)) return 1;
        if (t9i.startsWith(q) || (isAllDigits(q) && q.length() >= 2 && t9f.startsWith(q))) return 2;
        if (full.startsWith(q)) return 3;
        if (lb.contains(q)) return 4;
        if (ini.contains(q)) return 5;
        if (full.contains(q)) return 6;
        if (pkgName != null && pkgName.toLowerCase(Locale.ROOT).contains(q)) return 7;
        return -1;
    }

    /** 综合排序：匹配档位 ASC → 启动频次 DESC → 最近使用序 ASC → 全拼 ASC → 名称 ASC。 */
    static int compareMatches(int rankA, int countA, int recentA, String fullPyA, String labelA,
                              int rankB, int countB, int recentB, String fullPyB, String labelB) {
        if (rankA != rankB) return Integer.compare(rankA, rankB);
        if (countA != countB) return Integer.compare(countB, countA);
        if (recentA != recentB) return Integer.compare(recentA, recentB);
        String fa = fullPyA != null ? fullPyA : "";
        String fb = fullPyB != null ? fullPyB : "";
        int c = fa.compareTo(fb);
        if (c != 0) return c;
        String la = labelA != null ? labelA : "";
        String lb = labelB != null ? labelB : "";
        return la.compareTo(lb);
    }

    /** 对候选列表执行稳定排序（供纯 JVM 测试与上层共用）。 */
    static List<Candidate> rankCandidates(List<Candidate> input) {
        List<Candidate> out = new ArrayList<>(input);
        Collections.sort(out, (a, b) -> compareMatches(
                a.rank, a.launchCount, a.recentOrder, a.fullPy, a.label,
                b.rank, b.launchCount, b.recentOrder, b.fullPy, b.label));
        return out;
    }

    /**
     * 快捷方式匹配：同时支持单词匹配（如 "扫一扫" / "sys"）与双词联合匹配（如 "微信 扫一扫" / "wx sys" / "wx扫一扫"）。
     */
    static boolean matchesShortcut(String ownerLabel, String ownerIniPy, String ownerFullPy,
                                   String scLabel, String scIniPy, String scFullPy,
                                   String rawQuery, String cleanQuery) {
        if (cleanQuery == null || cleanQuery.length() < 2) return false;
        String sl = scLabel != null ? scLabel.toLowerCase(Locale.ROOT) : "";
        String si = scIniPy != null ? scIniPy : "";
        String sf = scFullPy != null ? scFullPy : "";

        if (sl.contains(cleanQuery) || si.startsWith(cleanQuery) || sf.contains(cleanQuery)) {
            return true;
        }
        String ol = ownerLabel != null ? ownerLabel.toLowerCase(Locale.ROOT) : "";
        String oi = ownerIniPy != null ? ownerIniPy : "";
        String of = ownerFullPy != null ? ownerFullPy : "";

        // 空格分词联合匹配（如 "微信 扫一扫"、"wx sys"）
        if (rawQuery != null && rawQuery.contains(" ")) {
            String[] parts = rawQuery.trim().toLowerCase(Locale.ROOT).split("\\s+");
            if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
                String p0 = parts[0];
                String p1 = parts[1];
                boolean ownerHit = ol.contains(p0) || oi.startsWith(p0) || of.startsWith(p0);
                boolean scHit = sl.contains(p1) || si.startsWith(p1) || sf.contains(p1);
                if (ownerHit && scHit) return true;
            }
        }

        // 无空格拼接联合匹配（如 "wxsys"、"微信扫一扫"）
        String comboLabel = (ol + sl).replace(" ", "");
        String comboIni = oi + si;
        String comboFull = of + sf;
        return comboLabel.contains(cleanQuery)
                || comboIni.startsWith(cleanQuery)
                || comboFull.startsWith(cleanQuery);
    }

    /** 计算搜索命中高亮区间列表（元素为 {startInclusive, endExclusive}），支持直接子串与拼音首字母位置映射。 */
    static List<int[]> findHighlightRanges(String label, String cleanQuery) {
        if (label == null || label.isEmpty() || cleanQuery == null || cleanQuery.isEmpty()) {
            return Collections.emptyList();
        }
        String q = cleanQuery.toLowerCase(Locale.ROOT);
        String lower = label.toLowerCase(Locale.ROOT);
        int idx = lower.indexOf(q);
        if (idx >= 0) {
            List<int[]> res = new ArrayList<>(1);
            res.add(new int[]{idx, Math.min(label.length(), idx + q.length())});
            return res;
        }

        // 按 PinyinEngine 同源逻辑构建首字母 ↔ 原始字符下标映射
        String[] keys = PinyinEngine.buildSearchKeys(label);
        String iniStr = keys[1];
        int iniIdx = iniStr.indexOf(q);
        if (iniIdx < 0) return Collections.emptyList();

        List<Integer> charPos = new ArrayList<>();
        boolean wordStart = true;
        int len = label.length();
        for (int i = 0; i < len; i++) {
            char ch = label.charAt(i);
            String py = PinyinEngine.charToPinyin(ch);
            if (py != null && !py.isEmpty()) {
                charPos.add(i);
                wordStart = true;
            } else if (Character.isLetterOrDigit(ch)) {
                if (wordStart || Character.isUpperCase(ch)) {
                    charPos.add(i);
                }
                wordStart = false;
            } else {
                wordStart = true;
            }
        }
        if (iniIdx + q.length() > charPos.size()) return Collections.emptyList();
        List<int[]> out = new ArrayList<>(q.length());
        for (int k = 0; k < q.length(); k++) {
            int p = charPos.get(iniIdx + k);
            out.add(new int[]{p, p + 1});
        }
        return out;
    }

    /** 将最近键列表转为 key -> 序号 映射，供同档排序 O(1) 查询。 */
    static Map<String, Integer> indexRecentOrder(List<String> recentKeys) {
        if (recentKeys == null || recentKeys.isEmpty()) return Collections.emptyMap();
        java.util.HashMap<String, Integer> map = new java.util.HashMap<>(recentKeys.size() * 2);
        for (int i = 0; i < recentKeys.size(); i++) {
            String k = recentKeys.get(i);
            if (k != null && !map.containsKey(k)) {
                map.put(k, i);
            }
        }
        return map;
    }
}

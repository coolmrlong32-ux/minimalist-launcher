package com.niagara.local;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 搜索框内置即时科学计算器与常用单位换算器（纯本地零延迟 v3.2.0）：
 * - 支持四则运算、括号、幂运算 (^)、真实百分比 (50%、200*15%、100+20%)；
 * - 支持常见单位即时换算（km/mi/m/ft/cm/in/mm、kg/g/jin/lb/oz、ml/l、mb/gb、c/f）；
 * - 精准过滤 "1x1"/"16x9" 等非算式规格词，避免误吞网页搜索。
 */
final class QuickCalcEngine {
    private final String s;
    private int p;

    private static final Pattern UNIT_PATTERN = Pattern.compile(
            "^\\s*(-?\\d+(?:\\.\\d+)?)\\s*(km|mi|kg|lb|jin|oz|g|cm|mm|in|m|ft|ml|l|mb|gb|c|f)\\s*$",
            Pattern.CASE_INSENSITIVE);

    // 无空格短尺寸规格词（如 1x1、4x4、16x9）不当作乘法算式
    private static final Pattern DIMENSION_LITERAL = Pattern.compile("^\\d+[xX]\\d+$");

    private QuickCalcEngine(String s) {
        this.s = s;
    }

    static String evaluateOrConvert(String raw) {
        if (raw == null || raw.trim().length() < 2) return null;
        String q = raw.trim();

        // 1. 先检查单位换算
        Matcher m = UNIT_PATTERN.matcher(q);
        if (m.matches()) {
            try {
                double val = Double.parseDouble(m.group(1));
                String u = m.group(2).toLowerCase(Locale.ROOT);
                switch (u) {
                    case "km": return fmt(val * 0.621371) + " 英里 (mi)  ·  " + fmt(val * 1000) + " 米";
                    case "mi": return fmt(val * 1.60934) + " 公里 (km)";
                    case "kg": return fmt(val * 2.0) + " 斤  ·  " + fmt(val * 2.20462) + " 磅 (lb)";
                    case "g":  return fmt(val / 500.0) + " 斤  ·  " + fmt(val / 28.349523) + " 盎司 (oz)";
                    case "jin": return fmt(val * 0.5) + " 公斤 (kg)  ·  " + fmt(val * 1.10231) + " 磅";
                    case "lb": return fmt(val * 0.453592) + " 公斤 (kg)  ·  " + fmt(val * 0.907185) + " 斤";
                    case "oz": return fmt(val * 28.349523) + " 克 (g)";
                    case "c":  return fmt(val * 9.0 / 5.0 + 32.0) + " °F (华氏度)";
                    case "f":  return fmt((val - 32.0) * 5.0 / 9.0) + " °C (摄氏度)";
                    case "cm": return fmt(val / 2.54) + " 英寸 (in)  ·  " + fmt(val / 100.0) + " 米";
                    case "mm": return fmt(val / 10.0) + " 厘米 (cm)  ·  " + fmt(val / 25.4) + " 英寸 (in)";
                    case "in": return fmt(val * 2.54) + " 厘米 (cm)";
                    case "m":  return fmt(val * 3.28084) + " 英尺 (ft)";
                    case "ft": return fmt(val * 0.3048) + " 米 (m)";
                    case "ml": return fmt(val / 1000.0) + " 升 (L)  ·  " + fmt(val / 29.57353) + " 液盎司 (fl oz)";
                    case "l":  return fmt(val * 1000.0) + " 毫升 (mL)  ·  " + fmt(val * 0.264172) + " 加仑 (gal)";
                    case "mb": return fmt(val / 1024.0) + " GB  ·  " + fmt(val * 1024.0) + " KB";
                    case "gb": return fmt(val * 1024.0) + " MB  ·  " + fmt(val / 1024.0) + " TB";
                }
            } catch (Throwable ignored) {}
        }

        // 2. 检查数学算式
        if (!looksLikeMath(q)) return null;
        try {
            String expr = q.replace(" ", "")
                    .replace('×', '*')
                    .replace('÷', '/')
                    .replace('x', '*')
                    .replace('X', '*')
                    .replace('（', '(')
                    .replace('）', ')');
            QuickCalcEngine calc = new QuickCalcEngine(expr);
            double v = calc.parseExpr();
            if (calc.p != calc.s.length() || Double.isNaN(v) || Double.isInfinite(v)) return null;
            return fmt(v);
        } catch (Throwable e) {
            return null;
        }
    }

    private static boolean looksLikeMath(String q) {
        if (q.length() < 2) return false;
        if (DIMENSION_LITERAL.matcher(q).matches()) return false;
        if (q.length() == 2 && q.charAt(1) != '%') return false;
        boolean hasOp = false, hasDigit = false;
        for (int i = 0; i < q.length(); i++) {
            char c = q.charAt(i);
            if (Character.isDigit(c)) hasDigit = true;
            else if ("+-*/×÷xX%^".indexOf(c) >= 0) hasOp = true;
            else if ("().（） ".indexOf(c) < 0) return false;
        }
        return hasOp && hasDigit;
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9 && Math.abs(v) < 1e15) {
            return String.valueOf((long) Math.rint(v));
        }
        return String.format(Locale.ROOT, "%.8f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private double parseExpr() {
        double v = parseTerm();
        while (p < s.length()) {
            char c = s.charAt(p);
            if (c == '+' || c == '-') {
                p++;
                double rhs;
                Double barePct = tryConsumeBarePercent();
                if (barePct != null) {
                    rhs = v * (barePct / 100.0);
                } else {
                    rhs = parseTerm();
                }
                v = (c == '+') ? (v + rhs) : (v - rhs);
            } else {
                break;
            }
        }
        return v;
    }

    /** 识别 100+20% / 200-15% 形式的独立百分比项（后面无 * / ^ 续接）。 */
    private Double tryConsumeBarePercent() {
        int save = p;
        int st = p;
        while (p < s.length() && (Character.isDigit(s.charAt(p)) || s.charAt(p) == '.')) p++;
        if (p > st && p < s.length() && s.charAt(p) == '%') {
            int next = p + 1;
            if (next >= s.length() || (s.charAt(next) != '*' && s.charAt(next) != '/' && s.charAt(next) != '^' && s.charAt(next) != '%')) {
                double num = Double.parseDouble(s.substring(st, p));
                p = next;
                return num;
            }
        }
        p = save;
        return null;
    }

    private double parseTerm() {
        double v = parsePow();
        while (p < s.length()) {
            char c = s.charAt(p);
            if (c == '*') { p++; v *= parsePow(); }
            else if (c == '/') { p++; v /= parsePow(); }
            else break;
        }
        return v;
    }

    private double parsePow() {
        double b = parseUnary();
        if (p < s.length() && s.charAt(p) == '^') {
            p++;
            return Math.pow(b, parsePow());
        }
        return b;
    }

    private double parseUnary() {
        if (p < s.length() && s.charAt(p) == '-') { p++; return -parseUnary(); }
        if (p < s.length() && s.charAt(p) == '+') { p++; return parseUnary(); }
        return parsePostfix();
    }

    private double parsePostfix() {
        double v = parseAtom();
        while (p < s.length() && s.charAt(p) == '%') {
            p++;
            v /= 100.0;
        }
        return v;
    }

    private double parseAtom() {
        if (p < s.length() && s.charAt(p) == '(') {
            p++;
            double v = parseExpr();
            if (p >= s.length() || s.charAt(p) != ')') throw new IllegalArgumentException();
            p++;
            return v;
        }
        int st = p;
        while (p < s.length() && (Character.isDigit(s.charAt(p)) || s.charAt(p) == '.')) p++;
        if (st == p) throw new IllegalArgumentException();
        return Double.parseDouble(s.substring(st, p));
    }
}

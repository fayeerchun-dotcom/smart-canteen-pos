package com.canteen.pos.common;

/**
 * 按显示宽度排版：中文占两格。
 * 直接用 String.format 的 %-10s 补空格，中文那几列一定参差（设计文档 7.4 节）。
 */
public final class TextPad {

    private TextPad() {
    }

    public static int width(String s) {
        if (s == null) {
            return 0;
        }
        int w = 0;
        for (char c : s.toCharArray()) {
            w += c >= 0x2E80 ? 2 : 1;
        }
        return w;
    }

    public static String padRight(String s, int target) {
        String v = s == null ? "" : s;
        int pad = target - width(v);
        return pad <= 0 ? v : v + " ".repeat(pad);
    }

    public static String padLeft(String s, int target) {
        String v = s == null ? "" : s;
        int pad = target - width(v);
        return pad <= 0 ? v : " ".repeat(pad) + v;
    }

    public static String center(String s, int target) {
        String v = s == null ? "" : s;
        int pad = target - width(v);
        if (pad <= 0) {
            return v;
        }
        int left = pad / 2;
        return " ".repeat(left) + v + " ".repeat(pad - left);
    }

    /** 超宽时截断，避免把后面的列挤出去 */
    public static String clip(String s, int target) {
        String v = s == null ? "" : s;
        if (width(v) <= target) {
            return v;
        }
        StringBuilder sb = new StringBuilder();
        int w = 0;
        for (char c : v.toCharArray()) {
            int cw = c >= 0x2E80 ? 2 : 1;
            if (w + cw > target - 1) {
                break;
            }
            sb.append(c);
            w += cw;
        }
        return sb + "…";
    }

    public static String line(char c, int count) {
        return String.valueOf(c).repeat(count);
    }
}

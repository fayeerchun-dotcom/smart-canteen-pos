package com.canteen.pos.ui;

import com.canteen.pos.common.TextPad;

/**
 * 控制台对齐小工具，实际实现放在 common.TextPad，票据模块也用同一套宽度算法。
 */
final class TextUtil {

    private TextUtil() {
    }

    static int width(String s) {
        return TextPad.width(s);
    }

    static String padRight(String s, int target) {
        return TextPad.padRight(s, target);
    }

    static String padLeft(String s, int target) {
        return TextPad.padLeft(s, target);
    }

    static String center(String s, int target) {
        return TextPad.center(s, target);
    }

    static String clip(String s, int target) {
        return TextPad.clip(s, target);
    }

    static String line(char c, int count) {
        return TextPad.line(c, count);
    }
}

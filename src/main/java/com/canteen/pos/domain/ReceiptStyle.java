package com.canteen.pos.domain;

/** 三种票据样式，与 STALL.receipt_style 的 CHECK 约束一致 */
public enum ReceiptStyle {
    STANDARD("标准样式"),
    NOODLE("面食区样式"),
    STIRFRY("小炒区样式");

    private final String label;

    ReceiptStyle(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static ReceiptStyle of(String text) {
        if (text == null || text.isBlank()) {
            return STANDARD;
        }
        return valueOf(text.trim().toUpperCase());
    }
}

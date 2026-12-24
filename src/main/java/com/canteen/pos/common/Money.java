package com.canteen.pos.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 金额运算的唯一入口。除了这里，别处不允许出现 setScale、乘以 100、除以 100。
 * 对应设计文档 8.1 节。
 */
public final class Money {

    public static final int SCALE = 2;
    public static final RoundingMode MODE = RoundingMode.HALF_UP;

    private Money() {
    }

    /** 统一舍入到分 */
    public static BigDecimal round(BigDecimal v) {
        return v.setScale(SCALE, MODE);
    }

    /** 按份：单价 × 份数 */
    public static BigDecimal portion(BigDecimal unitPrice, BigDecimal qty) {
        return round(unitPrice.multiply(qty));
    }

    /** 按重：单价（元 / 100 克）× 克数 ÷ 100，中间留 6 位再舍入，避免除不尽抛异常 */
    public static BigDecimal weight(BigDecimal unitPricePer100g, int grams) {
        return round(unitPricePer100g
                .multiply(BigDecimal.valueOf(grams))
                .divide(BigDecimal.valueOf(100), 6, MODE));
    }

    /** 展示用：固定两位小数，不带科学计数法 */
    public static String display(BigDecimal v) {
        return round(v).toPlainString();
    }

    /** 金额比较必须走这里：equals 会因为 scale 不同返回 false */
    public static boolean eq(BigDecimal a, BigDecimal b) {
        return round(a).compareTo(round(b)) == 0;
    }
}

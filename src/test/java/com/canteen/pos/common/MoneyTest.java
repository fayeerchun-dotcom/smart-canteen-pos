package com.canteen.pos.common;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoneyTest {

    @Test
    void 按份_一份八元_半份四元() {
        assertEquals("12.00", Money.display(
                Money.portion(new BigDecimal("8.00"), new BigDecimal("1.5"))));
    }

    @Test
    void 按重_六元每百克_二百三十克() {
        assertEquals("13.80", Money.display(
                Money.weight(new BigDecimal("6.00"), 230)));
    }

    @Test
    void 混合分量_总额必须二十三点八零() {
        BigDecimal total = Money.portion(new BigDecimal("8.00"), BigDecimal.ONE)
                .add(Money.portion(new BigDecimal("4.00"), new BigDecimal("0.5")))
                .add(Money.weight(new BigDecimal("6.00"), 230));
        assertEquals("23.80", Money.display(total));
    }

    @Test
    void 舍入_四舍五入到分() {
        assertEquals("19.98", Money.display(Money.weight(new BigDecimal("6.00"), 333)));
        assertEquals("0.06", Money.display(Money.weight(new BigDecimal("6.00"), 1)));
    }

    @Test
    void 比较_不容许用equals比金额() {
        BigDecimal a = new BigDecimal("23.8");
        BigDecimal b = new BigDecimal("23.80");
        assertFalse(a.equals(b), "equals 因 scale 不同返回 false，这正是坑");
        assertTrue(Money.eq(a, b), "金额比较必须走 Money.eq");
    }
}

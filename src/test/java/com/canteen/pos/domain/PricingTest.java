package com.canteen.pos.domain;

import com.canteen.pos.common.BizException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PricingTest {

    private final PricingStrategy portion = PricingStrategy.of(PricingMode.PORTION);
    private final PricingStrategy weight = PricingStrategy.of(PricingMode.WEIGHT);

    @Test
    void 按份_边界值应通过() {
        portion.validate(new BigDecimal("0.5"));
        portion.validate(new BigDecimal("1.5"));
        portion.validate(new BigDecimal("10"));
    }

    @Test
    void 按份_非法值应拒绝() {
        assertThrows(BizException.class, () -> portion.validate(new BigDecimal("0.3")));
        assertThrows(BizException.class, () -> portion.validate(new BigDecimal("1.2")));
        assertThrows(BizException.class, () -> portion.validate(BigDecimal.ZERO));
        BizException e = assertThrows(BizException.class,
                () -> portion.validate(new BigDecimal("10.5")));
        assertEquals("份数应在 0.5 到 10 之间", e.getMessage());
    }

    @Test
    void 按重_边界值应通过() {
        weight.validate(new BigDecimal("10"));
        weight.validate(new BigDecimal("230"));
        weight.validate(new BigDecimal("5000"));
    }

    @Test
    void 按重_非法值应拒绝() {
        assertThrows(BizException.class, () -> weight.validate(new BigDecimal("8")));
        assertThrows(BizException.class, () -> weight.validate(new BigDecimal("5001")));
        BizException e = assertThrows(BizException.class,
                () -> weight.validate(new BigDecimal("230.5")));
        assertEquals("重量必须为整数克", e.getMessage());
    }

    @Test
    void 小计_两种计价分支() {
        assertEquals("12.00", portion.calculateSubtotal(
                new BigDecimal("8.00"), new BigDecimal("1.5")).toPlainString());
        assertEquals("13.80", weight.calculateSubtotal(
                new BigDecimal("6.00"), new BigDecimal("230")).toPlainString());
    }
}

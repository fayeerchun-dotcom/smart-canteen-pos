package com.canteen.pos.domain;

import com.canteen.pos.common.BizException;
import com.canteen.pos.common.Money;

import java.math.BigDecimal;

/**
 * 计价策略：SRS 明确要求的多态点。
 * 所有和"份 / 克"有关的规则都封在这里，别处不许出现除以 100 或 0.5 倍数判断。
 * 对应设计文档 4.6 / 8.2 节。
 */
public interface PricingStrategy {

    /** 校验分量，不合法抛 BizException，消息可直接展示给收银员 */
    void validate(BigDecimal quantity);

    /** 计算小计：单价 × 分量，四舍五入到分 */
    BigDecimal calculateSubtotal(BigDecimal unitPrice, BigDecimal quantity);

    static PricingStrategy of(PricingMode mode) {
        return mode == PricingMode.WEIGHT ? new WeightPricing() : new PortionPricing();
    }
}

/** 按份：0.5 — 10 份，且必须是 0.5 的整数倍 */
final class PortionPricing implements PricingStrategy {

    private static final BigDecimal MIN = new BigDecimal("0.5");
    private static final BigDecimal MAX = new BigDecimal("10");

    @Override
    public void validate(BigDecimal qty) {
        if (qty.compareTo(MIN) < 0 || qty.compareTo(MAX) > 0) {
            throw new BizException("份数应在 0.5 到 10 之间");
        }
        // 0.5 的整数倍：乘 2 后必须是整数
        if (qty.multiply(BigDecimal.valueOf(2)).stripTrailingZeros().scale() > 0) {
            throw new BizException("份数必须为 0.5 的整数倍");
        }
    }

    @Override
    public BigDecimal calculateSubtotal(BigDecimal unitPrice, BigDecimal qty) {
        return Money.portion(unitPrice, qty);
    }
}

/** 按重：10 — 5000 克，且必须是整数克 */
final class WeightPricing implements PricingStrategy {

    private static final BigDecimal MIN = BigDecimal.TEN;
    private static final BigDecimal MAX = new BigDecimal("5000");

    @Override
    public void validate(BigDecimal qty) {
        if (qty.stripTrailingZeros().scale() > 0) {
            throw new BizException("重量必须为整数克");
        }
        if (qty.compareTo(MIN) < 0 || qty.compareTo(MAX) > 0) {
            throw new BizException("重量应在 10 到 5000 克之间");
        }
    }

    @Override
    public BigDecimal calculateSubtotal(BigDecimal unitPrice, BigDecimal qty) {
        return Money.weight(unitPrice, qty.intValueExact());
    }
}

package com.canteen.pos.domain;

import com.canteen.pos.common.BizException;
import com.canteen.pos.common.Money;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 一条计价规则：折扣或临时价，按"每日时段 + 日期区间"生效（设计文档 4.7 / 8.3 节）。
 * 产品为空表示档口级规则；临时价必须指定菜品。
 */
public class PriceRule {

    private final int ruleId;
    private final int stallId;
    private final String productId;
    private final RuleType ruleType;
    private final BigDecimal ruleValue;
    private final LocalTime startTime;
    private final LocalTime endTime;
    private final LocalDate effectiveDate;
    private final LocalDate expireDate;
    private final boolean enabled;

    public PriceRule(int ruleId, int stallId, String productId, RuleType ruleType, BigDecimal ruleValue,
                     LocalTime startTime, LocalTime endTime, LocalDate effectiveDate, LocalDate expireDate,
                     boolean enabled) {
        this.ruleId = ruleId;
        this.stallId = stallId;
        this.productId = productId;
        this.ruleType = ruleType;
        this.ruleValue = ruleValue;
        this.startTime = startTime;
        this.endTime = endTime;
        this.effectiveDate = effectiveDate;
        this.expireDate = expireDate;
        this.enabled = enabled;
    }

    /** 录入前的合法性校验，界面与腾挪出来的维护界面共用一套 */
    public static void validate(int stallId, String productId, RuleType type, BigDecimal value,
                                LocalTime start, LocalTime end, LocalDate from, LocalDate to) {
        if (type == RuleType.DISCOUNT) {
            if (value.compareTo(new BigDecimal("0.10")) < 0 || value.compareTo(BigDecimal.ONE) > 0) {
                throw new BizException("折扣率应在 0.10 到 1.00 之间");
            }
        } else {
            if (value.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BizException("临时价必须大于 0");
            }
            if (productId == null || productId.isBlank()) {
                throw new BizException("临时价必须指定菜品");
            }
        }
        if (!end.isAfter(start)) {
            throw new BizException("结束时间必须晚于开始时间");
        }
        if (to.isBefore(from)) {
            throw new BizException("失效日期不能早于生效日期");
        }
    }

    /** 日期区间、每日时段、启用开关三项同时满足才生效 */
    public boolean inEffect(LocalDateTime now) {
        if (!enabled) {
            return false;
        }
        LocalDate date = now.toLocalDate();
        LocalTime time = now.toLocalTime();
        return !date.isBefore(effectiveDate) && !date.isAfter(expireDate)
                && !time.isBefore(startTime) && time.isBefore(endTime);
    }

    public boolean overlaps(PriceRule other) {
        return !effectiveDate.isAfter(other.expireDate) && !other.effectiveDate.isAfter(expireDate)
                && startTime.isBefore(other.endTime) && other.startTime.isBefore(endTime);
    }

    /** 折扣按单价乘折率，临时价直接取规则值，都四舍五入到分 */
    public BigDecimal applyTo(BigDecimal unitPrice) {
        if (ruleType == RuleType.TEMP_PRICE) {
            return Money.round(ruleValue);
        }
        return Money.round(unitPrice.multiply(ruleValue));
    }

    /** 票面与界面用的一句话，例如"晚间折扣 8 折""临时价 5.00" */
    public String describe() {
        if (ruleType == RuleType.TEMP_PRICE) {
            return "临时价 " + Money.display(ruleValue);
        }
        BigDecimal tenth = ruleValue.multiply(BigDecimal.TEN).stripTrailingZeros();
        return tenth.toPlainString() + " 折";
    }

    public int getRuleId() {
        return ruleId;
    }

    public int getStallId() {
        return stallId;
    }

    public String getProductId() {
        return productId;
    }

    public RuleType getRuleType() {
        return ruleType;
    }

    public BigDecimal getRuleValue() {
        return ruleValue;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public LocalDate getEffectiveDate() {
        return effectiveDate;
    }

    public LocalDate getExpireDate() {
        return expireDate;
    }

    public boolean isEnabled() {
        return enabled;
    }
}

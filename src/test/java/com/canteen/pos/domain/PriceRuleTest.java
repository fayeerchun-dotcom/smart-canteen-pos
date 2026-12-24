package com.canteen.pos.domain;

import com.canteen.pos.common.BizException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 迭代 4 的规则验收点：菜品级覆盖档口级、时段边界、日期失效、同层冲突、折扣取整。
 */
class PriceRuleTest {

    private static final LocalTime START = LocalTime.of(19, 0);
    private static final LocalTime END = LocalTime.of(21, 0);

    private PriceRule rule(int id, String productId, RuleType type, String value,
                           LocalTime start, LocalTime end, LocalDate from, LocalDate to) {
        return new PriceRule(id, 1, productId, type, new BigDecimal(value), start, end, from, to, true);
    }

    private ProductDescription product(String id, String name, String price, PricingMode mode) {
        return new ProductDescription(id, 1, name, mode, new BigDecimal(price), new BigDecimal("0.5"), true);
    }

    private LocalDateTime at(LocalDate day, int hour, int minute) {
        return LocalDateTime.of(day, LocalTime.of(hour, minute));
    }

    @Test
    void 只有档口级八折_所有菜品按八折() {
        LocalDate today = LocalDate.now();
        PriceRule stallDiscount = rule(1, null, RuleType.DISCOUNT, "0.80", START, END,
                today.minusDays(1), today.plusDays(30));
        PriceRuleMatcher matcher = new PriceRuleMatcher();
        matcher.reload(List.of(stallDiscount));
        ProductDescription chicken = product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION);

        PriceRule hit = matcher.match(chicken, at(today, 20, 0));

        assertEquals(1, hit.getRuleId());
        assertEquals(new BigDecimal("6.40"), hit.applyTo(chicken.getUnitPrice()));
        assertEquals("8 折", hit.describe());
    }

    @Test
    void 菜品级临时价覆盖档口级折扣() {
        LocalDate today = LocalDate.now();
        PriceRule stallDiscount = rule(1, null, RuleType.DISCOUNT, "0.80", START, END,
                today.minusDays(1), today.plusDays(30));
        PriceRule porkTemp = rule(2, "P0003", RuleType.TEMP_PRICE, "5.00", START, END,
                today.minusDays(1), today.plusDays(30));
        PriceRuleMatcher matcher = new PriceRuleMatcher();
        matcher.reload(List.of(stallDiscount, porkTemp));

        ProductDescription pork = product("P0003", "红烧排骨", "6.00", PricingMode.WEIGHT);
        ProductDescription chicken = product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION);
        LocalDateTime dinner = at(today, 20, 0);

        assertEquals(2, matcher.match(pork, dinner).getRuleId());
        assertEquals(new BigDecimal("5.00"), matcher.match(pork, dinner).applyTo(pork.getUnitPrice()));
        assertEquals(1, matcher.match(chicken, dinner).getRuleId(), "其余菜品仍走档口级八折");
    }

    @Test
    void 时段外与日期外都不生效() {
        LocalDate today = LocalDate.now();
        PriceRule stallDiscount = rule(1, null, RuleType.DISCOUNT, "0.80", START, END,
                today.minusDays(1), today.plusDays(30));
        PriceRule expired = rule(2, "P0001", RuleType.DISCOUNT, "0.50", START, END,
                today.minusDays(30), today.minusDays(1));
        PriceRuleMatcher matcher = new PriceRuleMatcher();
        matcher.reload(List.of(stallDiscount, expired));
        ProductDescription chicken = product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION);

        assertNull(matcher.match(chicken, at(today, 18, 59)));
        assertNull(matcher.match(chicken, at(today, 21, 0)), "21:00 是结束点，不再生效");
    }

    @Test
    void 同一层级两条同时生效_拒绝录入并报规则编号() {
        LocalDate today = LocalDate.now();
        PriceRule firstRule = rule(7, "P0001", RuleType.DISCOUNT, "0.80", START, END,
                today, today.plusDays(30));
        PriceRule secondRule = rule(9, "P0001", RuleType.TEMP_PRICE, "5.00", START, END,
                today, today.plusDays(30));
        PriceRuleMatcher matcher = new PriceRuleMatcher();
        matcher.reload(List.of(firstRule, secondRule));
        ProductDescription chicken = product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION);

        BizException error = assertThrows(BizException.class, () -> matcher.match(chicken, at(today, 20, 0)));

        assertTrue(error.getMessage().contains("7"));
        assertTrue(error.getMessage().contains("9"));
    }

    @Test
    void 保存前冲突检查能发现时段重叠() {
        LocalDate today = LocalDate.now();
        PriceRule existing = rule(3, "P0001", RuleType.DISCOUNT, "0.80", START, END,
                today, today.plusDays(30));
        PriceRuleMatcher matcher = new PriceRuleMatcher();
        matcher.reload(List.of(existing));

        PriceRule overlapping = rule(-1, "P0001", RuleType.TEMP_PRICE, "5.00",
                LocalTime.of(20, 0), LocalTime.of(22, 0), today, today.plusDays(2));
        assertEquals(3, matcher.findConflict(overlapping).getRuleId());

        PriceRule separate = rule(-1, "P0001", RuleType.TEMP_PRICE, "5.00",
                LocalTime.of(11, 0), LocalTime.of(13, 0), today, today.plusDays(2));
        assertNull(matcher.findConflict(separate), "不在同一时段，允许新增");
    }

    @Test
    void 折扣四舍五入到分_非法值被拒绝() {
        LocalDate today = LocalDate.now();
        PriceRule discount = rule(1, null, RuleType.DISCOUNT, "0.85", START, END,
                today, today.plusDays(1));

        assertEquals(new BigDecimal("20.40"), discount.applyTo(new BigDecimal("24.00")));

        assertThrows(BizException.class, () -> PriceRule.validate(1, null, RuleType.DISCOUNT,
                new BigDecimal("0.05"), START, END, today, today));
        assertThrows(BizException.class, () -> PriceRule.validate(1, null, RuleType.TEMP_PRICE,
                new BigDecimal("5.00"), START, END, today, today));
        assertThrows(BizException.class, () -> PriceRule.validate(1, "P0001", RuleType.DISCOUNT,
                new BigDecimal("0.80"), END, START, today, today));

        PriceRule disabled = new PriceRule(1, 1, null, RuleType.DISCOUNT, new BigDecimal("0.80"),
                START, END, today, today, false);
        assertFalse(disabled.inEffect(at(today, 20, 0)));
    }
}

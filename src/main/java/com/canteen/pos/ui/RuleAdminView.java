package com.canteen.pos.ui;

import com.canteen.pos.common.BizException;
import com.canteen.pos.common.Money;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.PriceRule;
import com.canteen.pos.domain.RuleType;
import com.canteen.pos.persistence.PriceRuleDao;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 计价规则维护：列表 → 新增 / 删除（设计文档 5.5 / 4.7 节）。
 * 保存前做两件事：值域校验、同时段同目标冲突检查；冲突时把已有规则编号报出来。
 */
public final class RuleAdminView {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final InputReader in;
    private final PriceRuleDao ruleDao;
    private final Register register;
    private final int stallId;

    public RuleAdminView(InputReader in, PriceRuleDao ruleDao, Register register, int stallId) {
        this.in = in;
        this.ruleDao = ruleDao;
        this.register = register;
        this.stallId = stallId;
    }

    public void run() {
        while (true) {
            printRules();
            String action = in.readLine("a 新增 / d 删除 / b 返回", "b");
            switch (action.toLowerCase()) {
                case "a" -> addRule();
                case "d" -> deleteRule();
                case "b" -> {
                    return;
                }
                default -> System.out.println("没有这个操作：" + action);
            }
        }
    }

    private void printRules() {
        List<PriceRule> rules = ruleDao.findAll(stallId);
        System.out.println();
        System.out.println(TextUtil.line('=', 86));
        System.out.println("计价规则　档口 " + stallId + "　共 " + rules.size() + " 条");
        System.out.println(TextUtil.line('-', 86));
        if (rules.isEmpty()) {
            System.out.println("（还没有规则，全部按原价）");
        }
        System.out.println(TextUtil.padRight("编号", 6) + TextUtil.padRight("类型", 8)
                + TextUtil.padRight("适用", 12) + TextUtil.padRight("规则值", 10)
                + TextUtil.padRight("时段", 14) + TextUtil.padRight("日期区间", 26) + "状态");
        for (PriceRule rule : rules) {
            System.out.println(TextUtil.padRight(String.valueOf(rule.getRuleId()), 6)
                    + TextUtil.padRight(rule.getRuleType().label(), 8)
                    + TextUtil.padRight(rule.getProductId() == null ? "全档口" : rule.getProductId(), 12)
                    + TextUtil.padRight(rule.describe(), 10)
                    + TextUtil.padRight(rule.getStartTime().format(TIME_FMT) + "—"
                    + rule.getEndTime().format(TIME_FMT), 14)
                    + TextUtil.padRight(rule.getEffectiveDate() + " ~ " + rule.getExpireDate(), 26)
                    + (rule.isEnabled() ? "启用" : "停用"));
        }
        System.out.println(TextUtil.line('=', 86));
    }

    private void addRule() {
        String typeText = in.readLine("类型 1 折扣 / 2 临时价", "1");
        RuleType type = "2".equals(typeText) ? RuleType.TEMP_PRICE : RuleType.DISCOUNT;
        String productId = in.readLine("菜品 ID（档口级折扣留空）", "");
        BigDecimal value = new BigDecimal(type == RuleType.DISCOUNT
                ? in.readLine("折扣率，例如 0.80", "0.80")
                : in.readLine("临时单价，例如 5.00", "5.00"));
        LocalTime start = parseTime(in.readLine("开始时间 HH:mm", "19:00"));
        LocalTime end = parseTime(in.readLine("结束时间 HH:mm", "21:00"));
        LocalDate from = LocalDate.now();
        LocalDate to = LocalDate.parse(in.readLine("失效日期 yyyy-MM-dd", LocalDate.now().plusDays(30).toString()));

        PriceRule.validate(stallId, productId.isEmpty() ? null : productId, type, value, start, end, from, to);
        PriceRule candidate = new PriceRule(-1, stallId, productId.isEmpty() ? null : productId,
                type, value, start, end, from, to, true);
        checkConflict(candidate);

        int ruleId = ruleDao.insert(candidate);
        register.reloadRules();
        System.out.println("规则已保存，编号 " + ruleId + "；下一次录入立即生效。");
    }

    private void deleteRule() {
        int ruleId = in.readInt("要删除的规则编号");
        PriceRule rule = ruleDao.findById(ruleId);
        if (rule == null || rule.getStallId() != stallId) {
            throw new BizException("没有这个规则：" + ruleId);
        }
        boolean removed = ruleDao.deleteOrDisable(ruleId);
        register.reloadRules();
        if (removed) {
            System.out.println("规则 " + ruleId + " 已删除；已下的订单金额不变（明细里存的是快照）。");
        } else {
            System.out.println("规则 " + ruleId + " 已被历史订单引用，改为停用：旧单金额不变，新录入不再命中。");
        }
    }

    /** 同目标、同时段、日期区间重叠就是冲突，拒绝保存 */
    private void checkConflict(PriceRule candidate) {
        for (PriceRule existing : ruleDao.findAll(stallId)) {
            if (!existing.isEnabled()) {
                continue;
            }
            boolean sameTarget = candidate.getProductId() == null
                    ? existing.getProductId() == null
                    : candidate.getProductId().equals(existing.getProductId());
            if (sameTarget && existing.overlaps(candidate)) {
                throw new BizException("与规则 " + existing.getRuleId() + "（"
                        + existing.describe() + "）时段重叠，拒绝保存");
            }
        }
    }

    private LocalTime parseTime(String text) {
        try {
            return LocalTime.parse(text, TIME_FMT);
        } catch (Exception e) {
            throw new BizException("时间格式应为 HH:mm：" + text);
        }
    }
}

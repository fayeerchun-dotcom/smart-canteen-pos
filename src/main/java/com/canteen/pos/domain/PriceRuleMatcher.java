package com.canteen.pos.domain;

import com.canteen.pos.common.BizException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 计价规则匹配器：纯逻辑，不访问数据库，规则列表由调用方传入（设计文档 8.3 节）。
 * 匹配顺序：滤掉不生效的 → 菜品级规则优先 → 没有菜品级再用档口级折扣 → 都没有返回 null。
 * 同一层级同时命中两条视为冲突，抛异常并带规则编号；跨层级是"覆盖"，不是冲突。
 */
public class PriceRuleMatcher {

    private List<PriceRule> rules = List.of();

    public void reload(List<PriceRule> rules) {
        this.rules = rules == null ? List.of() : new ArrayList<>(rules);
    }

    /** 当前载入的规则快照，维护界面列表用 */
    public List<PriceRule> rules() {
        return List.copyOf(rules);
    }

    /** 返回所有命中候选，供维护界面检查冲突 */
    public List<PriceRule> matchAll(ProductDescription product, LocalDateTime now) {
        List<PriceRule> candidates = new ArrayList<>();
        for (PriceRule rule : rules) {
            if (!rule.isEnabled() || rule.getStallId() != product.getStallId()) {
                continue;
            }
            if (rule.getProductId() != null && !rule.getProductId().equals(product.getProductId())) {
                continue;
            }
            if (rule.getProductId() == null && rule.getRuleType() == RuleType.TEMP_PRICE) {
                continue;                       // 临时价只能针对单品
            }
            if (!rule.inEffect(now)) {
                continue;
            }
            candidates.add(rule);
        }
        return candidates;
    }

    public PriceRule match(ProductDescription product, LocalDateTime now) {
        List<PriceRule> candidates = matchAll(product, now);
        PriceRule productLevel = null;
        PriceRule stallLevel = null;
        for (PriceRule rule : candidates) {
            if (rule.getProductId() != null) {
                if (productLevel != null) {
                    throw new BizException("计价规则冲突：菜品级规则 " + productLevel.getRuleId()
                            + " 与 " + rule.getRuleId() + " 同时生效，请联系管理员");
                }
                productLevel = rule;
            } else {
                if (stallLevel != null) {
                    throw new BizException("计价规则冲突：档口级规则 " + stallLevel.getRuleId()
                            + " 与 " + rule.getRuleId() + " 同时生效，请联系管理员");
                }
                stallLevel = rule;
            }
        }
        return productLevel != null ? productLevel : stallLevel;
    }

    /**
     * 保存前的冲突检查：同一目标（同菜或同为档口级）且时段与日期区间都重叠，就不许新增。
     * 返回冲突的已有规则，没有冲突返回 null。
     */
    public PriceRule findConflict(PriceRule candidate) {
        for (PriceRule rule : rules) {
            if (!rule.isEnabled() || rule.getStallId() != candidate.getStallId()) {
                continue;
            }
            boolean sameTarget = candidate.getProductId() == null
                    ? rule.getProductId() == null
                    : candidate.getProductId().equals(rule.getProductId());
            if (sameTarget && rule.overlaps(candidate)) {
                return rule;
            }
        }
        return null;
    }
}

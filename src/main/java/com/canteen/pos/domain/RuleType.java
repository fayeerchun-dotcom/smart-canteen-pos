package com.canteen.pos.domain;

/** 规则类型，与 PRICE_RULE 表的 CHECK 约束一致 */
public enum RuleType {
    DISCOUNT("折扣"),
    TEMP_PRICE("临时价");

    private final String label;

    RuleType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}

package com.canteen.pos.domain;

import java.math.BigDecimal;

/**
 * 一行菜品明细。四个快照字段是关键：菜名、计价方式、原单价、实际单价都在下单时复制一份，
 * 事后改价改名不影响历史订单（SRS 的 DR-07，设计文档 4.4 节）。
 */
public class SalesLineItem {

    private int lineNo;
    private final String productId;
    private final String productNameSnapshot;
    private final PricingMode pricingModeSnapshot;
    private final BigDecimal unitPriceSnapshot;
    private final BigDecimal effectiveUnitPrice;
    private final boolean manualWeight;
    /** 命中的规则编号，没命中为 null；连同实际单价一起落库，事后能解释"为什么这单八折" */
    private final Integer appliedRuleId;
    private BigDecimal quantity;
    private BigDecimal subtotal;
    /** 规则说明（"8 折"/"临时价 5.00"），不在库里，重打时按规则编号补 */
    private String ruleText;

    /** 新建一行：小计在这里算一次，之后只读 */
    public SalesLineItem(int lineNo, ProductDescription product, BigDecimal effectiveUnitPrice,
                         BigDecimal quantity, boolean manualWeight) {
        this(lineNo, product, effectiveUnitPrice, quantity, manualWeight, null, null);
    }

    public SalesLineItem(int lineNo, ProductDescription product, BigDecimal effectiveUnitPrice,
                         BigDecimal quantity, boolean manualWeight, Integer appliedRuleId, String ruleText) {
        this.lineNo = lineNo;
        this.productId = product.getProductId();
        this.productNameSnapshot = product.getName();
        this.pricingModeSnapshot = product.getPricingMode();
        this.unitPriceSnapshot = product.getUnitPrice();
        this.effectiveUnitPrice = effectiveUnitPrice;
        this.quantity = quantity;
        this.manualWeight = manualWeight;
        this.appliedRuleId = appliedRuleId;
        this.ruleText = ruleText;
        this.subtotal = pricingStrategy().calculateSubtotal(effectiveUnitPrice, quantity);
    }

    /** 从库里恢复一行（重开程序后查看历史订单用） */
    public static SalesLineItem restore(int lineNo, String productId, String productName,
                                       PricingMode pricingMode, BigDecimal unitPriceSnapshot,
                                       BigDecimal effectiveUnitPrice, BigDecimal quantity,
                                       BigDecimal subtotal, boolean manualWeight) {
        return restore(lineNo, productId, productName, pricingMode, unitPriceSnapshot,
                effectiveUnitPrice, quantity, subtotal, manualWeight, null);
    }

    public static SalesLineItem restore(int lineNo, String productId, String productName,
                                       PricingMode pricingMode, BigDecimal unitPriceSnapshot,
                                       BigDecimal effectiveUnitPrice, BigDecimal quantity,
                                       BigDecimal subtotal, boolean manualWeight, Integer appliedRuleId) {
        return new SalesLineItem(lineNo, productId, productName, pricingMode, unitPriceSnapshot,
                effectiveUnitPrice, quantity, subtotal, manualWeight, appliedRuleId);
    }

    private SalesLineItem(int lineNo, String productId, String productName, PricingMode pricingMode,
                          BigDecimal unitPriceSnapshot, BigDecimal effectiveUnitPrice,
                          BigDecimal quantity, BigDecimal subtotal, boolean manualWeight,
                          Integer appliedRuleId) {
        this.lineNo = lineNo;
        this.productId = productId;
        this.productNameSnapshot = productName;
        this.pricingModeSnapshot = pricingMode;
        this.unitPriceSnapshot = unitPriceSnapshot;
        this.effectiveUnitPrice = effectiveUnitPrice;
        this.quantity = quantity;
        this.subtotal = subtotal;
        this.manualWeight = manualWeight;
        this.appliedRuleId = appliedRuleId;
    }

    /**
     * 合并同一个按份菜品的数量。先校验再改值：超限直接抛异常，原有数据保持不变。
     */
    public void merge(BigDecimal addQuantity, PricingStrategy strategy) {
        BigDecimal newQuantity = this.quantity.add(addQuantity);
        strategy.validate(newQuantity);
        this.quantity = newQuantity;
        this.subtotal = strategy.calculateSubtotal(effectiveUnitPrice, newQuantity);
    }

    void setLineNo(int lineNo) {
        this.lineNo = lineNo;
    }

    public int getLineNo() {
        return lineNo;
    }

    public String getProductId() {
        return productId;
    }

    public String getProductNameSnapshot() {
        return productNameSnapshot;
    }

    public PricingMode getPricingModeSnapshot() {
        return pricingModeSnapshot;
    }

    public BigDecimal getUnitPriceSnapshot() {
        return unitPriceSnapshot;
    }

    public BigDecimal getEffectiveUnitPrice() {
        return effectiveUnitPrice;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public boolean isManualWeight() {
        return manualWeight;
    }

    public Integer getAppliedRuleId() {
        return appliedRuleId;
    }

    public String getRuleText() {
        return ruleText;
    }

    public void setRuleText(String ruleText) {
        this.ruleText = ruleText;
    }

    public boolean hasDiscount() {
        return appliedRuleId != null && effectiveUnitPrice.compareTo(unitPriceSnapshot) < 0;
    }

    public PricingStrategy pricingStrategy() {
        return PricingStrategy.of(pricingModeSnapshot);
    }

    /** 按份显示 1.0 份，按重显示 230 g，界面上一眼能区分 */
    public String quantityText() {
        if (pricingModeSnapshot == PricingMode.WEIGHT) {
            return quantity.stripTrailingZeros().toPlainString() + " g";
        }
        BigDecimal q = quantity.stripTrailingZeros();
        String text = q.scale() <= 0 ? q.toPlainString() + ".0" : q.toPlainString();
        return text + " 份";
    }
}

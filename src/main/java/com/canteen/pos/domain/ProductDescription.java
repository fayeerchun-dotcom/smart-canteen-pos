package com.canteen.pos.domain;

import java.math.BigDecimal;

/**
 * 菜品静态描述，一菜一对象，运行期间只读。
 * 对应设计文档 4.5 节。
 */
public class ProductDescription {

    private final String productId;
    private final int stallId;
    private final String name;
    private final PricingMode pricingMode;
    private final BigDecimal unitPrice;
    private final BigDecimal minQuantity;
    private final PricingStrategy strategy;
    private boolean onSale;

    public ProductDescription(String productId, int stallId, String name, PricingMode pricingMode,
                              BigDecimal unitPrice, BigDecimal minQuantity, boolean onSale) {
        this.productId = productId;
        this.stallId = stallId;
        this.name = name;
        this.pricingMode = pricingMode;
        this.unitPrice = unitPrice;
        this.minQuantity = minQuantity;
        this.onSale = onSale;
        this.strategy = PricingStrategy.of(pricingMode);
    }

    public String getProductId() {
        return productId;
    }

    public int getStallId() {
        return stallId;
    }

    public String getName() {
        return name;
    }

    public PricingMode getPricingMode() {
        return pricingMode;
    }

    /** 按份为元 / 份，按重为元 / 100 克 */
    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getMinQuantity() {
        return minQuantity;
    }

    public boolean isOnSale() {
        return onSale;
    }

    public void markOffSale() {
        this.onSale = false;
    }

    public PricingStrategy getPricingStrategy() {
        return strategy;
    }

    public String unitPriceText() {
        return pricingMode == PricingMode.WEIGHT ? unitPrice.toPlainString() + "/100g" : unitPrice.toPlainString();
    }
}

package com.canteen.pos.domain;

import com.canteen.pos.common.BizException;
import com.canteen.pos.common.Money;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 订单：建明细、合并、算总额、管状态。
 * 承担 SRS 指定的 Creator 与 Information Expert 职责，本身不碰数据库（设计文档 4.3 节）。
 */
public class Sale {

    private final String saleId;
    private final int stallId;
    private final int cashierId;
    private final LocalDateTime saleTime;
    private final List<SalesLineItem> lines = new ArrayList<>();
    private SaleStatus status;
    private BigDecimal total;
    private String cancelReason;

    public Sale(String saleId, int stallId, int cashierId) {
        this(saleId, stallId, cashierId, LocalDateTime.now(), SaleStatus.IN_PROGRESS,
                Money.round(BigDecimal.ZERO), null);
    }

    private Sale(String saleId, int stallId, int cashierId, LocalDateTime saleTime,
                 SaleStatus status, BigDecimal total, String cancelReason) {
        this.saleId = saleId;
        this.stallId = stallId;
        this.cashierId = cashierId;
        this.saleTime = saleTime;
        this.status = status;
        this.total = total;
        this.cancelReason = cancelReason;
    }

    /** 从库里恢复一张订单（重开程序后查看历史用） */
    public static Sale restore(String saleId, int stallId, int cashierId, LocalDateTime saleTime,
                               SaleStatus status, BigDecimal total, String cancelReason) {
        return new Sale(saleId, stallId, cashierId, saleTime, status, total, cancelReason);
    }

    /**
     * 加一行：先校验分量，再决定合并还是新建，最后重算总额。
     * 校验必须在建对象之前，失败时不能留下脏明细。
     */
    public SalesLineItem addLineItem(ProductDescription product, BigDecimal quantity, boolean manualWeight) {
        return addLineItem(product, quantity, manualWeight, null);
    }

    /**
     * 加一行可带计价规则：实际单价在录入时定下来，折扣和临时价都只影响这一行。
     * 合并到已有按份行时保留该行原本的规则与实际单价，不重新匹配，避免同一行前后价格不一致。
     */
    public SalesLineItem addLineItem(ProductDescription product, BigDecimal quantity, boolean manualWeight,
                                     PriceRule rule) {
        if (isReadOnly()) {
            throw new BizException("订单已结算，不能再改动");
        }
        PricingStrategy strategy = product.getPricingStrategy();
        strategy.validate(quantity);

        BigDecimal effectiveUnitPrice = rule == null
                ? product.getUnitPrice()
                : rule.applyTo(product.getUnitPrice());

        if (product.getPricingMode() == PricingMode.PORTION) {
            SalesLineItem exist = findByProduct(product.getProductId());
            if (exist != null) {
                exist.merge(quantity, strategy);
                recalcTotal();
                return exist;
            }
        }

        SalesLineItem line = new SalesLineItem(lines.size() + 1, product, effectiveUnitPrice,
                quantity, manualWeight, rule == null ? null : rule.getRuleId(),
                rule == null ? null : rule.describe());
        lines.add(line);
        recalcTotal();
        return line;
    }

    public void removeLineItem(int lineNo) {
        if (isReadOnly()) {
            throw new BizException("订单已结算，不能再改动");
        }
        SalesLineItem target = null;
        for (SalesLineItem line : lines) {
            if (line.getLineNo() == lineNo) {
                target = line;
                break;
            }
        }
        if (target == null) {
            throw new BizException("没有第 " + lineNo + " 行");
        }
        lines.remove(target);
        renumber();
        recalcTotal();
    }

    /** 改分量：先按新总量校验，再合并差额，失败时原值不变 */
    public void updateLineQuantity(int lineNo, BigDecimal newQuantity) {
        if (isReadOnly()) {
            throw new BizException("订单已结算，不能再改动");
        }
        SalesLineItem target = lineOf(lineNo);
        PricingStrategy strategy = target.pricingStrategy();
        strategy.validate(newQuantity);
        BigDecimal delta = newQuantity.subtract(target.getQuantity());
        target.merge(delta, strategy);
        recalcTotal();
    }

    /** 结束录入：空单不允许结束 */
    public void complete() {
        if (lines.isEmpty()) {
            throw new BizException("订单为空，不允许结束");
        }
        transit(SaleStatus.PENDING_PAYMENT);
    }

    public void cancel(String reason) {
        transit(SaleStatus.CANCELLED);
        this.cancelReason = reason;
    }

    public void markPaid() {
        transit(SaleStatus.PAID);
    }

    public void markPaidOffline() {
        transit(SaleStatus.PAID_OFFLINE);
    }

    public void markSynced() {
        transit(SaleStatus.SYNCED);
    }

    public void markPaying() {
        transit(SaleStatus.PAYING);
    }

    /** 支付失败回退，允许换渠道重试 */
    public void backToPendingPayment() {
        transit(SaleStatus.PENDING_PAYMENT);
    }

    /** 状态只能从这里改，别的赋值点一律不许有 */
    void transit(SaleStatus target) {
        SaleStateMachine.check(status, target);
        this.status = target;
    }

    public boolean isReadOnly() {
        return status == SaleStatus.PAID || status == SaleStatus.PAID_OFFLINE || status == SaleStatus.SYNCED;
    }

    public void addRestoredLine(SalesLineItem line) {
        lines.add(line);
    }

    private SalesLineItem findByProduct(String productId) {
        for (SalesLineItem line : lines) {
            if (line.getProductId().equals(productId)) {
                return line;
            }
        }
        return null;
    }

    private SalesLineItem lineOf(int lineNo) {
        for (SalesLineItem line : lines) {
            if (line.getLineNo() == lineNo) {
                return line;
            }
        }
        throw new BizException("没有第 " + lineNo + " 行");
    }

    private void renumber() {
        for (int i = 0; i < lines.size(); i++) {
            lines.get(i).setLineNo(i + 1);
        }
    }

    private void recalcTotal() {
        BigDecimal sum = BigDecimal.ZERO;
        for (SalesLineItem line : lines) {
            sum = sum.add(line.getSubtotal());
        }
        this.total = Money.round(sum);
    }

    public String getSaleId() {
        return saleId;
    }

    public int getStallId() {
        return stallId;
    }

    public int getCashierId() {
        return cashierId;
    }

    public LocalDateTime getSaleTime() {
        return saleTime;
    }

    public SaleStatus getStatus() {
        return status;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public int getItemCount() {
        return lines.size();
    }

    public List<SalesLineItem> getLines() {
        return Collections.unmodifiableList(lines);
    }
}

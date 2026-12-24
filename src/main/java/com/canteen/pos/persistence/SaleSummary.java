package com.canteen.pos.persistence;

import java.math.BigDecimal;

/** 当日汇总的四个口径，分开统计不做减法（设计文档 6.4 节） */
public class SaleSummary {

    private final int orderCount;
    private final BigDecimal totalAmount;
    private final int onlineCount;
    private final int offlineCount;
    private final int cancelledCount;

    public SaleSummary(int orderCount, BigDecimal totalAmount, int onlineCount,
                       int offlineCount, int cancelledCount) {
        this.orderCount = orderCount;
        this.totalAmount = totalAmount;
        this.onlineCount = onlineCount;
        this.offlineCount = offlineCount;
        this.cancelledCount = cancelledCount;
    }

    public int getOrderCount() {
        return orderCount;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    /** 确认成交（已支付 + 已同步），离线不重复计入 */
    public int getOnlineCount() {
        return onlineCount;
    }

    /** 仍挂在离线待同步的笔数 */
    public int getOfflineCount() {
        return offlineCount;
    }

    public int getCancelledCount() {
        return cancelledCount;
    }
}

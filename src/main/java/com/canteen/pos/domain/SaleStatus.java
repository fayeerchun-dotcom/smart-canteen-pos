package com.canteen.pos.domain;

/**
 * 订单状态。七个值对应 SALE 表的 CHECK 约束，两边必须一致（设计文档 8.7 节）。
 */
public enum SaleStatus {
    IN_PROGRESS("录入中"),
    PENDING_PAYMENT("待支付"),
    PAYING("支付中"),
    PAID("已支付"),
    PAID_OFFLINE("离线待同步"),
    SYNCED("已同步"),
    CANCELLED("已取消");

    private final String label;

    SaleStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}

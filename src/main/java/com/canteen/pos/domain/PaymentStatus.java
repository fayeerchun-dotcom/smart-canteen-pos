package com.canteen.pos.domain;

/** 支付状态，八个值与 PAYMENT 表的 CHECK 约束一致 */
public enum PaymentStatus {
    INIT("已创建"),
    REQUESTING("请求中"),
    SUCCESS("支付成功"),
    FAILED("支付失败"),
    OFFLINE_ACCEPTED("离线受理"),
    SYNCING("上传中"),
    UPLOADED("已上传"),
    SYNC_FAILED("上传失败");

    private final String label;

    PaymentStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}

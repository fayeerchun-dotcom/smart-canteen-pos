package com.canteen.pos.domain;

/** 支付渠道：与 PAYMENT 表的 channel 约束一致 */
public enum Channel {
    WECHAT("微信"),
    ALIPAY("支付宝");

    private final String label;

    Channel(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** 界面输入 1 / 2 或直接写渠道名都认 */
    public static Channel of(String text) {
        String v = text == null ? "" : text.trim();
        if ("1".equals(v)) {
            return WECHAT;
        }
        if ("2".equals(v)) {
            return ALIPAY;
        }
        return valueOf(v.toUpperCase());
    }
}

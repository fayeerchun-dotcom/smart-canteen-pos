package com.canteen.pos.ui;

import com.canteen.pos.common.BizException;
import com.canteen.pos.common.Money;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.payment.PaymentResult;

/**
 * 支付界面：把"钱有没有收到"说清楚。
 * 成功、明确失败、暂时失败三种文字分开写，不用一个"失败"糊过去（设计文档 7.3 节）。
 */
public final class PaymentView {

    private final InputReader in;
    private final Register register;
    private final boolean online;

    public PaymentView(InputReader in, Register register, boolean online) {
        this.in = in;
        this.register = register;
        this.online = online;
    }

    public void run() {
        Sale sale = register.getCurrentSale();
        if (sale == null) {
            return;
        }
        System.out.println();
        System.out.println(TextUtil.line('=', 66));
        System.out.println("待支付 " + Money.display(sale.getTotal()) + " 元"
                + "　订单 " + sale.getSaleId()
                + "　网络 " + (online ? "在线" : "断开"));
        System.out.println("支付渠道：1 微信　2 支付宝");
        System.out.println(TextUtil.line('-', 66));

        String channel = in.readLine("请选择渠道", "1");
        String studentId = in.readLine("请扫描校园码或输入 13 位学号");

        PaymentResult result;
        try {
            result = register.makePayment(channel, studentId);
        } catch (BizException e) {
            System.out.println("提示：" + e.getMessage());
            return;
        }

        System.out.println();
        if (result.isSuccess()) {
            System.out.println("支付成功。第三方流水号 " + result.getTxnNo());
            System.out.println("交易完成，订单号 " + sale.getSaleId());
        } else if (result.isOfflineAccepted()) {
            System.out.println("已受理，稍后扣款（" + result.getErrorCode() + "）");
            System.out.println("离线小票已生成，网络恢复后自动上传。订单号 " + sale.getSaleId());
        } else if (result.isTransientFailure()) {
            System.out.println("暂未支付成功：" + result.getErrorMsg());
            System.out.println("订单仍在待支付状态，可换渠道重试或取消。");
        } else {
            System.out.println("支付失败：" + result.getErrorMsg()
                    + "（" + result.getErrorCode() + "）");
            System.out.println("订单仍在待支付状态，可换渠道重试或取消。");
        }
    }
}

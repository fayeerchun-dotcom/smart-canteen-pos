package com.canteen.pos.payment;

import com.canteen.pos.domain.Channel;
import com.canteen.pos.domain.Sale;

import java.math.BigDecimal;

/**
 * 一次支付请求的快照，构造后不可变。带 Sale 引用是因为落库时要同步改订单状态。
 */
public class PaymentRequest {

    private final String paymentId;
    private final Sale sale;
    private final Channel channel;
    private final String studentId;
    private final BigDecimal amount;

    public PaymentRequest(String paymentId, Sale sale, Channel channel, String studentId, BigDecimal amount) {
        this.paymentId = paymentId;
        this.sale = sale;
        this.channel = channel;
        this.studentId = studentId;
        this.amount = amount;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public Sale getSale() {
        return sale;
    }

    public String getSaleId() {
        return sale.getSaleId();
    }

    public Channel getChannel() {
        return channel;
    }

    public String getStudentId() {
        return studentId;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}

package com.canteen.pos.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 一次支付尝试的记录。失败记录也保留，查询界面能看到"同一单两条 FAILED、一条 SUCCESS"这种真实情况。
 */
public class Payment {

    private final String paymentId;
    private final String saleId;
    private final String studentId;
    private final Channel channel;
    private final BigDecimal amount;
    private final LocalDateTime requestTime;
    private PaymentStatus status;
    private String thirdPartyTxnNo;
    private String errorCode;
    private String errorMsg;
    private LocalDateTime finishTime;

    public Payment(String paymentId, String saleId, String studentId, Channel channel, BigDecimal amount) {
        this.paymentId = paymentId;
        this.saleId = saleId;
        this.studentId = studentId;
        this.channel = channel;
        this.amount = amount;
        this.requestTime = LocalDateTime.now();
        this.status = PaymentStatus.INIT;
    }

    /** 从库里恢复 */
    public static Payment restore(String paymentId, String saleId, String studentId, Channel channel,
                                  BigDecimal amount, LocalDateTime requestTime, PaymentStatus status,
                                  String thirdPartyTxnNo, String errorCode, String errorMsg,
                                  LocalDateTime finishTime) {
        Payment p = new Payment(paymentId, saleId, studentId, channel, amount);
        p.status = status;
        p.thirdPartyTxnNo = thirdPartyTxnNo;
        p.errorCode = errorCode;
        p.errorMsg = errorMsg;
        p.finishTime = finishTime;
        return p;
    }

    public void markRequesting() {
        this.status = PaymentStatus.REQUESTING;
    }

    public void markSuccess(String txnNo) {
        this.status = PaymentStatus.SUCCESS;
        this.thirdPartyTxnNo = txnNo;
        this.finishTime = LocalDateTime.now();
    }

    public void markFailed(String code, String message) {
        this.status = PaymentStatus.FAILED;
        this.errorCode = code;
        this.errorMsg = message;
        this.finishTime = LocalDateTime.now();
    }

    public void markOfflineAccepted(String code) {
        this.status = PaymentStatus.OFFLINE_ACCEPTED;
        this.errorCode = code;
        this.finishTime = LocalDateTime.now();
    }

    public String getPaymentId() {
        return paymentId;
    }

    public String getSaleId() {
        return saleId;
    }

    public String getStudentId() {
        return studentId;
    }

    public Channel getChannel() {
        return channel;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDateTime getRequestTime() {
        return requestTime;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getThirdPartyTxnNo() {
        return thirdPartyTxnNo;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getErrorMsg() {
        return errorMsg;
    }

    public LocalDateTime getFinishTime() {
        return finishTime;
    }

    /** 票面用的一句话：渠道 + 状态，流水号单独一行，避免一行塞不下 */
    public String describe() {
        return channel.label() + " " + status.label();
    }
}

package com.canteen.pos.payment;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SaleStatus;
import com.canteen.pos.persistence.Db;
import com.canteen.pos.persistence.PaymentDao;
import com.canteen.pos.persistence.SaleDao;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 支付代理：把"网络好不好"翻译成业务能理解的三种结果（设计文档 4.8 / 8.5 节）。
 * 判断顺序不能乱：先看网络 → 再带超时调用 → 最后按结果落库。
 *
 * 三种出口：
 *   在线成功 → PAYMENT(SUCCESS) + SALE(PAID)
 *   明确失败 → PAYMENT(FAILED)，订单退回待支付，允许换渠道
 *   离线受理 → PAYMENT(OFFLINE_ACCEPTED) + SALE(PAID_OFFLINE) + OFFLINE_TRANSACTION(PENDING)，三表同事务
 * 超时按"结果未知"处理，一律走离线受理，宁可重扫也不能把已扣款的单丢掉。
 */
public class PaymentProxy implements PaymentService {

    private final PaymentService real;
    private final NetworkMonitor monitor;
    private final Db db;
    private final PaymentDao paymentDao;
    private final SaleDao saleDao;
    private final OfflineTransactionCache cache;
    private final AppConfig config;

    public PaymentProxy(PaymentService real, NetworkMonitor monitor, Db db, PaymentDao paymentDao,
                        SaleDao saleDao, OfflineTransactionCache cache, AppConfig config) {
        this.real = real;
        this.monitor = monitor;
        this.db = db;
        this.paymentDao = paymentDao;
        this.saleDao = saleDao;
        this.cache = cache;
        this.config = config;
    }

    @Override
    public PaymentResult pay(PaymentRequest request) {
        Payment payment = new Payment(request.getPaymentId(), request.getSaleId(),
                request.getStudentId(), request.getChannel(), request.getAmount());
        payment.markRequesting();

        if (!monitor.isOnline()) {
            return acceptOffline(request, payment, "NETWORK_DOWN", "网络已断开，交易按离线受理");
        }

        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<PaymentResult> future = pool.submit(() -> real.pay(request));
        try {
            PaymentResult result = future.get(config.getInt("payment.timeoutMs"), TimeUnit.MILLISECONDS);
            if (result.isSuccess()) {
                return commitSuccess(request, payment, result.getTxnNo());
            }
            if (result.isTransientFailure()) {
                return acceptOffline(request, payment, result.getErrorCode(), result.getErrorMsg());
            }
            String message = result.getErrorMsg() == null ? "支付未成功，请重试" : result.getErrorMsg();
            return settleFailure(request, payment, result.getErrorCode(), message);
        } catch (TimeoutException e) {
            future.cancel(true);
            return acceptOffline(request, payment, "TIMEOUT", "支付调用超时，结果未知，按离线受理");
        } catch (Exception e) {
            return acceptOffline(request, payment, "NETWORK_DOWN", "支付调用异常，按离线受理：" + e.getMessage());
        } finally {
            pool.shutdownNow();
        }
    }

    @Override
    public UploadResponse upload(String payloadJson) {
        return real.upload(payloadJson);
    }

    /** 在线成功：支付记录与订单状态同一事务提交，绝不允许"钱扣了订单没改" */
    private PaymentResult commitSuccess(PaymentRequest request, Payment payment, String txnNo) {
        db.inTransaction(() -> {
            payment.markSuccess(txnNo);
            paymentDao.insert(payment);
            request.getSale().markPaid();
            saleDao.updateStatus(request.getSale());
        });
        return PaymentResult.success(txnNo);
    }

    /** 明确失败或暂时不可用：只写一条 FAILED，订单退回待支付，允许换渠道重试 */
    private PaymentResult settleFailure(PaymentRequest request, Payment payment,
                                        String errorCode, String errorMsg) {
        Sale sale = request.getSale();
        db.inTransaction(() -> {
            payment.markFailed(errorCode, errorMsg);
            paymentDao.insert(payment);
            if (sale.getStatus() == SaleStatus.PAYING) {
                sale.backToPendingPayment();
                saleDao.updateStatus(sale);
            }
        });
        return PaymentResult.failed(errorCode, errorMsg);
    }

    /**
     * 离线受理：支付、订单、缓存三张表一个事务（设计文档 6.5 节）。
     * 只写支付不写缓存这笔钱追不回来；只写缓存不改订单学生拿票走了系统还挂着待支付。
     */
    private PaymentResult acceptOffline(PaymentRequest request, Payment payment,
                                        String errorCode, String errorMsg) {
        Sale sale = request.getSale();
        OfflineTransaction tx = cache.newTransaction(sale, payment);
        db.inTransaction(() -> {
            payment.markOfflineAccepted(errorCode);
            paymentDao.insert(payment);
            sale.markPaidOffline();
            saleDao.updateStatus(sale);
            cache.save(tx);
        });
        return PaymentResult.offlineAccepted(errorCode, errorMsg);
    }
}

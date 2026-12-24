package com.canteen.pos.payment;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SalesLineItem;
import com.canteen.pos.persistence.OfflineTxDao;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 离线交易缓存门面：负责三件事——把订单序列化成 payload、读写缓存表、算下次重试时间。
 * 界面和代理都不直接碰 OfflineTxDao，表的字段细节留在这一个类里（设计文档 4.8 节）。
 */
public class OfflineTransactionCache {

    private final OfflineTxDao dao;
    private final AppConfig config;
    private final ObjectMapper mapper = new ObjectMapper();

    public OfflineTransactionCache(OfflineTxDao dao, AppConfig config) {
        this.dao = dao;
        this.config = config;
    }

    /**
     * payload 用 Jackson 生成，不手写 JSON：菜名里有中文，手拼引号和转义迟早出错。
     * 上传端拿 sale_id 当幂等键，所以它必须出现在请求体里。
     */
    public String buildPayload(Sale sale, Payment payment) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("saleId", sale.getSaleId());
        root.put("stallId", sale.getStallId());
        root.put("cashierId", sale.getCashierId());
        root.put("saleTime", sale.getSaleTime().toString());
        root.put("totalAmount", sale.getTotal().toPlainString());
        root.put("itemCount", sale.getItemCount());
        root.put("channel", payment.getChannel().name());
        root.put("studentId", payment.getStudentId());

        List<Map<String, Object>> lines = new java.util.ArrayList<>();
        for (SalesLineItem item : sale.getLines()) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("lineNo", item.getLineNo());
            line.put("productId", item.getProductId());
            line.put("productName", item.getProductNameSnapshot());
            line.put("pricingMode", item.getPricingModeSnapshot().name());
            line.put("quantity", item.getQuantity().toPlainString());
            line.put("unitPrice", item.getEffectiveUnitPrice().toPlainString());
            line.put("subtotal", item.getSubtotal().toPlainString());
            line.put("manualWeight", item.isManualWeight());
            lines.add(line);
        }
        root.put("lines", lines);

        try {
            return mapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException("离线交易序列化失败：" + e.getMessage(), e);
        }
    }

    public OfflineTransaction newTransaction(Sale sale, Payment payment) {
        return new OfflineTransaction(sale.getSaleId(), payment.getPaymentId(), buildPayload(sale, payment));
    }

    public void save(OfflineTransaction tx) {
        dao.insert(tx);
    }

    public List<OfflineTransaction> listDue(LocalDateTime now, int limit) {
        return dao.listDue(now, limit);
    }

    public List<OfflineTransaction> listForView(int limit) {
        return dao.listForView(limit);
    }

    public int countPending() {
        return dao.countPending();
    }

    public int countFailed() {
        return dao.countFailed();
    }

    public int resetAllFailed() {
        return dao.resetAllFailed();
    }

    public List<String> findSyncedButSaleOffline() {
        return dao.findSyncedButSaleOffline();
    }

    public void update(OfflineTransaction tx) {
        dao.updateStatus(tx);
    }

    /**
     * 第 n 次失败后延迟 base * 2^(n-1) 秒，封顶 30 分钟（设计文档 8.6 节）。
     * base 默认 30 秒；演示时改成 2，十秒内能看完整个退避过程。
     */
    public LocalDateTime nextRetryAt(int retryCount) {
        long base = config.getInt("offline.retry.baseSeconds");
        long delay = base * (1L << Math.min(Math.max(retryCount - 1, 0), 6));
        delay = Math.min(delay, 1800);
        return LocalDateTime.now().plusSeconds(delay);
    }

    /** 下次重试还有多少秒，界面显示用；已到点或没设置返回 0 */
    public long secondsUntilRetry(OfflineTransaction tx) {
        if (tx.getNextRetryAt() == null) {
            return 0;
        }
        long seconds = java.time.Duration.between(LocalDateTime.now(), tx.getNextRetryAt()).getSeconds();
        return Math.max(seconds, 0);
    }
}

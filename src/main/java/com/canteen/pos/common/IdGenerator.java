package com.canteen.pos.common;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单号生成：订单号 20 位 = 14 位时间 + 2 位档口号 + 4 位流水；
 * 支付单号 24 位 = PAY + 14 位时间 + 7 位随机（设计文档 8.4 节）。
 */
public final class IdGenerator {

    private static final DateTimeFormatter FMT14 = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final AtomicInteger SEQ = new AtomicInteger(0);
    private static final SecureRandom RND = new SecureRandom();

    private IdGenerator() {
    }

    /**
     * 启动时调用一次：从当日最后一笔订单号取出流水，避免重启后从 0 重来撞主键。
     */
    public static void initFromDb(String lastSaleIdOfToday) {
        if (lastSaleIdOfToday == null || lastSaleIdOfToday.length() < 20) {
            SEQ.set(0);
            return;
        }
        try {
            SEQ.set(Integer.parseInt(lastSaleIdOfToday.substring(16)));
        } catch (NumberFormatException e) {
            SEQ.set(0);
        }
    }

    public static String nextSaleId(int stallNo) {
        int seq = SEQ.incrementAndGet() % 10000;
        return LocalDateTime.now().format(FMT14)
                + String.format("%02d", stallNo)
                + String.format("%04d", seq);
    }

    public static String nextPaymentId() {
        return "PAY" + LocalDateTime.now().format(FMT14)
                + String.format("%07d", RND.nextInt(10_000_000));
    }
}

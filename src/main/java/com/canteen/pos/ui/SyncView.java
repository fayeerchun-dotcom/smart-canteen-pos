package com.canteen.pos.ui;

import com.canteen.pos.common.Money;
import com.canteen.pos.payment.NetworkMonitor;
import com.canteen.pos.payment.OfflineTransaction;
import com.canteen.pos.payment.SyncService;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 同步状态界面（设计文档 7.5 节）：看队列、看最近上传日志、手动同步、重试失败项。
 * 只读为主，唯一会改数据的操作是"重试失败项"和"立即同步"。
 */
public final class SyncView {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final InputReader in;
    private final SyncService sync;
    private final NetworkMonitor monitor;

    public SyncView(InputReader in, SyncService sync, NetworkMonitor monitor) {
        this.in = in;
        this.sync = sync;
        this.monitor = monitor;
    }

    public void run() {
        while (true) {
            printStatus();
            String choice = in.readLine("操作（s 立即同步 / r 重试失败项 / b 返回）", "b");
            switch (choice.toLowerCase()) {
                case "s" -> manualSync();
                case "r" -> resetFailed();
                case "b" -> {
                    return;
                }
                default -> System.out.println("没有这个操作：" + choice);
            }
        }
    }

    private void printStatus() {
        List<OfflineTransaction> rows = sync.listForView(20);
        System.out.println();
        System.out.println(TextUtil.line('=', 76));
        System.out.println("同步状态　网络 " + (monitor.isOnline() ? "在线" : "断开")
                + "　待同步 " + sync.countPending() + " 条"
                + "　重试耗尽 " + sync.countFailed() + " 条");
        System.out.println(TextUtil.line('-', 76));
        if (rows.isEmpty()) {
            System.out.println("（没有离线交易）");
        } else {
            System.out.println(TextUtil.padRight("单号", 22)
                    + TextUtil.padRight("时间", 12)
                    + TextUtil.padLeft("金额", 8)
                    + "  " + TextUtil.padRight("渠道", 6)
                    + TextUtil.padRight("重试", 6)
                    + TextUtil.padRight("下次重试", 20)
                    + "状态");
            for (OfflineTransaction tx : rows) {
                System.out.println(TextUtil.padRight(tx.getSaleId(), 22)
                        + TextUtil.padRight(tx.getSaleTime() == null ? "-" : tx.getSaleTime().format(TIME_FMT), 12)
                        + TextUtil.padLeft(tx.getAmount() == null ? "-" : Money.display(tx.getAmount()), 8)
                        + "  " + TextUtil.padRight(tx.getChannel() == null ? "-" : tx.getChannel().label(), 6)
                        + TextUtil.padRight(String.valueOf(tx.getRetryCount()), 6)
                        + TextUtil.padRight(nextRetryText(tx), 20)
                        + tx.getSyncStatus().label());
                if (tx.getLastError() != null && tx.getSyncStatus() != OfflineTransaction.SyncStatus.SYNCED) {
                    System.out.println("    上次错误：" + tx.getLastError());
                }
            }
        }
        System.out.println(TextUtil.line('-', 76));
        System.out.println("最近上传日志：");
        List<String> logs = sync.recentLogs();
        if (logs.isEmpty()) {
            System.out.println("  （暂无）");
        } else {
            for (String line : logs) {
                System.out.println("  " + line);
            }
        }
    }

    private void manualSync() {
        if (!monitor.isOnline()) {
            System.out.println("网络已断开，等网络恢复后会自动同步。");
            return;
        }
        int count = sync.tick();
        if (count == 0) {
            System.out.println("本次没有需要上传或上传失败的交易，稍后再看状态。");
        } else {
            System.out.println("已同步 " + count + " 条。");
        }
    }

    private void resetFailed() {
        int count = sync.resetFailed();
        if (count == 0) {
            System.out.println("没有重试耗尽的交易。");
        } else {
            System.out.println("已把 " + count + " 条拉回队列，等下一次同步。");
        }
    }

    private String nextRetryText(OfflineTransaction tx) {
        if (tx.getSyncStatus() == OfflineTransaction.SyncStatus.SYNCED) {
            return "-";
        }
        if (tx.getNextRetryAt() == null) {
            return "-";
        }
        long seconds = sync.cache().secondsUntilRetry(tx);
        if (seconds <= 0) {
            return "已到点";
        }
        return tx.getNextRetryAt().format(TIME_FMT) + "（" + seconds + "s）";
    }
}

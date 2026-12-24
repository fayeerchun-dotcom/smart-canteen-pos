package com.canteen.pos.payment;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.common.BizException;
import com.canteen.pos.domain.PaymentStatus;
import com.canteen.pos.domain.SaleStatus;
import com.canteen.pos.persistence.Db;
import com.canteen.pos.persistence.OfflineTxDao;
import com.canteen.pos.persistence.PaymentDao;
import com.canteen.pos.persistence.SaleDao;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 后台同步线程：定时探测网络 → 取到期的待同步交易 → 逐条上传 → 按结果改状态。
 * 单线程、独立数据库连接，不与收银线程抢连接（设计文档 5.6 节）。
 *
 * 三条硬规则：按创建时间顺序传；失败按指数退避排下次；以 sale_id 为幂等键，
 * 服务端返回 1001（重复交易）必须当成功，否则"已入库但本地一直重试"会死循环。
 */
public class SyncService {

    private static final DateTimeFormatter LOG_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final AppConfig config;
    private final NetworkMonitor monitor;
    private final PaymentService platform;
    private final Db db;
    private final OfflineTxDao txDao;
    private final PaymentDao paymentDao;
    private final SaleDao saleDao;
    private final OfflineTransactionCache cache;
    private final List<String> logs = Collections.synchronizedList(new ArrayList<>());

    private volatile boolean running;
    private Thread worker;

    public SyncService(AppConfig config, NetworkMonitor monitor, PaymentService platform, Db db,
                       OfflineTxDao txDao, PaymentDao paymentDao, SaleDao saleDao) {
        this.config = config;
        this.monitor = monitor;
        this.platform = platform;
        this.db = db;
        this.txDao = txDao;
        this.paymentDao = paymentDao;
        this.saleDao = saleDao;
        this.cache = new OfflineTransactionCache(txDao, config);
    }

    public void start() {
        if (running) {
            return;
        }
        reconcileOnStartup();
        running = true;
        worker = new Thread(this::loop, "offline-sync");
        worker.setDaemon(true);
        worker.start();
        log("同步线程已启动，间隔 " + config.getInt("sync.intervalSeconds") + " 秒");
    }

    public void stop() {
        running = false;
        if (worker != null) {
            worker.interrupt();
        }
    }

    private void loop() {
        long intervalMs = Math.max(config.getInt("sync.intervalSeconds"), 1) * 1000L;
        while (running) {
            try {
                Thread.sleep(intervalMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            try {
                tick();
            } catch (RuntimeException e) {
                log("同步异常：" + shortMsg(e.getMessage()));
            }
        }
    }

    /** 一次同步，返回本次成功（含重复交易）的条数；界面"立即同步"也调它 */
    public int tick() {
        if (!monitor.isOnline()) {
            return 0;
        }
        List<OfflineTransaction> due = txDao.listDue(LocalDateTime.now(), 20);
        int ok = 0;
        for (OfflineTransaction tx : due) {
            if (!monitor.isOnline()) {
                break;
            }
            tx.markSyncing();
            txDao.updateStatus(tx);
            try {
                UploadResponse resp = platform.upload(tx.getPayloadJson());
                if (resp.isAccepted()) {
                    complete(tx, resp);
                    ok++;
                } else {
                    fail(tx, resp.getCode() + " " + resp.getMessage());
                }
            } catch (RuntimeException e) {
                fail(tx, shortMsg(e.getMessage()));
            }
        }
        if (ok > 0) {
            log("已同步 " + ok + " 条");
        }
        return ok;
    }

    /** 成功：缓存、支付、订单三处一起改，订单从 PAID_OFFLINE 到 SYNCED */
    private void complete(OfflineTransaction tx, UploadResponse resp) {
        db.inTransaction(() -> {
            tx.markSynced(LocalDateTime.now());
            txDao.updateStatus(tx);
            paymentDao.updateStatusById(tx.getPaymentId(), PaymentStatus.UPLOADED, null);
            saleDao.updateStatusById(tx.getSaleId(), SaleStatus.SYNCED);
        });
        String note = resp.getCode() == 1001 ? "重复交易，按成功处理" : "上传成功";
        log(tx.getSaleId() + " " + note);
    }

    /** 失败：重试 +1，按 30 秒 × 2^(n-1) 排下次；到 maxRetry 置 FAILED 等管理员 */
    private void fail(OfflineTransaction tx, String error) {
        int retry = tx.getRetryCount() + 1;
        int maxRetry = config.getInt("offline.maxRetry");
        LocalDateTime next = retry >= maxRetry ? null : cache.nextRetryAt(retry);
        db.inTransaction(() -> {
            tx.markRetry(retry, next, shortMsg(error));
            txDao.updateStatus(tx);
        });
        if (next == null) {
            log(tx.getSaleId() + " 重试耗尽，标记 FAILED：" + shortMsg(error));
        } else {
            long waitMs = java.time.Duration.between(LocalDateTime.now(), next).toMillis();
            long wait = waitMs <= 0 ? 0 : (long) Math.ceil(waitMs / 1000.0);
            log(tx.getSaleId() + " 第 " + retry + " 次失败，" + wait + " 秒后重试：" + shortMsg(error));
        }
    }

    /**
     * 启动自检（设计文档 6.6 节）：
     * 1) 卡在 SYNCING 的记录拉回 PENDING；
     * 2) 缓存 SYNCED 但订单还 PAID_OFFLINE，以缓存为准补状态。
     */
    private void reconcileOnStartup() {
        try {
            int stale = txDao.resetStaleSyncing();
            if (stale > 0) {
                log("自检： " + stale + " 条上传中记录已拉回待同步");
            }
            for (String saleId : txDao.findSyncedButSaleOffline()) {
                db.inTransaction(() -> saleDao.updateStatusById(saleId, SaleStatus.SYNCED));
                log("自检：订单 " + saleId + " 缓存已同步，补写 SYNCED 状态");
            }
        } catch (BizException e) {
            log("自检失败：" + e.getMessage());
        } catch (RuntimeException e) {
            log("自检失败：" + shortMsg(e.getMessage()));
        }
    }

    public int countPending() {
        return txDao.countPending();
    }

    public int countFailed() {
        return txDao.countFailed();
    }

    public int resetFailed() {
        return txDao.resetAllFailed();
    }

    public List<OfflineTransaction> listForView(int limit) {
        return txDao.listForView(limit);
    }

    public OfflineTransactionCache cache() {
        return cache;
    }

    /** 只留最近 20 条，界面展示最近几次上传的结果 */
    public List<String> recentLogs() {
        synchronized (logs) {
            return List.copyOf(logs);
        }
    }

    private void log(String message) {
        String line = LocalDateTime.now().format(LOG_FMT) + "  " + message;
        logs.add(line);
        synchronized (logs) {
            while (logs.size() > 20) {
                logs.remove(0);
            }
        }
    }

    private static String shortMsg(String message) {
        if (message == null) {
            return "未知错误";
        }
        return message.length() > 120 ? message.substring(0, 120) + "…" : message;
    }
}

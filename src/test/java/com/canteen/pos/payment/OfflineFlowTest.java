package com.canteen.pos.payment;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.common.TextPad;
import com.canteen.pos.domain.Channel;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.PaymentStatus;
import com.canteen.pos.domain.PricingMode;
import com.canteen.pos.domain.ProductDescription;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SaleStatus;
import com.canteen.pos.domain.SalesLineItem;
import com.canteen.pos.domain.StudentAccount;
import com.canteen.pos.persistence.Db;
import com.canteen.pos.persistence.OfflineTxDao;
import com.canteen.pos.persistence.PaymentDao;
import com.canteen.pos.persistence.ProductDao;
import com.canteen.pos.persistence.SaleDao;
import com.canteen.pos.persistence.SeedData;
import com.canteen.pos.persistence.StudentDao;
import com.canteen.pos.receipt.ReceiptFormatter;
import com.canteen.pos.receipt.StandardReceiptAdapter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 迭代 3 的验收点：离线三表同事务、指数退避、1001 幂等、票面离线标识。
 * 每个用例用独立的临时库，互不影响。
 */
class OfflineFlowTest {

    @TempDir
    Path tmp;

    private Path configFile;
    private Db db;
    private SaleDao saleDao;
    private PaymentDao paymentDao;
    private OfflineTxDao offlineTxDao;
    private OfflineTransactionCache cache;
    private AppConfig config;

    @BeforeEach
    void setUp() throws IOException {
        configFile = tmp.resolve("config.properties");
        rewriteConfig(true, "SUCCESS", 10, 30);
        config = AppConfig.load(configFile.toString());
        db = new Db(tmp.resolve("pos.db").toString());
        db.initSchema();
        new SeedData(db).seedStallsIfEmpty();
        new SeedData(db).seedUsersIfEmpty();
        ProductDao productDao = new ProductDao(db);
        productDao.insert(product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION),
                "2026-11-23 22:00:00");
        productDao.insert(product("P0003", "红烧排骨", "6.00", PricingMode.WEIGHT),
                "2026-11-23 22:00:00");
        // PAYMENT.student_id 外键指向 STUDENT_ACCOUNT，先把测试学号写进缓存
        new StudentDao(db).upsertCache(new StudentAccount("9900000000001", "测试学生",
                "OPENID_TEST_0001", StudentAccount.BindStatus.BOUND, LocalDateTime.now()));
        saleDao = new SaleDao(db);
        paymentDao = new PaymentDao(db);
        offlineTxDao = new OfflineTxDao(db);
        cache = new OfflineTransactionCache(offlineTxDao, config);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private void rewriteConfig(boolean online, String syncMode, int maxRetry, int baseSeconds)
            throws IOException {
        String text = String.join("\n",
                "stall.id = 1",
                "stall.no = 01",
                "db.path = " + tmp.resolve("pos.db"),
                "data.products = " + tmp.resolve("products.json"),
                "receipt.dir = " + tmp.resolve("receipts"),
                "network.online = " + online,
                "payment.timeoutMs = 3000",
                "payment.mock.mode = SUCCESS",
                "offline.maxRetry = " + maxRetry,
                "offline.retry.baseSeconds = " + baseSeconds,
                "sync.intervalSeconds = 3",
                "sync.mock.mode = " + syncMode,
                "auth.cacheHours = 24",
                "auth.mock.mode = NORMAL",
                "log.level = INFO",
                "");
        Files.writeString(configFile, text, StandardCharsets.UTF_8);
    }

    private ProductDescription product(String id, String name, String price, PricingMode mode) {
        return new ProductDescription(id, 1, name, mode, new BigDecimal(price), new BigDecimal("0.5"), true);
    }

    /** 造一张 23.80 的待支付订单：1 份宫保鸡丁 + 230 克排骨 */
    private Sale newPendingSale(String saleId) {
        Sale sale = new Sale(saleId, 1, 1);
        sale.addLineItem(product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION), BigDecimal.ONE, false);
        sale.addLineItem(product("P0003", "红烧排骨", "6.00", PricingMode.WEIGHT),
                new BigDecimal("230"), false);
        sale.complete();
        saleDao.insert(sale);
        for (SalesLineItem line : sale.getLines()) {
            saleDao.insertLineItem(sale, line);
        }
        sale.markPaying();
        saleDao.updateStatus(sale);
        return sale;
    }

    private PaymentProxy proxy() {
        return new PaymentProxy(new MockPaymentService(config), new NetworkMonitor(config), db,
                paymentDao, saleDao, cache, config);
    }

    private PaymentRequest request(Sale sale, String paymentId) {
        return new PaymentRequest(paymentId, sale, Channel.WECHAT, "9900000000001", sale.getTotal());
    }

    @Test
    void 断网时三表同事务_订单变离线待同步且缓存一条() throws IOException {
        rewriteConfig(false, "SUCCESS", 10, 30);
        Sale sale = newPendingSale("20261123230000010001");

        PaymentResult result = proxy().pay(request(sale, "PAY20261123230000010001"));

        assertTrue(result.isOfflineAccepted(), "断网必须走离线受理，不能报失败");
        assertEquals(SaleStatus.PAID_OFFLINE, saleDao.findById(sale.getSaleId()).getStatus());
        assertEquals(PaymentStatus.OFFLINE_ACCEPTED,
                paymentDao.findBySaleId(sale.getSaleId()).getStatus());
        assertEquals(1, offlineTxDao.countPending());
        assertEquals(1, paymentDao.countActive(sale.getSaleId()), "一单只允许一条有效支付");

        String payload = offlineTxDao.listForView(1).get(0).getPayloadJson();
        assertTrue(payload.contains(sale.getSaleId()), "payload 必须带幂等键 sale_id");
        assertTrue(payload.contains("宫保鸡丁"), "中文菜名要能正确序列化，不能漏转义");
        assertTrue(payload.contains("230"));
    }

    @Test
    void 网络恢复后同步成功_缓存清零订单转已同步() throws IOException {
        rewriteConfig(false, "SUCCESS", 10, 30);
        Sale sale = newPendingSale("20261123230000010002");
        proxy().pay(request(sale, "PAY20261123230000010002"));

        rewriteConfig(true, "SUCCESS", 10, 30);
        Db syncDb = new Db(tmp.resolve("pos.db").toString());
        SyncService sync = new SyncService(config, new NetworkMonitor(config),
                new MockPaymentService(config), syncDb,
                new OfflineTxDao(syncDb), new PaymentDao(syncDb), new SaleDao(syncDb));

        assertEquals(1, sync.tick());

        assertEquals(SaleStatus.SYNCED, saleDao.findById(sale.getSaleId()).getStatus());
        assertEquals(PaymentStatus.UPLOADED, paymentDao.findBySaleId(sale.getSaleId()).getStatus());
        assertEquals(0, offlineTxDao.countPending());
        assertEquals(1, db.count("OFFLINE_TRANSACTION"), "同步成功不能产生第二条缓存");
        syncDb.close();
    }

    @Test
    void 服务端返回1001重复交易_按成功处理() throws IOException {
        rewriteConfig(false, "DUPLICATE", 10, 30);
        Sale sale = newPendingSale("20261123230000010003");
        proxy().pay(request(sale, "PAY20261123230000010003"));
        rewriteConfig(true, "DUPLICATE", 10, 30);

        Db syncDb = new Db(tmp.resolve("pos.db").toString());
        SyncService sync = new SyncService(config, new NetworkMonitor(config),
                new MockPaymentService(config), syncDb,
                new OfflineTxDao(syncDb), new PaymentDao(syncDb), new SaleDao(syncDb));

        assertEquals(1, sync.tick(), "1001 要当成功，否则会一直重试");
        assertEquals(SaleStatus.SYNCED, saleDao.findById(sale.getSaleId()).getStatus());
        syncDb.close();
    }

    @Test
    void 上传失败按退避重试_次数耗尽标记失败() throws IOException {
        rewriteConfig(false, "FAIL", 2, 0);
        Sale sale = newPendingSale("20261123230000010004");
        proxy().pay(request(sale, "PAY20261123230000010004"));
        rewriteConfig(true, "FAIL", 2, 0);

        Db syncDb = new Db(tmp.resolve("pos.db").toString());
        SyncService sync = new SyncService(config, new NetworkMonitor(config),
                new MockPaymentService(config), syncDb,
                new OfflineTxDao(syncDb), new PaymentDao(syncDb), new SaleDao(syncDb));

        sync.tick();
        assertEquals(1, offlineTxDao.listForView(1).get(0).getRetryCount());
        assertEquals(OfflineTransaction.SyncStatus.PENDING,
                offlineTxDao.listForView(1).get(0).getSyncStatus());
        assertNotNull(offlineTxDao.listForView(1).get(0).getLastError());

        sync.tick();
        OfflineTransaction tx = offlineTxDao.listForView(1).get(0);
        assertEquals(2, tx.getRetryCount());
        assertEquals(OfflineTransaction.SyncStatus.FAILED, tx.getSyncStatus());
        assertEquals(1, sync.countFailed());
        assertNull(tx.getNextRetryAt());
        assertEquals(SaleStatus.PAID_OFFLINE, saleDao.findById(sale.getSaleId()).getStatus());
        syncDb.close();
    }

    @Test
    void 退避间隔按30秒起步翻倍且封顶半小时() throws IOException {
        rewriteConfig(true, "SUCCESS", 10, 30);
        int[] expect = {30, 60, 120, 240, 480, 960, 1800, 1800};
        for (int n = 1; n <= expect.length; n++) {
            long seconds = Duration.between(LocalDateTime.now(), cache.nextRetryAt(n)).getSeconds();
            assertTrue(Math.abs(seconds - expect[n - 1]) <= 2,
                    "第 " + n + " 次失败应等 " + expect[n - 1] + " 秒，实际 " + seconds);
        }
    }

    @Test
    void 缓存标记已同步但订单仍是离线_启动自检补状态() throws IOException {
        rewriteConfig(false, "SUCCESS", 10, 30);
        Sale sale = newPendingSale("20261123230000010005");
        proxy().pay(request(sale, "PAY20261123230000010005"));

        // 人为制造不一致：缓存改了 SYNCED，订单没改（模拟上次写到一半断电）
        OfflineTransaction tx = offlineTxDao.listForView(1).get(0);
        tx.markSynced(LocalDateTime.now());
        offlineTxDao.updateStatus(tx);
        assertEquals(SaleStatus.PAID_OFFLINE, saleDao.findById(sale.getSaleId()).getStatus());

        Db syncDb = new Db(tmp.resolve("pos.db").toString());
        SyncService sync = new SyncService(config, new NetworkMonitor(config),
                new MockPaymentService(config), syncDb,
                new OfflineTxDao(syncDb), new PaymentDao(syncDb), new SaleDao(syncDb));
        sync.start();
        sync.stop();

        assertEquals(SaleStatus.SYNCED, saleDao.findById(sale.getSaleId()).getStatus());
        syncDb.close();
    }

    @Test
    void 离线票面标注稍后扣款且不超宽() {
        Sale sale = new Sale("20261123230000010006", 1, 1);
        sale.addLineItem(product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION), BigDecimal.ONE, false);
        Payment payment = Payment.restore("PAY20261123230000010006", sale.getSaleId(), "9900000000001",
                Channel.WECHAT, sale.getTotal(), LocalDateTime.now(), PaymentStatus.OFFLINE_ACCEPTED,
                null, "NETWORK_DOWN", null, LocalDateTime.now());

        ReceiptFormatter formatter = new StandardReceiptAdapter("第一食堂 自选打菜");
        String text = formatter.format(sale, payment);

        assertTrue(text.contains("离线交易，稍后扣款"));
        assertFalse(text.contains("流水号"), "离线受理还没有第三方流水号，不能凭空印一个");
        for (String line : text.split("\n")) {
            assertFalse(TextPad.width(line) > 34, "这一行超出 34 格宽：" + line);
        }
    }
}

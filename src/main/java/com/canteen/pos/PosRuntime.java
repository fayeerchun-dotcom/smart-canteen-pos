package com.canteen.pos;

import com.canteen.pos.auth.CampusAuthService;
import com.canteen.pos.auth.MockCampusAuthService;
import com.canteen.pos.common.AppConfig;
import com.canteen.pos.common.IdGenerator;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.PriceRuleMatcher;
import com.canteen.pos.domain.ProductCatalog;
import com.canteen.pos.domain.ReceiptStyle;
import com.canteen.pos.domain.SystemUser;
import com.canteen.pos.payment.MockPaymentService;
import com.canteen.pos.payment.NetworkMonitor;
import com.canteen.pos.payment.OfflineTransactionCache;
import com.canteen.pos.payment.PaymentProxy;
import com.canteen.pos.payment.PaymentService;
import com.canteen.pos.payment.SyncService;
import com.canteen.pos.persistence.Db;
import com.canteen.pos.persistence.OfflineTxDao;
import com.canteen.pos.persistence.PaymentDao;
import com.canteen.pos.persistence.PriceRuleDao;
import com.canteen.pos.persistence.ProductDao;
import com.canteen.pos.persistence.ReceiptDao;
import com.canteen.pos.persistence.SaleDao;
import com.canteen.pos.persistence.SeedData;
import com.canteen.pos.persistence.StallDao;
import com.canteen.pos.persistence.StudentDao;
import com.canteen.pos.persistence.UserDao;
import com.canteen.pos.receipt.FileReceiptPrinter;
import com.canteen.pos.receipt.ReceiptFormatter;
import com.canteen.pos.receipt.ReceiptPrinter;
import com.canteen.pos.receipt.ReceiptStyleFactory;

import java.time.LocalDate;

/**
 * 运行时装配：建库 → 种子数据 → DAO / 目录 / 规则 → 支付与同步 → 登录后建 Register。
 * 控制台（App）与 Swing 界面（SwingApp）共用这一份装配，保证两条入口行为一致。
 * 生命周期：open() 之后必须 close()，同步线程与两个数据库连接都在这里关。
 */
public final class PosRuntime implements AutoCloseable {

    private final AppConfig config;
    private final Db db;
    private final ProductDao productDao;
    private final SaleDao saleDao;
    private final PaymentDao paymentDao;
    private final ReceiptDao receiptDao;
    private final PriceRuleDao ruleDao;
    private final StallDao stallDao;
    private final UserDao userDao;
    private final ProductCatalog catalog;
    private final PriceRuleMatcher matcher;
    private final NetworkMonitor monitor;
    private final PaymentProxy paymentService;
    private final CampusAuthService authService;
    private final ReceiptPrinter printer;
    private final Db syncDb;
    private final SyncService sync;

    private PosRuntime(AppConfig config, Db db, Db syncDb) {
        this.config = config;
        this.db = db;
        this.syncDb = syncDb;
        int stallId = config.getInt("stall.id");

        productDao = new ProductDao(db);
        saleDao = new SaleDao(db);
        paymentDao = new PaymentDao(db);
        receiptDao = new ReceiptDao(db);
        ruleDao = new PriceRuleDao(db);
        stallDao = new StallDao(db);
        userDao = new UserDao(db);

        catalog = new ProductCatalog();
        catalog.load(productDao.findByStallAndOnSale(stallId));

        matcher = new PriceRuleMatcher();
        matcher.reload(ruleDao.findEnabled(stallId, LocalDate.now()));

        IdGenerator.initFromDb(saleDao.findLastSaleIdOfDay(LocalDate.now()));

        PaymentService mockPayment = new MockPaymentService(config);
        monitor = new NetworkMonitor(config);
        OfflineTxDao offlineTxDao = new OfflineTxDao(db);
        OfflineTransactionCache cache = new OfflineTransactionCache(offlineTxDao, config);
        paymentService = new PaymentProxy(mockPayment, monitor, db, paymentDao, saleDao, cache, config);
        authService = new MockCampusAuthService(new StudentDao(db), config);
        printer = new FileReceiptPrinter(config.get("receipt.dir"));

        sync = new SyncService(config, monitor, mockPayment, syncDb,
                new OfflineTxDao(syncDb), new PaymentDao(syncDb), new SaleDao(syncDb));
    }

    /** 建表、导种子、装配依赖并启动同步线程；失败时关掉已开的连接再抛 */
    public static PosRuntime open(AppConfig config) throws Exception {
        Db db = new Db(config.get("db.path"));
        Db syncDb = new Db(config.get("db.path"));
        try {
            db.initSchema();
            SeedData seed = new SeedData(db);
            seed.seedStallsIfEmpty();
            seed.importProductsIfEmpty(config.get("data.products"));
            seed.seedUsersIfEmpty();

            PosRuntime runtime = new PosRuntime(config, db, syncDb);
            runtime.sync.start();
            return runtime;
        } catch (Exception e) {
            syncDb.close();
            db.close();
            throw e;
        }
    }

    /** 登录后建 Register：档口样式与收银员编号都来自这次登录 */
    public Register createRegister(SystemUser user) {
        int stallId = config.getInt("stall.id");
        ReceiptStyle style = stallDao.findStyle(stallId);
        String headerText = stallDao.findHeaderText(stallId);
        ReceiptFormatter formatter = ReceiptStyleFactory.create(style, headerText);
        return new Register(catalog, saleDao, paymentService, paymentDao, authService, formatter,
                printer, receiptDao, matcher, ruleDao, productDao,
                stallId, config.getInt("stall.no"), user.getUserId(), style);
    }

    public String readyText() {
        int stallId = config.getInt("stall.id");
        return "档口 " + config.get("stall.no")
                + "，本档口菜品 " + catalog.size() + " 条，"
                + "规则 " + ruleDao.findEnabled(stallId, LocalDate.now()).size() + " 条，"
                + "今日订单 " + saleDao.findRecent(1000).size() + " 单，"
                + "待同步 " + sync.countPending() + " 条";
    }

    @Override
    public void close() {
        sync.stop();
        syncDb.close();
        db.close();
    }

    public AppConfig config() {
        return config;
    }

    public SaleDao saleDao() {
        return saleDao;
    }

    public PaymentDao paymentDao() {
        return paymentDao;
    }

    public ReceiptDao receiptDao() {
        return receiptDao;
    }

    public PriceRuleDao ruleDao() {
        return ruleDao;
    }

    public ProductDao productDao() {
        return productDao;
    }

    public StallDao stallDao() {
        return stallDao;
    }

    public UserDao userDao() {
        return userDao;
    }

    public ProductCatalog catalog() {
        return catalog;
    }

    public SyncService sync() {
        return sync;
    }

    public NetworkMonitor monitor() {
        return monitor;
    }
}

package com.canteen.pos.ui;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.common.BizException;
import com.canteen.pos.common.Money;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SaleStatus;
import com.canteen.pos.domain.SalesLineItem;
import com.canteen.pos.domain.SystemUser;
import com.canteen.pos.payment.NetworkMonitor;
import com.canteen.pos.payment.SyncService;
import com.canteen.pos.persistence.PaymentDao;
import com.canteen.pos.persistence.PriceRuleDao;
import com.canteen.pos.persistence.ProductDao;
import com.canteen.pos.persistence.SaleDao;
import com.canteen.pos.persistence.StallDao;

import java.time.format.DateTimeFormatter;

/**
 * 主菜单调度与统一异常边界（设计文档 7.1 节）。
 * 权限判断放在各功能入口方法里：收银员即使强行输入菜单号也会被拒绝，不只靠藏菜单。
 */
public final class ConsoleApp {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final AppConfig config;
    private final Register register;
    private final SaleDao saleDao;
    private final PaymentDao paymentDao;
    private final ProductDao productDao;
    private final PriceRuleDao ruleDao;
    private final StallDao stallDao;
    private final SyncService sync;
    private final NetworkMonitor monitor;
    private final SystemUser user;
    private final InputReader in;

    public ConsoleApp(AppConfig config, Register register, SaleDao saleDao, PaymentDao paymentDao,
                      ProductDao productDao, PriceRuleDao ruleDao, StallDao stallDao,
                      SyncService sync, NetworkMonitor monitor, SystemUser user, InputReader in) {
        this.config = config;
        this.register = register;
        this.saleDao = saleDao;
        this.paymentDao = paymentDao;
        this.productDao = productDao;
        this.ruleDao = ruleDao;
        this.stallDao = stallDao;
        this.sync = sync;
        this.monitor = monitor;
        this.user = user;
        this.in = in;
    }

    public void start() {
        while (true) {
            printMenu();
            String choice;
            try {
                choice = in.readLine("请选择");
            } catch (InputClosedException e) {
                System.out.println();
                System.out.println("输入结束，退出。");
                sync.stop();
                return;
            }
            try {
                switch (choice) {
                    case "1" -> startCheckout();
                    case "2" -> new QueryView(in, saleDao, paymentDao, register).run();
                    case "3" -> catalogAdmin();
                    case "4" -> ruleAdmin();
                    case "5" -> stallAdmin();
                    case "6" -> syncStatus();
                    case "7" -> new SummaryView(in, saleDao, sync).run();
                    case "0" -> {
                        sync.stop();
                        System.out.println("已退出，数据已保存。");
                        return;
                    }
                    default -> System.out.println("没有这个菜单项：" + choice);
                }
            } catch (BizException e) {
                System.out.println("提示：" + e.getMessage());
            } catch (InputClosedException e) {
                System.out.println();
                System.out.println("输入结束，退出。");
                sync.stop();
                return;
            } catch (Exception e) {
                System.out.println("操作失败：" + e.getMessage() + "（详情见日志）");
                e.printStackTrace(System.err);
            }
        }
    }

    private void printMenu() {
        System.out.println();
        System.out.println("=== 智慧食堂 结算终端　档口 " + config.get("stall.no")
                + "　" + user.getUsername() + "（" + user.getRole().label() + "）"
                + "　网络 " + (monitor.isOnline() ? "在线" : "断开")
                + "　待同步 " + sync.countPending() + " 条 ===");
        System.out.println("1  新建订单");
        System.out.println("2  交易查询");
        System.out.println("3  菜品管理　　" + lock(user.getRole().canManageCatalog()));
        System.out.println("4  计价规则　　" + lock(user.getRole().canManageRules()));
        System.out.println("5  档口与票据　" + lock(user.getRole().canManageRules()));
        System.out.println("6  同步状态　　" + lock(user.getRole().canRetrySync()));
        System.out.println("7  当日汇总");
        System.out.println("0  退出");
    }

    private String lock(boolean allowed) {
        return allowed ? "" : "（无权限）";
    }

    private void startCheckout() {
        Sale sale = register.getCurrentSale();
        if (sale == null) {
            sale = register.makeNewSale();
            System.out.println();
            System.out.println("新订单已建立：" + sale.getSaleId());
        }
        boolean online = monitor.isOnline();
        if (sale.getStatus() == SaleStatus.IN_PROGRESS) {
            new CheckoutView(in, register, online).run();
        }
        Sale pending = register.getCurrentSale();
        if (pending != null && pending.getStatus() == SaleStatus.PENDING_PAYMENT) {
            new PaymentView(in, register, monitor.isOnline()).run();
        }
    }

    private void catalogAdmin() {
        requireRole(user.getRole().canManageCatalog(), "菜品管理");
        new CatalogAdminView(in, productDao, register, config.getInt("stall.id")).run();
    }

    private void ruleAdmin() {
        requireRole(user.getRole().canManageRules(), "计价规则维护");
        new RuleAdminView(in, ruleDao, register, config.getInt("stall.id")).run();
    }

    private void stallAdmin() {
        requireRole(user.getRole().canManageRules(), "档口与票据配置");
        new StallAdminView(in, stallDao, register, config.getInt("stall.id")).run();
    }

    private void syncStatus() {
        requireRole(user.getRole().canRetrySync(), "同步状态与手动重试");
        new SyncView(in, sync, monitor).run();
    }

    private void requireRole(boolean allowed, String action) {
        if (!allowed) {
            throw new BizException("当前角色是" + user.getRole().label() + "，无权进行「" + action + "」");
        }
    }

    /** 保留给旧菜单用的最近订单打印，查询界面已替代它 */
    private void showRecent() {
        var sales = saleDao.findRecent(5);
        if (sales.isEmpty()) {
            System.out.println("还没有订单。");
            return;
        }
        System.out.println();
        System.out.println(TextUtil.line('=', 78));
        for (Sale sale : sales) {
            System.out.println(sale.getSaleId()
                    + "  " + sale.getSaleTime().format(TIME_FMT)
                    + "  " + TextUtil.padRight(sale.getStatus().label(), 10)
                    + "  " + sale.getItemCount() + " 行"
                    + "  应付 " + Money.display(sale.getTotal())
                    + (sale.getCancelReason() == null ? "" : "  原因：" + sale.getCancelReason()));
            for (SalesLineItem line : sale.getLines()) {
                System.out.println("    " + line.getLineNo() + ". "
                        + TextUtil.padRight(line.getProductNameSnapshot(), 14)
                        + TextUtil.padRight(line.quantityText(), 10)
                        + TextUtil.padLeft(Money.display(line.getEffectiveUnitPrice()), 10)
                        + TextUtil.padLeft(Money.display(line.getSubtotal()), 10));
            }
        }
        System.out.println(TextUtil.line('=', 78));
    }
}

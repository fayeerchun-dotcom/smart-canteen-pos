package com.canteen.pos.controller;

import com.canteen.pos.auth.CampusAuthService;
import com.canteen.pos.common.BizException;
import com.canteen.pos.common.IdGenerator;
import com.canteen.pos.domain.Channel;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.PriceRule;
import com.canteen.pos.domain.PriceRuleMatcher;
import com.canteen.pos.domain.ProductCatalog;
import com.canteen.pos.domain.ProductDescription;
import com.canteen.pos.domain.ReceiptStyle;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SaleStatus;
import com.canteen.pos.domain.SalesLineItem;
import com.canteen.pos.domain.StudentAccount;
import com.canteen.pos.payment.PaymentRequest;
import com.canteen.pos.payment.PaymentResult;
import com.canteen.pos.payment.PaymentService;
import com.canteen.pos.persistence.PaymentDao;
import com.canteen.pos.persistence.PriceRuleDao;
import com.canteen.pos.persistence.ProductDao;
import com.canteen.pos.persistence.ReceiptDao;
import com.canteen.pos.persistence.SaleDao;
import com.canteen.pos.receipt.ReceiptFormatter;
import com.canteen.pos.receipt.ReceiptPrinter;
import com.canteen.pos.receipt.ReceiptStyleFactory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 系统操作控制器：界面把操作交给它，它调用领域对象算，再调 DAO 落盘。
 * 本身不计算、不读写文件、不碰界面（设计文档 4.2 节）。
 */
public class Register {

    private final ProductCatalog catalog;
    private final SaleDao saleDao;
    private final PaymentService paymentService;
    private final PaymentDao paymentDao;
    private final CampusAuthService authService;
    private final ReceiptPrinter printer;
    private final ReceiptDao receiptDao;
    private final PriceRuleMatcher matcher;
    private final PriceRuleDao ruleDao;
    private final ProductDao productDao;
    private final int stallId;
    private final int stallNo;
    private final int cashierId;

    private ReceiptFormatter formatter;
    private ReceiptStyle style;

    /** 当前未完成订单，同一时刻最多一个 */
    private Sale currentSale;

    public Register(ProductCatalog catalog, SaleDao saleDao, PaymentService paymentService,
                    PaymentDao paymentDao, CampusAuthService authService, ReceiptFormatter formatter,
                    ReceiptPrinter printer, ReceiptDao receiptDao, PriceRuleMatcher matcher,
                    PriceRuleDao ruleDao, ProductDao productDao,
                    int stallId, int stallNo, int cashierId, ReceiptStyle style) {
        this.catalog = catalog;
        this.saleDao = saleDao;
        this.paymentService = paymentService;
        this.paymentDao = paymentDao;
        this.authService = authService;
        this.formatter = formatter;
        this.printer = printer;
        this.receiptDao = receiptDao;
        this.matcher = matcher;
        this.ruleDao = ruleDao;
        this.productDao = productDao;
        this.stallId = stallId;
        this.stallNo = stallNo;
        this.cashierId = cashierId;
        this.style = style;
    }

    public Sale makeNewSale() {
        if (currentSale != null) {
            throw new BizException("存在未完成订单，请先结账或取消");
        }
        currentSale = new Sale(IdGenerator.nextSaleId(stallNo), stallId, cashierId);
        saleDao.insert(currentSale);
        return currentSale;
    }

    public ProductDescription findProduct(String productId) {
        return catalog.get(productId);
    }

    /**
     * 录入一行：先由匹配器找当前时刻生效的唯一规则，再把实际单价连同规则编号交给 Sale。
     * 冲突时匹配器抛 BizException，这里不吞，界面会原样显示规则编号。
     */
    public SalesLineItem enterItem(String productId, BigDecimal quantity, boolean manualWeight) {
        requireSale();
        ProductDescription product = catalog.get(productId);
        PriceRule rule = matcher.match(product, LocalDateTime.now());
        int countBefore = currentSale.getItemCount();
        SalesLineItem line = currentSale.addLineItem(product, quantity, manualWeight, rule);
        if (currentSale.getItemCount() == countBefore) {
            saleDao.updateLineItem(currentSale, line);      // 合并到已有行，更新而不是新增
        } else {
            saleDao.insertLineItem(currentSale, line);
        }
        saleDao.updateStatus(currentSale);
        return line;
    }

    public void removeLine(int lineNo) {
        requireSale();
        currentSale.removeLineItem(lineNo);
        saleDao.replaceLines(currentSale);
        saleDao.updateStatus(currentSale);
    }

    public void updateLineQuantity(int lineNo, BigDecimal quantity) {
        requireSale();
        currentSale.updateLineQuantity(lineNo, quantity);
        saleDao.replaceLines(currentSale);
        saleDao.updateStatus(currentSale);
    }

    /** 结束录入，返回应付总额；订单留在待支付状态，等 makePayment */
    public BigDecimal endSale() {
        requireSale();
        currentSale.complete();
        saleDao.updateStatus(currentSale);
        return currentSale.getTotal();
    }

    public void cancelSale(String reason) {
        requireSale();
        currentSale.cancel(reason);
        saleDao.updateStatus(currentSale);
        currentSale = null;
    }

    /**
     * 处理支付：校验状态 → 校验学号 → 组请求 → 交代理 → 成功后出票并清空当前订单。
     * 失败时订单退回待支付，currentSale 保留，允许换渠道重试。
     */
    public PaymentResult makePayment(String channelText, String studentId) {
        requireSale();
        Sale sale = currentSale;
        if (sale.getStatus() != SaleStatus.PENDING_PAYMENT) {
            throw new BizException("请先结束录入再支付");
        }
        if (sale.getTotal().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException("订单金额为 0，无法支付");
        }
        StudentAccount account = authService.verify(studentId);

        Channel channel;
        try {
            channel = Channel.of(channelText);
        } catch (IllegalArgumentException e) {
            throw new BizException("不支持的支付渠道：" + channelText);
        }

        sale.markPaying();
        saleDao.updateStatus(sale);

        PaymentRequest request = new PaymentRequest(IdGenerator.nextPaymentId(), sale, channel,
                account.getStudentId(), sale.getTotal());
        PaymentResult result = paymentService.pay(request);

        if (result.isSuccess() || result.isOfflineAccepted()) {
            issueReceipt(sale);                 // 离线也必须出票，学生手里要有凭证
            currentSale = null;
        }
        return result;
    }

    /** 按订单号重打小票，打印次数 +1 */
    public void reprint(String saleId) {
        Sale sale = findSale(saleId);
        if (sale == null) {
            throw new BizException("没有这个订单：" + saleId);
        }
        Payment payment = paymentDao.findBySaleId(saleId);
        if (payment == null) {
            throw new BizException("该订单还没有支付记录，不能出票");
        }
        String text = formatter.format(sale, payment);
        boolean ok = printer.print(saleId, text);
        if (!ok) {
            throw new BizException("打印失败，请检查 receipts 目录权限");
        }
        receiptDao.increasePrintCount(saleId, formatter.templateType(), text);
    }

    /** 查一张订单并把规则说明补齐：库里只存规则编号，票面要显示"8 折" */
    public Sale findSale(String saleId) {
        Sale sale = saleDao.findById(saleId);
        if (sale == null) {
            return null;
        }
        for (SalesLineItem line : sale.getLines()) {
            if (line.getAppliedRuleId() != null && line.getRuleText() == null) {
                PriceRule rule = ruleDao.findById(line.getAppliedRuleId());
                if (rule != null) {
                    line.setRuleText(rule.describe());
                }
            }
        }
        return sale;
    }

    /** 菜品上下架后刷新内存目录，下架菜立刻录不进来，历史订单不受影响 */
    public void refreshCatalog() {
        catalog.load(productDao.findByStallAndOnSale(stallId));
    }

    /** 规则新增或删除后重新载入当日有效规则 */
    public void reloadRules() {
        matcher.reload(ruleDao.findEnabled(stallId, LocalDate.now()));
    }

    /** 换票据样式：下一次出票立刻生效，不用重启 */
    public void switchStyle(ReceiptStyle style, String headerText) {
        this.style = style;
        this.formatter = ReceiptStyleFactory.create(style, headerText);
    }

    public ReceiptStyle getStyle() {
        return style;
    }

    private void issueReceipt(Sale sale) {
        Payment payment = paymentDao.findBySaleId(sale.getSaleId());
        String text = formatter.format(sale, payment);
        boolean ok = printer.print(sale.getSaleId(), text);
        receiptDao.insert(sale.getSaleId(), formatter.templateType(), text, ok);
        if (!ok) {
            System.out.println("提示：小票打印失败，交易已完成，可按订单号重打。");
        }
    }

    public Sale getCurrentSale() {
        return currentSale;
    }

    private void requireSale() {
        if (currentSale == null) {
            throw new BizException("请先新建订单");
        }
    }
}

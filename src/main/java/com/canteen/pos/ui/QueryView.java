package com.canteen.pos.ui;

import com.canteen.pos.common.Money;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SaleStatus;
import com.canteen.pos.domain.SalesLineItem;
import com.canteen.pos.persistence.PaymentDao;
import com.canteen.pos.persistence.SaleDao;
import com.canteen.pos.controller.Register;

import java.time.LocalDate;
import java.util.List;

/**
 * 交易查询：条件 → 结果列表（最多 50 条）→ 明细 → 重打（设计文档 5.7 / 7.5 节）。
 * 任一条件可空，全空默认查当日；动态 SQL 全部参数化，用户输入不拼进语句。
 */
public final class QueryView {

    private final InputReader in;
    private final SaleDao saleDao;
    private final PaymentDao paymentDao;
    private final Register register;

    public QueryView(InputReader in, SaleDao saleDao, PaymentDao paymentDao, Register register) {
        this.in = in;
        this.saleDao = saleDao;
        this.paymentDao = paymentDao;
        this.register = register;
    }

    public void run() {
        String from = in.readLine("开始日期（yyyy-MM-dd，回车=今天）", LocalDate.now().toString());
        String to = in.readLine("结束日期", LocalDate.now().toString());
        String saleId = in.readLine("订单号（可空，支持前缀）", "");
        String statusNo = in.readLine("状态 1 待支付 2 已支付 3 离线 4 已同步 5 已取消（回车=全部）", "");

        LocalDate fromDate = parseDate(from);
        LocalDate toDate = parseDate(to);
        SaleStatus status = statusOf(statusNo);
        List<Sale> sales = saleDao.findByCondition(fromDate, toDate, saleId, status, 50);

        System.out.println();
        if (sales.isEmpty()) {
            System.out.println("没有符合条件的订单。");
            return;
        }
        if (sales.size() == 50) {
            System.out.println("结果达到 50 条上限，可缩小日期范围或补充条件。");
        }
        System.out.println(TextUtil.line('=', 78));
        for (Sale sale : sales) {
            System.out.println(sale.getSaleId() + "  " + sale.getSaleTime().format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                    + "  " + TextUtil.padRight(sale.getStatus().label(), 6)
                    + "  " + TextUtil.padLeft(Money.display(sale.getTotal()), 8)
                    + "  " + sale.getItemCount() + " 行");
        }
        System.out.println(TextUtil.line('=', 78));

        String target = in.readLine("看明细并重打：输入订单号，回车返回", "");
        if (!target.isEmpty()) {
            showDetail(target);
        }
    }

    private void showDetail(String saleId) {
        Sale sale = register.findSale(saleId);
        if (sale == null) {
            System.out.println("没有这个订单：" + saleId);
            return;
        }
        Payment payment = paymentDao.findBySaleId(saleId);
        System.out.println();
        System.out.println("单号 " + sale.getSaleId() + "　" + sale.getStatus().label()
                + "　总额 " + Money.display(sale.getTotal()));
        for (SalesLineItem line : sale.getLines()) {
            System.out.println("  " + line.getLineNo() + ". " + TextUtil.padRight(line.getProductNameSnapshot(), 14)
                    + TextUtil.padRight(line.quantityText(), 10)
                    + TextUtil.padLeft(Money.display(line.getEffectiveUnitPrice()), 10)
                    + TextUtil.padLeft(Money.display(line.getSubtotal()), 10)
                    + (line.getRuleText() == null ? "" : "  " + line.getRuleText()));
        }
        if (payment != null) {
            System.out.println("  支付 " + payment.getChannel().label() + "　" + payment.getStatus().label()
                    + (payment.getErrorMsg() == null ? "" : "　" + payment.getErrorMsg()));
        } else {
            System.out.println("  支付：无记录");
        }
        String action = in.readLine("r 重打小票，回车返回", "");
        if ("r".equalsIgnoreCase(action)) {
            register.reprint(saleId);
            System.out.println("小票已重打。");
        }
    }

    private LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text);
        } catch (Exception e) {
            throw new com.canteen.pos.common.BizException("日期格式应为 yyyy-MM-dd：" + text);
        }
    }

    private SaleStatus statusOf(String no) {
        return switch (no) {
            case "1" -> SaleStatus.PENDING_PAYMENT;
            case "2" -> SaleStatus.PAID;
            case "3" -> SaleStatus.PAID_OFFLINE;
            case "4" -> SaleStatus.SYNCED;
            case "5" -> SaleStatus.CANCELLED;
            default -> null;
        };
    }
}

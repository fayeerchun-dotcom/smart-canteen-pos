package com.canteen.pos.receipt;

import com.canteen.pos.common.Money;
import com.canteen.pos.common.TextPad;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.PaymentStatus;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SalesLineItem;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 票面骨架：表头、分隔线、明细、合计、支付信息、结尾线。
 * 父类定流程（format 用 final），子类只填内容，三种样式骨架绝对一致（设计文档 8.8 节）。
 */
public abstract class AbstractReceiptAdapter implements ReceiptFormatter {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    protected final int width;

    protected AbstractReceiptAdapter(int width) {
        this.width = width;
    }

    @Override
    public final String format(Sale sale, Payment payment) {
        StringBuilder sb = new StringBuilder();
        sb.append(TextPad.center(headerText(sale), width)).append('\n');
        String extraHeader = afterHeader(sale);
        if (!extraHeader.isEmpty()) {
            sb.append(TextPad.center(extraHeader, width)).append('\n');
        }
        sb.append(TextPad.line('=', width)).append('\n');
        sb.append("订单号 ").append(sale.getSaleId()).append('\n');
        sb.append("时间   ").append(sale.getSaleTime().format(TIME_FMT)).append('\n');
        sb.append("档口   ").append(sale.getStallId()).append("　收银员 ").append(sale.getCashierId()).append('\n');
        sb.append(TextPad.line('-', width)).append('\n');
        for (String line : detailLines(sale)) {
            sb.append(line).append('\n');
        }
        sb.append(TextPad.line('-', width)).append('\n');
        String amount = Money.display(sale.getTotal());
        sb.append(TextPad.padRight("应付总额", width - TextPad.width(amount))).append(amount).append('\n');
        sb.append(TextPad.clip("支付 " + payment.describe(), width)).append('\n');
        if (payment.getThirdPartyTxnNo() != null) {
            sb.append(TextPad.clip("流水号 " + payment.getThirdPartyTxnNo(), width)).append('\n');
        }
        if (payment.getStatus() == PaymentStatus.OFFLINE_ACCEPTED) {
            sb.append(TextPad.clip("离线交易，稍后扣款，请保留小票", width)).append('\n');
        }
        String extra = footer(sale, payment);
        if (!extra.isEmpty()) {
            sb.append(extra).append('\n');
        }
        sb.append(TextPad.line('=', width)).append('\n');
        sb.append("谢谢惠顾，欢迎再次光临").append('\n');
        return sb.toString();
    }

    protected abstract String headerText(Sale sale);

    protected abstract String itemLine(SalesLineItem item);

    /** 表头下面再加一行：面食区用它印取餐号 */
    protected String afterHeader(Sale sale) {
        return "";
    }

    /** 明细区整块生成：默认一行一条，面食区样式会合并成一行汇总 */
    protected List<String> detailLines(Sale sale) {
        List<String> lines = new ArrayList<>();
        for (SalesLineItem item : sale.getLines()) {
            lines.add(itemLine(item));
        }
        return lines;
    }

    protected String footer(Sale sale, Payment payment) {
        return "";
    }
}

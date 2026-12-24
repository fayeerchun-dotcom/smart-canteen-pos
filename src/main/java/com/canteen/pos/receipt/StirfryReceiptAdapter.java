package com.canteen.pos.receipt;

import com.canteen.pos.common.Money;
import com.canteen.pos.common.TextPad;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SalesLineItem;

/**
 * 小炒区样式：明细列出原价与折后价，命中折扣时加印"晚间折扣 8 折"（设计文档表 41）。
 * 宽度 40 格，比标准样式宽，多出的列留给"原价 / 折后价"。
 */
public class StirfryReceiptAdapter extends AbstractReceiptAdapter {

    private final String headerText;

    public StirfryReceiptAdapter(String headerText) {
        super(40);
        this.headerText = headerText;
    }

    @Override
    public String templateType() {
        return "STIRFRY";
    }

    @Override
    protected String headerText(Sale sale) {
        return headerText;
    }

    @Override
    protected String itemLine(SalesLineItem item) {
        return TextPad.padRight(TextPad.clip(item.getProductNameSnapshot(), 10), 10)
                + "  " + TextPad.padLeft(Money.display(item.getUnitPriceSnapshot()), 7)
                + "  " + TextPad.padLeft(Money.display(item.getEffectiveUnitPrice()), 7)
                + "  " + TextPad.padLeft(Money.display(item.getSubtotal()), 8);
    }

    @Override
    protected String footer(Sale sale, Payment payment) {
        for (SalesLineItem item : sale.getLines()) {
            if (item.hasDiscount()) {
                String text = item.getRuleText() == null ? "折扣" : item.getRuleText();
                return "晚间折扣 " + text;
            }
        }
        return "";
    }
}

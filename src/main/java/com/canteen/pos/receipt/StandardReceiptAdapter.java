package com.canteen.pos.receipt;

import com.canteen.pos.common.Money;
import com.canteen.pos.common.TextPad;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SalesLineItem;

/**
 * 标准样式：表头 + 明细表（品名 / 方式 / 数量 / 小计）+ 总额 + 支付方式。
 */
public class StandardReceiptAdapter extends AbstractReceiptAdapter {

    private final String headerText;

    public StandardReceiptAdapter(String headerText) {
        super(34);
        this.headerText = headerText;
    }

    @Override
    public String templateType() {
        return "STANDARD";
    }

    @Override
    protected String headerText(Sale sale) {
        return headerText;
    }

    @Override
    protected String itemLine(SalesLineItem item) {
        return TextPad.padRight(TextPad.clip(item.getProductNameSnapshot(), 12), 12)
                + TextPad.padRight(item.quantityText(), 8)
                + TextPad.padLeft(Money.display(item.getSubtotal()), 10);
    }
}

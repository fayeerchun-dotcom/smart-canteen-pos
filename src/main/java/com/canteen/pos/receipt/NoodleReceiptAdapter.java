package com.canteen.pos.receipt;

import com.canteen.pos.common.Money;
import com.canteen.pos.common.TextPad;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SalesLineItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 面食区样式：表头印取餐号，明细合并成菜品汇总，不显示单价（设计文档表 41）。
 * 面食区按份卖，学生只看"几碗面、多少钱、取餐号是多少"。
 */
public class NoodleReceiptAdapter extends AbstractReceiptAdapter {

    private final String headerText;

    public NoodleReceiptAdapter(String headerText) {
        super(32);
        this.headerText = headerText;
    }

    @Override
    public String templateType() {
        return "NOODLE";
    }

    @Override
    protected String headerText(Sale sale) {
        return headerText;
    }

    /** 取餐号取单号后四位：不额外生成号码，和订单一一对应，重打也不会变 */
    @Override
    protected String afterHeader(Sale sale) {
        return "取餐号 " + pickupNo(sale);
    }

    @Override
    protected List<String> detailLines(Sale sale) {
        Map<String, String[]> merged = new LinkedHashMap<>();
        for (SalesLineItem item : sale.getLines()) {
            String[] row = merged.get(item.getProductId());
            if (row == null) {
                merged.put(item.getProductId(), new String[]{
                        item.getProductNameSnapshot(), item.quantityText(),
                        Money.display(item.getSubtotal())});
            } else {
                row[1] = row[1] + " + " + item.quantityText();
                row[2] = Money.display(new java.math.BigDecimal(row[2])
                        .add(item.getSubtotal()));
            }
        }
        List<String> lines = new ArrayList<>();
        for (String[] row : merged.values()) {
            lines.add(TextPad.padRight(TextPad.clip(row[0], 12), 12)
                    + TextPad.padRight(TextPad.clip("× " + row[1], 12), 12)
                    + TextPad.padLeft(row[2], 8));
        }
        return lines;
    }

    @Override
    protected String itemLine(SalesLineItem item) {
        return "";
    }

    @Override
    protected String footer(Sale sale, com.canteen.pos.domain.Payment payment) {
        return "请凭取餐号 " + pickupNo(sale) + " 取餐";
    }

    private String pickupNo(Sale sale) {
        String id = sale.getSaleId();
        return id.length() <= 4 ? id : id.substring(id.length() - 4);
    }
}

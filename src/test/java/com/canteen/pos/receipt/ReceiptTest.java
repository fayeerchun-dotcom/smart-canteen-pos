package com.canteen.pos.receipt;

import com.canteen.pos.common.TextPad;
import com.canteen.pos.domain.Channel;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.PaymentStatus;
import com.canteen.pos.domain.PricingMode;
import com.canteen.pos.domain.ProductDescription;
import com.canteen.pos.domain.Sale;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReceiptTest {

    private ProductDescription product(String id, String name, String price, PricingMode mode) {
        return new ProductDescription(id, 1, name, mode, new BigDecimal(price), new BigDecimal("0.5"), true);
    }

    private Payment paymentOf(Sale sale) {
        return Payment.restore("PAY20261123214350010001", sale.getSaleId(), "9900000000001",
                Channel.WECHAT, sale.getTotal(), LocalDateTime.now(), PaymentStatus.SUCCESS,
                "MOCK123456", null, null, LocalDateTime.now());
    }

    @Test
    void 标准票面_含单号总额与支付方式且不超宽() {
        Sale sale = new Sale("20261123214350010001", 1, 1);
        sale.addLineItem(product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION), BigDecimal.ONE, false);
        sale.addLineItem(product("P0002", "清炒时蔬", "4.00", PricingMode.PORTION), new BigDecimal("0.5"), false);
        sale.addLineItem(product("P0003", "红烧排骨", "6.00", PricingMode.WEIGHT), new BigDecimal("230"), false);

        ReceiptFormatter formatter = new StandardReceiptAdapter("第一食堂 自选打菜");
        String text = formatter.format(sale, paymentOf(sale));

        assertTrue(text.contains("20261123214350010001"));
        assertTrue(text.contains("23.80"));
        assertTrue(text.contains("微信"));
        assertTrue(text.contains("宫保鸡丁"));
        for (String line : text.split("\n")) {
            assertFalse(TextPad.width(line) > 34, "这一行超出 34 格宽：" + line);
        }
    }
}

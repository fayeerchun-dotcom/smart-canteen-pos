package com.canteen.pos.receipt;

import com.canteen.pos.common.TextPad;
import com.canteen.pos.domain.Channel;
import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.PaymentStatus;
import com.canteen.pos.domain.PriceRule;
import com.canteen.pos.domain.PricingMode;
import com.canteen.pos.domain.ProductDescription;
import com.canteen.pos.domain.ReceiptStyle;
import com.canteen.pos.domain.RuleType;
import com.canteen.pos.domain.Sale;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 两种新票面的验收点：宽度不超、面食区合并汇总并印取餐号、小炒区列出原价与折后价。
 */
class ReceiptStyleTest {

    private ProductDescription product(String id, String name, String price, PricingMode mode) {
        return new ProductDescription(id, 1, name, mode, new BigDecimal(price), new BigDecimal("0.5"), true);
    }

    private PriceRule discountRule() {
        return new PriceRule(7, 1, null, RuleType.DISCOUNT, new BigDecimal("0.80"),
                LocalTime.of(19, 0), LocalTime.of(21, 0),
                LocalDate.now(), LocalDate.now().plusDays(30), true);
    }

    private Sale discountedSale() {
        Sale sale = new Sale("20261123231500010001", 1, 1);
        sale.addLineItem(product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION),
                BigDecimal.ONE, false, discountRule());
        sale.addLineItem(product("P0002", "清炒时蔬", "4.00", PricingMode.PORTION),
                new BigDecimal("0.5"), false, discountRule());
        return sale;
    }

    private Payment paymentOf(Sale sale) {
        return Payment.restore("PAY20261123231500010001", sale.getSaleId(), "9900000000001",
                Channel.WECHAT, sale.getTotal(), LocalDateTime.now(), PaymentStatus.SUCCESS,
                "MOCK000001", null, null, LocalDateTime.now());
    }

    @Test
    void 面食区票面_印取餐号且不超32格() {
        Sale sale = discountedSale();
        ReceiptFormatter formatter = ReceiptStyleFactory.create(ReceiptStyle.NOODLE, "面食区·取餐号");
        String text = formatter.format(sale, paymentOf(sale));

        assertTrue(text.contains("取餐号 0001"), "取餐号取单号后四位");
        assertTrue(text.contains("宫保鸡丁"), "合并汇总里要能看到菜名");
        assertTrue(text.contains("× 1.0 份"), "面食区只显示总份数，不显示单价");
        assertFalse(text.contains("8.00        8.00"), "面食区不显示单价列");
        for (String line : text.split("\n")) {
            assertFalse(TextPad.width(line) > 32, "这一行超出 32 格宽：" + line);
        }
    }

    @Test
    void 小炒区票面_列原价折后价并印晚间折扣() {
        Sale sale = discountedSale();
        ReceiptFormatter formatter = ReceiptStyleFactory.create(ReceiptStyle.STIRFRY, "小炒区·现炒现取");
        String text = formatter.format(sale, paymentOf(sale));

        assertTrue(text.contains("6.40"), "折后价 8.00 × 0.8 = 6.40");
        assertTrue(text.contains("8.00"), "原价也要留在票面上");
        assertTrue(text.contains("晚间折扣 8 折"));
        for (String line : text.split("\n")) {
            assertFalse(TextPad.width(line) > 40, "这一行超出 40 格宽：" + line);
        }
    }

    @Test
    void 无折扣时小炒区不印折扣标识() {
        Sale sale = new Sale("20261123231500010002", 1, 1);
        sale.addLineItem(product("P0001", "宫保鸡丁", "8.00", PricingMode.PORTION), BigDecimal.ONE, false);
        ReceiptFormatter formatter = ReceiptStyleFactory.create(ReceiptStyle.STIRFRY, "小炒区·现炒现取");
        String text = formatter.format(sale, paymentOf(sale));

        assertFalse(text.contains("晚间折扣"));
        for (String line : text.split("\n")) {
            assertFalse(TextPad.width(line) > 40, "这一行超出 40 格宽：" + line);
        }
    }
}

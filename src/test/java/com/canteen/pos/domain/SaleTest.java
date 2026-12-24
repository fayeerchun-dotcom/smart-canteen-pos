package com.canteen.pos.domain;

import com.canteen.pos.common.BizException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SaleTest {

    private static ProductDescription portion(String id, String name, String price) {
        return new ProductDescription(id, 1, name, PricingMode.PORTION,
                new BigDecimal(price), new BigDecimal("0.5"), true);
    }

    private static ProductDescription weight(String id, String name, String pricePer100g) {
        return new ProductDescription(id, 1, name, PricingMode.WEIGHT,
                new BigDecimal(pricePer100g), new BigDecimal("10"), true);
    }

    private static Sale newSale() {
        return new Sale("2026112321000112001", 1, 1);
    }

    @Test
    void 混合分量_总额必须是二十三点八零() {
        Sale sale = newSale();
        sale.addLineItem(portion("P0001", "宫保鸡丁", "8.00"), BigDecimal.ONE, false);
        sale.addLineItem(portion("P0002", "清炒时蔬", "4.00"), new BigDecimal("0.5"), false);
        sale.addLineItem(weight("P0003", "红烧排骨", "6.00"), new BigDecimal("230"), false);
        assertEquals("23.80", sale.getTotal().toPlainString());
        assertEquals(3, sale.getItemCount());
    }

    @Test
    void 同一个按份菜品_连续录入应合并为一行() {
        Sale sale = newSale();
        sale.addLineItem(portion("P0001", "宫保鸡丁", "8.00"), BigDecimal.ONE, false);
        sale.addLineItem(portion("P0001", "宫保鸡丁", "8.00"), new BigDecimal("0.5"), false);
        assertEquals(1, sale.getItemCount());
        assertEquals("12.00", sale.getTotal().toPlainString());
        assertEquals("1.5", sale.getLines().get(0).getQuantity().toPlainString());
    }

    @Test
    void 合并超过十份_拒绝并保持原值() {
        Sale sale = newSale();
        sale.addLineItem(portion("P0001", "宫保鸡丁", "8.00"), new BigDecimal("10"), false);
        assertThrows(BizException.class, () ->
                sale.addLineItem(portion("P0001", "宫保鸡丁", "8.00"), new BigDecimal("0.5"), false));
        assertEquals("10", sale.getLines().get(0).getQuantity().toPlainString());
        assertEquals("80.00", sale.getTotal().toPlainString());
    }

    @Test
    void 按重菜品不合并_两次称重是两行() {
        Sale sale = newSale();
        sale.addLineItem(weight("P0003", "红烧排骨", "6.00"), new BigDecimal("230"), false);
        sale.addLineItem(weight("P0003", "红烧排骨", "6.00"), new BigDecimal("180"), true);
        assertEquals(2, sale.getItemCount());
        assertEquals("13.80", sale.getLines().get(0).getSubtotal().toPlainString());
        assertEquals("10.80", sale.getLines().get(1).getSubtotal().toPlainString());
    }

    @Test
    void 空单不允许结束() {
        Sale sale = newSale();
        assertThrows(BizException.class, sale::complete);
    }

    @Test
    void 删行后行号重排_总额重算() {
        Sale sale = newSale();
        sale.addLineItem(portion("P0001", "宫保鸡丁", "8.00"), BigDecimal.ONE, false);
        sale.addLineItem(portion("P0002", "清炒时蔬", "4.00"), BigDecimal.ONE, false);
        sale.removeLineItem(1);
        assertEquals(1, sale.getItemCount());
        assertEquals(1, sale.getLines().get(0).getLineNo());
        assertEquals("4.00", sale.getTotal().toPlainString());
    }

    @Test
    void 已支付订单不能再加菜() {
        Sale sale = newSale();
        sale.addLineItem(portion("P0001", "宫保鸡丁", "8.00"), BigDecimal.ONE, false);
        sale.complete();
        sale.markPaying();
        sale.markPaid();
        assertThrows(BizException.class, () ->
                sale.addLineItem(portion("P0002", "清炒时蔬", "4.00"), BigDecimal.ONE, false));
    }

    @Test
    void 状态机_录入中不能直接变已支付() {
        Sale sale = newSale();
        assertThrows(BizException.class, sale::markPaid);
    }

    @Test
    void 目录_不存在与已下架都拒绝() {
        ProductCatalog catalog = new ProductCatalog();
        catalog.load(List.of(portion("P0001", "宫保鸡丁", "8.00")));
        assertThrows(BizException.class, () -> catalog.get("P0009"));
        ProductDescription p = catalog.get("p0001");
        assertEquals("宫保鸡丁", p.getName());
        p.markOffSale();
        assertThrows(BizException.class, () -> catalog.get("P0001"));
    }
}

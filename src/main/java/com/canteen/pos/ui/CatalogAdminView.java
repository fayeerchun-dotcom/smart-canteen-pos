package com.canteen.pos.ui;

import com.canteen.pos.common.BizException;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.ProductDescription;
import com.canteen.pos.persistence.ProductDao;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 菜品管理：列表 → 上架 / 下架（设计文档 5.5 节）。
 * 只下架不删除：历史订单靠菜名快照仍能查，下架后新单立刻录不进来。
 */
public final class CatalogAdminView {

    private final InputReader in;
    private final ProductDao productDao;
    private final Register register;
    private final int stallId;

    public CatalogAdminView(InputReader in, ProductDao productDao, Register register, int stallId) {
        this.in = in;
        this.productDao = productDao;
        this.register = register;
        this.stallId = stallId;
    }

    public void run() {
        while (true) {
            List<ProductDescription> products = productDao.findByStall(stallId);
            System.out.println();
            System.out.println(TextUtil.line('=', 60));
            System.out.println("菜品管理　档口 " + stallId + "　共 " + products.size() + " 条");
            System.out.println(TextUtil.line('-', 60));
            for (ProductDescription p : products) {
                System.out.println(TextUtil.padRight(p.getProductId(), 8)
                        + TextUtil.padRight(p.getName(), 16)
                        + TextUtil.padRight(p.getPricingMode() == com.canteen.pos.domain.PricingMode.WEIGHT
                        ? "按重" : "按份", 6)
                        + TextUtil.padLeft(p.unitPriceText(), 12)
                        + "  " + (p.isOnSale() ? "在售" : "已下架"));
            }
            System.out.println(TextUtil.line('-', 60));
            String input = in.readLine("输入菜品 ID 切换上下架，b 返回", "b");
            if ("b".equalsIgnoreCase(input)) {
                return;
            }
            toggle(input);
        }
    }

    private void toggle(String productId) {
        ProductDescription target = null;
        for (ProductDescription p : productDao.findByStall(stallId)) {
            if (p.getProductId().equalsIgnoreCase(productId)) {
                target = p;
                break;
            }
        }
        if (target == null) {
            throw new BizException("没有这个菜品：" + productId);
        }
        boolean toOnSale = !target.isOnSale();
        productDao.updateStatus(target.getProductId(), toOnSale, LocalDateTime.now().toString());
        register.refreshCatalog();       // 内存目录同步刷新，下架菜立刻录不进来
        System.out.println(target.getProductId() + " 已" + (toOnSale ? "上架" : "下架")
                + "，当前在售 " + productDao.findByStallAndOnSale(stallId).size() + " 条");
    }
}

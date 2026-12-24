package com.canteen.pos.ui;

import com.canteen.pos.common.BizException;
import com.canteen.pos.common.Money;
import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.PricingMode;
import com.canteen.pos.domain.ProductDescription;
import com.canteen.pos.domain.Sale;
import com.canteen.pos.domain.SalesLineItem;

import java.math.BigDecimal;

/**
 * 结算界面：录入菜品、显示明细、结束录入。
 * 只做两件事——把字符串变成参数、把异常变成提示语；任何金额或分量判断都不在这里（设计文档 7.2 节）。
 */
public final class CheckoutView {

    private static final int W = 66;

    private final InputReader in;
    private final Register register;
    private final boolean online;

    public CheckoutView(InputReader in, Register register, boolean online) {
        this.in = in;
        this.register = register;
        this.online = online;
    }

    public void run() {
        Sale sale = register.getCurrentSale();
        printHelp();
        while (true) {
            render(sale);
            String command = in.readLine("菜品ID[q 结束 / c 取消 / d 删行 / e 改量 / h 帮助]");
            if (command.isEmpty()) {
                continue;
            }
            try {
                if ("q".equalsIgnoreCase(command)) {
                    BigDecimal total = register.endSale();
                    System.out.println();
                    System.out.println("订单已结束，应付 " + Money.display(total) + " 元。");
                    return;
                }
                if ("c".equalsIgnoreCase(command)) {
                    register.cancelSale("收银员取消");
                    System.out.println();
                    System.out.println("订单已取消，未产生交易。");
                    return;
                }
                if ("d".equalsIgnoreCase(command)) {
                    register.removeLine(in.readInt("要删除的行号"));
                    continue;
                }
                if ("e".equalsIgnoreCase(command)) {
                    int lineNo = in.readInt("要修改的行号");
                    register.updateLineQuantity(lineNo, in.readDecimal("新的分量（按份填份数，按重填克数）"));
                    continue;
                }
                if ("h".equalsIgnoreCase(command)) {
                    printHelp();
                    continue;
                }
                enterItem(command);
            } catch (BizException e) {
                System.out.println("提示：" + e.getMessage());
            }
        }
    }

    /** 按计价方式决定问份数还是问克数，界面只负责传达，合法性由策略判断 */
    private void enterItem(String productId) {
        ProductDescription product = register.findProduct(productId);
        BigDecimal quantity;
        if (product.getPricingMode() == PricingMode.WEIGHT) {
            quantity = in.readDecimal("克数（10—5000 的整数）");
            register.enterItem(productId, quantity, false);
        } else {
            quantity = in.readDecimal("份数（0.5 的倍数）", BigDecimal.ONE);
            register.enterItem(productId, quantity, false);
        }
        SalesLineItem last = register.getCurrentSale().getLines().get(register.getCurrentSale().getItemCount() - 1);
        System.out.println("已录入：" + last.getProductNameSnapshot() + " " + last.quantityText()
                + " × " + Money.display(last.getEffectiveUnitPrice()) + " = "
                + Money.display(last.getSubtotal()) + " 元");
    }

    private void render(Sale sale) {
        System.out.println();
        System.out.println(TextUtil.line('=', W));
        System.out.println("单号 " + sale.getSaleId() + "   状态 " + sale.getStatus().label()
                + "   网络 " + (online ? "在线" : "断开"));
        System.out.println(TextUtil.line('-', W));
        System.out.println(TextUtil.padRight("序号", 6) + TextUtil.padRight("品名", 18)
                + TextUtil.padRight("方式", 8) + TextUtil.padRight("数量", 10)
                + TextUtil.padLeft("单价", 12) + TextUtil.padLeft("小计", 12));
        System.out.println(TextUtil.line('-', W));
        if (sale.getLines().isEmpty()) {
            System.out.println(TextUtil.padRight("（还没有录入菜品）", W));
        } else {
            for (SalesLineItem line : sale.getLines()) {
                System.out.println(
                        TextUtil.padRight(String.valueOf(line.getLineNo()), 6)
                                + TextUtil.padRight(TextUtil.clip(line.getProductNameSnapshot(), 18), 18)
                                + TextUtil.padRight(line.getPricingModeSnapshot() == PricingMode.WEIGHT ? "按重" : "按份", 8)
                                + TextUtil.padRight(line.quantityText(), 10)
                                + TextUtil.padLeft(line.getPricingModeSnapshot() == PricingMode.WEIGHT
                                ? Money.display(line.getEffectiveUnitPrice()) + "/100g"
                                : Money.display(line.getEffectiveUnitPrice()), 12)
                                + TextUtil.padLeft(Money.display(line.getSubtotal()), 12));
            }
        }
        System.out.println(TextUtil.line('-', W));
        System.out.println("应付总额：" + Money.display(sale.getTotal()) + " 元"
                + "    共 " + sale.getItemCount() + " 行");
    }

    private void printHelp() {
        System.out.println();
        System.out.println("操作说明：输入菜品 ID 录入；q 结束录入；c 取消订单；d 删行；e 改分量；h 帮助。");
        System.out.println("提示语规则：说清原因并给出下一步动作，例如“份数必须为 0.5 的整数倍，请重新输入”。");
    }
}

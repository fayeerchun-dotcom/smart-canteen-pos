package com.canteen.pos.ui;

import com.canteen.pos.controller.Register;
import com.canteen.pos.domain.ReceiptStyle;
import com.canteen.pos.persistence.StallDao;

/**
 * 档口与票据：选样式、改表头文字（设计文档 5.5 节）。
 * 改完下一次出票立刻生效，因为样式存在 STALL 表，重启后仍是这个值。
 */
public final class StallAdminView {

    private final InputReader in;
    private final StallDao stallDao;
    private final Register register;
    private final int stallId;

    public StallAdminView(InputReader in, StallDao stallDao, Register register, int stallId) {
        this.in = in;
        this.stallDao = stallDao;
        this.register = register;
        this.stallId = stallId;
    }

    public void run() {
        ReceiptStyle current = register.getStyle();
        String header = stallDao.findHeaderText(stallId);
        System.out.println();
        System.out.println("当前样式：" + current.label() + "（" + current.name() + "）");
        System.out.println("当前表头：" + header);
        System.out.println("1 STANDARD 标准　2 NOODLE 面食区　3 STIRFRY 小炒区　0 返回");
        String choice = in.readLine("选择", "0");
        if ("0".equals(choice)) {
            return;
        }
        ReceiptStyle style = switch (choice) {
            case "2" -> ReceiptStyle.NOODLE;
            case "3" -> ReceiptStyle.STIRFRY;
            default -> ReceiptStyle.STANDARD;
        };
        String newHeader = in.readLine("表头文字", header == null ? "第一食堂 自选打菜" : header);
        stallDao.updateStyle(stallId, style, newHeader);
        register.switchStyle(style, newHeader);
        System.out.println("已切换为「" + style.label() + "」，下一次出票生效；重打旧单也用新样式。");
    }
}

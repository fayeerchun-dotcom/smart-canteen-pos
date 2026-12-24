package com.canteen.pos.receipt;

import com.canteen.pos.domain.ReceiptStyle;

/**
 * 按样式造适配器：档口配置里存的样式名到这里换成具体实现。
 * 新增一种样式只需要加一个适配器和一行 case，Register 与 Sale 不动。
 */
public final class ReceiptStyleFactory {

    private ReceiptStyleFactory() {
    }

    public static ReceiptFormatter create(ReceiptStyle style, String headerText) {
        return switch (style) {
            case NOODLE -> new NoodleReceiptAdapter(headerText);
            case STIRFRY -> new StirfryReceiptAdapter(headerText);
            default -> new StandardReceiptAdapter(headerText);
        };
    }
}

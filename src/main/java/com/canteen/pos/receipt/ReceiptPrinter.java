package com.canteen.pos.receipt;

/**
 * 输出接口：打印失败返回 false 而不是抛异常，交易已完成这个结论不受影响。
 */
public interface ReceiptPrinter {

    boolean print(String saleId, String text);
}

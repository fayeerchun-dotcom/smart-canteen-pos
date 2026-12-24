package com.canteen.pos.receipt;

import com.canteen.pos.domain.Payment;
import com.canteen.pos.domain.Sale;

/**
 * 票面生成接口：纯函数，只拼字符串不写文件，这样票面能单测（设计文档 4.9 节）。
 */
public interface ReceiptFormatter {

    String format(Sale sale, Payment payment);

    /** 与 RECEIPT 表的 template_type 对应：STANDARD / NOODLE / STIRFRY */
    String templateType();
}

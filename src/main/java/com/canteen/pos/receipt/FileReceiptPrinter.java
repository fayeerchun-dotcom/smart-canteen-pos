package com.canteen.pos.receipt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 文件输出：控制台回显 + 写 receipts/{saleId}.txt。
 * 目录不可写时返回 false，由界面提示"打印失败，可按订单号重打"。
 */
public class FileReceiptPrinter implements ReceiptPrinter {

    private final String dir;

    public FileReceiptPrinter(String dir) {
        this.dir = dir;
    }

    @Override
    public boolean print(String saleId, String text) {
        System.out.println();
        System.out.println(text);
        try {
            Path base = Path.of(dir);
            Files.createDirectories(base);
            Path file = base.resolve(saleId + ".txt");
            Files.writeString(file, text, StandardCharsets.UTF_8);
            System.out.println("小票已保存：" + file.toAbsolutePath());
            return true;
        } catch (IOException e) {
            System.out.println("小票写入失败：" + e.getMessage());
            return false;
        }
    }
}

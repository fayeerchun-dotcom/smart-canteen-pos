package com.canteen.pos.ui;

import com.canteen.pos.common.BizException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;

/**
 * 封装输入：一律按行读再转换。
 * 直接用 Scanner.nextInt 后接 nextLine 会把换行吃掉，出现"输入被跳过"的怪现象（设计文档 7.6 节）。
 */
public final class InputReader {

    private final BufferedReader in = new BufferedReader(new InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8));

    public String readLine(String prompt) {
        System.out.print(prompt + " > ");
        System.out.flush();
        String line;
        try {
            line = in.readLine();
        } catch (IOException e) {
            throw new IllegalStateException("读取输入失败：" + e.getMessage(), e);
        }
        if (line == null) {
            throw new InputClosedException();
        }
        return line.trim();
    }

    public String readLine(String prompt, String defaultValue) {
        String value = readLine(prompt + "（回车取默认 " + defaultValue + "）");
        return value.isEmpty() ? defaultValue : value;
    }

    public BigDecimal readDecimal(String prompt) {
        return parseDecimal(readLine(prompt));
    }

    public BigDecimal readDecimal(String prompt, BigDecimal defaultValue) {
        String text = readLine(prompt + "（回车取默认 " + defaultValue.stripTrailingZeros().toPlainString() + "）");
        return text.isEmpty() ? defaultValue : parseDecimal(text);
    }

    public int readInt(String prompt) {
        String text = readLine(prompt);
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new BizException("请输入整数：" + text);
        }
    }

    private BigDecimal parseDecimal(String text) {
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new BizException("请输入数字：" + text);
        }
    }
}

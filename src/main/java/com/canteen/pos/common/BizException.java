package com.canteen.pos.common;

/**
 * 业务异常：消息可以直接显示给收银员看。
 * 界面层捕获后原样提示，不打印堆栈。
 */
public class BizException extends RuntimeException {

    public BizException(String message) {
        super(message);
    }

    public BizException(String message, Throwable cause) {
        super(message, cause);
    }
}

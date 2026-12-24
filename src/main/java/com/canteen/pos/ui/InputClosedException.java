package com.canteen.pos.ui;

/** 标准输入结束（管道测试或用户关了终端），界面据此退出而不是死循环 */
public class InputClosedException extends RuntimeException {

    public InputClosedException() {
        super("标准输入已结束");
    }
}

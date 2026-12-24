package com.canteen.pos.payment;

/**
 * 支付平台的统一接口：在线支付 + 离线交易上传。
 * 真实实现换成 HTTP 客户端，Mock 实现按配置返回，上层调用完全一样（设计文档 C-05）。
 */
public interface PaymentService {

    PaymentResult pay(PaymentRequest request);

    /** 上传一条离线交易的 payload；重复交易由实现方返回 code=1001 */
    UploadResponse upload(String payloadJson);
}

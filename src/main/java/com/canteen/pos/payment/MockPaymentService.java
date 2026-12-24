package com.canteen.pos.payment;

import com.canteen.pos.common.AppConfig;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 按配置模拟支付平台：SUCCESS / FAIL / TIMEOUT / RANDOM。
 * 演示"余额不足""支付超时"只改 config.properties，不改代码（设计文档 3.3 节）。
 */
public class MockPaymentService implements PaymentService {

    private final AppConfig config;
    private final AtomicInteger uploadCalls = new AtomicInteger();

    public MockPaymentService(AppConfig config) {
        this.config = config;
    }

    @Override
    public PaymentResult pay(PaymentRequest request) {
        String mode = config.get("payment.mock.mode").toUpperCase();
        if ("RANDOM".equals(mode)) {
            mode = switch (ThreadLocalRandom.current().nextInt(3)) {
                case 0 -> "SUCCESS";
                case 1 -> "FAIL";
                default -> "TIMEOUT";
            };
        }
        return switch (mode) {
            case "FAIL" -> PaymentResult.failed("INSUFFICIENT_BALANCE", "余额不足，请更换支付渠道");
            case "TIMEOUT" -> timeout();
            default -> PaymentResult.success("MOCK" + System.currentTimeMillis() % 1000000);
        };
    }

    /** 故意睡过超时阈值，让代理的 future.get 走到 TimeoutException */
    private PaymentResult timeout() {
        try {
            Thread.sleep(Math.max(config.getInt("payment.timeoutMs"), 300) + 500L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return PaymentResult.success("MOCK_TIMEOUT");
    }

    /**
     * 模拟上传：成功 / 重复交易 / 失败 / 第一次失败第二次成功。
     * 演示幂等和退避只改 config.properties 的 sync.mock.mode。
     */
    @Override
    public UploadResponse upload(String payloadJson) {
        String mode = config.get("sync.mock.mode").toUpperCase();
        return switch (mode) {
            case "FAIL" -> UploadResponse.of(503, "平台返回 503，稍后重试");
            case "DUPLICATE" -> UploadResponse.of(1001, "重复交易，服务端已存在该单");
            case "FLAKY" -> uploadCalls.getAndIncrement() == 0
                    ? UploadResponse.of(503, "第一次上传失败，下次会成功")
                    : UploadResponse.ok("第 2 次上传成功");
            default -> UploadResponse.ok("上传成功");
        };
    }
}

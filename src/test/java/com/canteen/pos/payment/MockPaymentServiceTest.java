package com.canteen.pos.payment;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.domain.Channel;
import com.canteen.pos.domain.Sale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MockPaymentServiceTest {

    @TempDir
    Path tempDir;

    private MockPaymentService service(String mode) throws IOException {
        Path file = tempDir.resolve("config.properties");
        Files.writeString(file, "payment.mock.mode = " + mode + "\n");
        return new MockPaymentService(AppConfig.load(file.toString()));
    }

    private PaymentRequest request() {
        Sale sale = new Sale("2026112320000112001", 1, 1);
        return new PaymentRequest("PAY2026112320000112001", sale, Channel.WECHAT, "9900000000001",
                new BigDecimal("23.80"));
    }

    @Test
    void 配置SUCCESS时返回成功并带流水号() throws IOException {
        PaymentResult result = service("SUCCESS").pay(request());
        assertTrue(result.isSuccess());
        assertNotNull(result.getTxnNo());
        assertFalse(result.isTransientFailure());
    }

    @Test
    void 配置FAIL时返回余额不足的明确失败() throws IOException {
        PaymentResult result = service("FAIL").pay(request());
        assertFalse(result.isSuccess());
        assertFalse(result.isTransientFailure());
        assertEquals("INSUFFICIENT_BALANCE", result.getErrorCode());
        assertEquals("余额不足，请更换支付渠道", result.getErrorMsg());
    }
}

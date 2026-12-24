package com.canteen.pos.domain;

import com.canteen.pos.common.BizException;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 订单状态迁移的合法性校验，包内可见。
 * 目的是让非法状态组合根本产生不了，而不是靠每个界面入口查一遍（设计文档 8.7 节）。
 */
final class SaleStateMachine {

    private static final Map<SaleStatus, Set<SaleStatus>> ALLOWED = new EnumMap<>(SaleStatus.class);

    static {
        ALLOWED.put(SaleStatus.IN_PROGRESS,
                EnumSet.of(SaleStatus.PENDING_PAYMENT, SaleStatus.CANCELLED));
        ALLOWED.put(SaleStatus.PENDING_PAYMENT,
                EnumSet.of(SaleStatus.PAYING, SaleStatus.CANCELLED));
        ALLOWED.put(SaleStatus.PAYING,
                EnumSet.of(SaleStatus.PAID, SaleStatus.PAID_OFFLINE, SaleStatus.PENDING_PAYMENT));
        ALLOWED.put(SaleStatus.PAID_OFFLINE,
                EnumSet.of(SaleStatus.SYNCED));
    }

    private SaleStateMachine() {
    }

    static void check(SaleStatus from, SaleStatus to) {
        Set<SaleStatus> targets = ALLOWED.getOrDefault(from, EnumSet.noneOf(SaleStatus.class));
        if (!targets.contains(to)) {
            throw new BizException("订单状态不允许从 " + from.label() + " 变更为 " + to.label());
        }
    }
}

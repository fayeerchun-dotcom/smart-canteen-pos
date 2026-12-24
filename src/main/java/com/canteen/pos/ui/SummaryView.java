package com.canteen.pos.ui;

import com.canteen.pos.common.Money;
import com.canteen.pos.common.BizException;
import com.canteen.pos.persistence.SaleDao;
import com.canteen.pos.persistence.SaleSummary;
import com.canteen.pos.payment.SyncService;

import java.time.LocalDate;

/**
 * 当日汇总：订单数、总额、在线笔数、离线待同步笔数、取消笔数，外加同步队列条数。
 * 在线与离线分开统计不做减法，避免口径混乱（设计文档 6.4 节）。
 */
public final class SummaryView {

    private final InputReader in;
    private final SaleDao saleDao;
    private final SyncService sync;

    public SummaryView(InputReader in, SaleDao saleDao, SyncService sync) {
        this.in = in;
        this.saleDao = saleDao;
        this.sync = sync;
    }

    public void run() {
        LocalDate day = parseDate(in.readLine("统计日期 yyyy-MM-dd", LocalDate.now().toString()));
        SaleSummary summary = saleDao.summaryOfDay(day);
        System.out.println();
        System.out.println(TextUtil.line('=', 52));
        System.out.println("当日汇总　" + day);
        System.out.println(TextUtil.line('-', 52));
        System.out.println("订单总数　　" + summary.getOrderCount() + " 单");
        System.out.println("已确认金额　　" + Money.display(summary.getTotalAmount()) + " 元");
        System.out.println("确认成交　　" + summary.getOnlineCount() + " 单");
        System.out.println("离线待同步　" + summary.getOfflineCount() + " 单");
        System.out.println("已取消　　　" + summary.getCancelledCount() + " 单");
        System.out.println("同步队列　　" + sync.countPending() + " 条待上传");
        System.out.println(TextUtil.line('=', 52));
    }

    private LocalDate parseDate(String text) {
        try {
            return LocalDate.parse(text);
        } catch (Exception e) {
            throw new BizException("日期格式应为 yyyy-MM-dd：" + text);
        }
    }
}

package com.canteen.pos.auth;

import com.canteen.pos.common.AppConfig;
import com.canteen.pos.common.BizException;
import com.canteen.pos.domain.StudentAccount;
import com.canteen.pos.persistence.StudentDao;

import java.time.LocalDateTime;

/**
 * 模拟校园认证服务：
 * - 13 位数字才收；
 * - 学号以 999 开头演示"未绑定"，以 888 开头演示"账户冻结"；
 * - auth.mock.mode = UNREACHABLE 时按 24 小时本地缓存降级，过期则拒绝离线放行。
 */
public class MockCampusAuthService implements CampusAuthService {

    private final StudentDao studentDao;
    private final AppConfig config;

    public MockCampusAuthService(StudentDao studentDao, AppConfig config) {
        this.studentDao = studentDao;
        this.config = config;
    }

    @Override
    public StudentAccount verify(String studentId) {
        String id = studentId == null ? "" : studentId.trim();
        if (!id.matches("\\d{13}")) {
            throw new BizException("学号应为 13 位数字，请重新输入");
        }
        LocalDateTime now = LocalDateTime.now();
        int cacheHours = config.getInt("auth.cacheHours");
        StudentAccount cached = studentDao.findByStudentId(id);

        if ("UNREACHABLE".equals(config.get("auth.mock.mode").toUpperCase())) {
            if (cached != null && cached.isBound() && cached.withinCache(cacheHours, now)) {
                return cached;
            }
            throw new BizException("认证服务不可达，本地身份信息已过期，请连网后重试");
        }

        StudentAccount fresh = fetchFromCampus(id, now);
        studentDao.upsertCache(fresh);

        if (fresh.isFrozen()) {
            throw new BizException("账户已冻结，请联系校园卡中心");
        }
        if (!fresh.isBound()) {
            throw new BizException("该学号未绑定校园卡，请先绑定后再支付");
        }
        return fresh;
    }

    /** 模拟接口返回：真实环境这里是一次 HTTP 调用 */
    private StudentAccount fetchFromCampus(String id, LocalDateTime now) {
        String tail = id.substring(id.length() - 4);
        StudentAccount.BindStatus status;
        String openId;
        if (id.startsWith("999")) {
            status = StudentAccount.BindStatus.UNBOUND;
            openId = null;
        } else if (id.startsWith("888")) {
            status = StudentAccount.BindStatus.FROZEN;
            openId = "openid_" + id;
        } else {
            status = StudentAccount.BindStatus.BOUND;
            openId = "openid_" + id;
        }
        return new StudentAccount(id, "学生" + tail, openId, status, now);
    }
}

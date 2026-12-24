package com.canteen.pos.auth;

import com.canteen.pos.domain.StudentAccount;

/**
 * 校园身份认证抽象：真实环境是校园接口，课程环境是 Mock（设计文档 4.10 节）。
 */
public interface CampusAuthService {

    /** 校验学号并返回绑定信息；未绑定、冻结、服务不可达都抛 BizException，消息可直接展示 */
    StudentAccount verify(String studentId);
}

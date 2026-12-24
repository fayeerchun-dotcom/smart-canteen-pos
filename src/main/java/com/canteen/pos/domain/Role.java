package com.canteen.pos.domain;

/** 系统角色，与 SYS_USER 表的 role 字段一致（设计文档表 50） */
public enum Role {
    CASHIER("收银员"),
    ADMIN("管理员"),
    SYSADMIN("系统管理员");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean canManageCatalog() {
        return this != CASHIER;
    }

    public boolean canManageRules() {
        return this != CASHIER;
    }

    public boolean canRetrySync() {
        return this == SYSADMIN;
    }
}

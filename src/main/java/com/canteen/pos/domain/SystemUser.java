package com.canteen.pos.domain;

/** 登录后的用户：账号、角色、所属档口，密码哈希与盐由 UserDao 校验时使用 */
public class SystemUser {

    private final int userId;
    private final String username;
    private final Role role;
    private final Integer stallId;
    private final String passwordHash;
    private final String salt;

    public SystemUser(int userId, String username, Role role, Integer stallId,
                      String passwordHash, String salt) {
        this.userId = userId;
        this.username = username;
        this.role = role;
        this.stallId = stallId;
        this.passwordHash = passwordHash;
        this.salt = salt;
    }

    public int getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public Role getRole() {
        return role;
    }

    public Integer getStallId() {
        return stallId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getSalt() {
        return salt;
    }
}

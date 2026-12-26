package com.huayu.flowerisle.b.security;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * 当前请求身份值对象，由 A 的认证结果投影而来。
 *
 * @param accountId 非匿名时非空
 * @param roles 去除 ROLE_ 前缀的角色名
 * @param accountState 账号状态
 * @param sessionId A 的会话标识，可为空；B 不创建会话
 */
public record CurrentActor(
        String accountId, Set<String> roles, AccountState accountState, String sessionId) {

    public CurrentActor {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
        accountState = accountState == null ? AccountState.ACTIVE : accountState;
    }

    public static CurrentActor anonymous() {
        return new CurrentActor(null, Set.of(), AccountState.ACTIVE, null);
    }

    public static CurrentActor of(String accountId, String... roles) {
        return new CurrentActor(accountId, Set.of(roles), AccountState.ACTIVE, "test-session");
    }

    public boolean authenticated() {
        return accountId != null && !accountId.isBlank();
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    public boolean hasAnyRole(Set<String> allowed) {
        return roles.stream().anyMatch(allowed::contains);
    }

    public boolean active() {
        return accountState == AccountState.ACTIVE;
    }

    public String roleList() {
        return roles.stream().sorted().collect(Collectors.joining(","));
    }
}


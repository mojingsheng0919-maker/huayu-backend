package com.huayu.flowerisle.b.security;

/** A 的账号状态投影；只用于 B 拒绝非活跃账号的敏感写入。 */
public enum AccountState {
    ACTIVE,
    MUTED,
    BANNED,
    DISABLED
}


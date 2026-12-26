package com.huayu.flowerisle.b.security;

/** A 可让 Authentication.details 实现此接口，向 B 提供账号状态。 */
public interface AccountStateAware {

    AccountState getAccountState();

    default String getSessionId() {
        return null;
    }
}


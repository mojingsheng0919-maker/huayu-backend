package com.huayu.flowerisle.b.common;

import java.util.Set;

public final class Roles {

    public static final String USER = "USER";
    public static final String EDITOR = "EDITOR";
    public static final String AUDITOR = "AUDITOR";
    public static final String ADMIN = "ADMIN";
    public static final Set<String> STAFF = Set.of(EDITOR, AUDITOR, ADMIN);
    public static final Set<String> CONTENT_EDITORS = Set.of(EDITOR, ADMIN);
    public static final Set<String> DASHBOARD_ROLES = Set.of(EDITOR, AUDITOR, ADMIN);

    private Roles() {}
}


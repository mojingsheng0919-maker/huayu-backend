package com.huayu.flowerisle.b.security;

import com.huayu.flowerisle.b.common.Roles;
import com.huayu.flowerisle.b.common.TraceContext;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 只消费 A 已建立的 Spring Security 身份，不校验/签发 JWT，也不读取请求头假装登录。
 */
@Component
public class SecurityCurrentActorProvider implements ActorProvider {

    @Override
    public CurrentActor current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken
                || authentication.getName() == null
                || authentication.getName().isBlank()) {
            return CurrentActor.anonymous();
        }
        Collection<? extends GrantedAuthority> authorities = authentication.getAuthorities();
        Set<String> roles =
                authorities == null
                        ? Set.of()
                        : authorities.stream()
                                .map(GrantedAuthority::getAuthority)
                                .filter(a -> a != null && !a.isBlank())
                                .map(SecurityCurrentActorProvider::normalizeRole)
                                .collect(Collectors.toUnmodifiableSet());
        AccountState state = AccountState.ACTIVE;
        String sessionId = null;
        if (authentication.getDetails() instanceof AccountStateAware aware) {
            state = aware.getAccountState();
            sessionId = aware.getSessionId();
        }
        String accountId = authentication.getName();
        TraceContext.setUser(accountId);
        return new CurrentActor(accountId, roles, state, sessionId);
    }

    private static String normalizeRole(String authority) {
        String upper = authority.toUpperCase(Locale.ROOT);
        if (upper.startsWith("ROLE_")) {
            return upper.substring(5);
        }
        if (Set.of(Roles.USER, Roles.EDITOR, Roles.AUDITOR, Roles.ADMIN).contains(upper)) {
            return upper;
        }
        return upper;
    }
}


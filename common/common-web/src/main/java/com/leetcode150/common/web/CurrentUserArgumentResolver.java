package com.leetcode150.common.web;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.server.ResponseStatusException;

import com.leetcode150.common.security.JwtGrantedAuthoritiesConverter;

public class CurrentUserArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentUser.class)
                && CurrentUserPrincipal.class.isAssignableFrom(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)
                || jwt.getSubject() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated JWT principal required");
        }
        UUID userId = UUID.fromString(jwt.getSubject());
        return new CurrentUserPrincipal(userId,
                stringSet(jwt, JwtGrantedAuthoritiesConverter.ROLES_CLAIM),
                stringSet(jwt, JwtGrantedAuthoritiesConverter.PERMISSIONS_CLAIM));
    }

    private static Set<String> stringSet(Jwt jwt, String claim) {
        return new LinkedHashSet<>(JwtGrantedAuthoritiesConverter.stringList(jwt, claim));
    }
}
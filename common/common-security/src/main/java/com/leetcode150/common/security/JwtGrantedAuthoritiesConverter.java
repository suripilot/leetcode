package com.leetcode150.common.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

public class JwtGrantedAuthoritiesConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    public static final String ROLES_CLAIM = "roles";
    public static final String PERMISSIONS_CLAIM = "permissions";

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        for (String role : stringList(jwt, ROLES_CLAIM)) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        for (String permission : stringList(jwt, PERMISSIONS_CLAIM)) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }
        return authorities;
    }

    public static List<String> stringList(Jwt jwt, String claim) {
        Object value = jwt.getClaims().get(claim);
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}
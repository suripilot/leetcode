package com.leetcode150.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class JwtGrantedAuthoritiesConverterTest {

    private final JwtGrantedAuthoritiesConverter converter = new JwtGrantedAuthoritiesConverter();

    @Test
    void mapsRolesWithRolePrefixAndPermissionsAsBareAuthorities() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim(JwtGrantedAuthoritiesConverter.ROLES_CLAIM, List.of("FREE_USER"))
                .claim(JwtGrantedAuthoritiesConverter.PERMISSIONS_CLAIM, List.of(Permissions.PROBLEM_VIEW))
                .build();

        List<GrantedAuthority> authorities = List.copyOf(converter.convert(jwt));

        assertThat(authorities).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_FREE_USER", Permissions.PROBLEM_VIEW);
    }

    @Test
    void returnsEmptyAuthoritiesWhenClaimsAbsent() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("sub", "user-1")
                .build();

        assertThat(converter.convert(jwt)).isEmpty();
    }
}
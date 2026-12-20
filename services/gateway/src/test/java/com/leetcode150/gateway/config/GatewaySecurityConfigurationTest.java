package com.leetcode150.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import com.leetcode150.common.security.JwtGrantedAuthoritiesConverter;
import com.leetcode150.common.security.Permissions;

class GatewaySecurityConfigurationTest {

    private final GatewaySecurityConfiguration configuration = new GatewaySecurityConfiguration();

    @Test
    void mapsRolesAndPermissionsClaimsToAuthoritiesAtTheEdge() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .claim("sub", "11111111-1111-1111-1111-111111111111")
                .claim(JwtGrantedAuthoritiesConverter.ROLES_CLAIM, List.of("FREE_USER"))
                .claim(JwtGrantedAuthoritiesConverter.PERMISSIONS_CLAIM, List.of(Permissions.PROBLEM_VIEW))
                .build();

        var authentication = configuration
                .jwtAuthenticationConverter(configuration.jwtGrantedAuthoritiesConverter())
                .convert(jwt).block();

        assertThat(authentication).isNotNull();
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_FREE_USER", Permissions.PROBLEM_VIEW);
    }
}
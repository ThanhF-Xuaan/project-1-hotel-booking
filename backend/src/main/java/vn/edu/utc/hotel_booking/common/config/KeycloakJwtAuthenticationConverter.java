package vn.edu.utc.hotel_booking.common.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.convert.converter.Converter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Converter giải mã Claim 'realm_access.roles' từ Keycloak JWT Token
 * thành danh sách GrantedAuthority với prefix 'ROLE_' và nạp thêm granular permissions
 * từ bảng role_permissions (FR-IAM-02).
 */
@Slf4j
public class KeycloakJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final JwtGrantedAuthoritiesConverter defaultGrantedAuthoritiesConverter = new JwtGrantedAuthoritiesConverter();
    private final JdbcTemplate jdbcTemplate;

    public KeycloakJwtAuthenticationConverter() {
        this.jdbcTemplate = null;
    }

    public KeycloakJwtAuthenticationConverter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public AbstractAuthenticationToken convert(@NonNull Jwt jwt) {
        Collection<GrantedAuthority> authorities = Stream.concat(
                defaultGrantedAuthoritiesConverter.convert(jwt).stream(),
                extractResourceRoles(jwt).stream()
        ).collect(Collectors.toSet());

        return new JwtAuthenticationToken(jwt, authorities, getPrincipalClaimName(jwt));
    }

    private Collection<GrantedAuthority> extractResourceRoles(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaim("realm_access");
        Collection<String> realmRoles = Collections.emptyList();
        if (realmAccess != null && realmAccess.containsKey("roles")) {
            Object rolesObj = realmAccess.get("roles");
            if (rolesObj instanceof List<?>) {
                realmRoles = ((List<?>) rolesObj).stream()
                        .filter(String.class::isInstance)
                        .map(String.class::cast)
                        .toList();
            }
        }

        Set<GrantedAuthority> authorities = new HashSet<>();
        Set<String> normalizedRoleNames = new HashSet<>();

        for (String role : realmRoles) {
            String upper = role.toUpperCase();
            String bareRole = upper.startsWith("ROLE_") ? upper.substring(5) : upper;
            normalizedRoleNames.add(bareRole);
            authorities.add(new SimpleGrantedAuthority("ROLE_" + bareRole));
            authorities.add(new SimpleGrantedAuthority("ROLE_ROLE_" + bareRole));
        }

        if (jdbcTemplate != null && !normalizedRoleNames.isEmpty()) {
            try {
                String placeholders = normalizedRoleNames.stream().map(r -> "?").collect(Collectors.joining(","));
                String sql = "SELECT DISTINCT p.code FROM permissions p "
                        + "JOIN role_permissions rp ON rp.permission_id = p.id "
                        + "JOIN roles r ON r.id = rp.role_id "
                        + "WHERE UPPER(r.code) IN (" + placeholders + ")";
                List<String> permCodes = jdbcTemplate.queryForList(sql, String.class, normalizedRoleNames.toArray());
                for (String code : permCodes) {
                    if (code != null && !code.isBlank()) {
                        authorities.add(new SimpleGrantedAuthority(code.trim().toUpperCase()));
                    }
                }
            } catch (Exception ex) {
                log.debug("Could not load dynamic role_permissions: {}", ex.getMessage());
            }
        }

        return authorities;
    }

    private String getPrincipalClaimName(Jwt jwt) {
        String claimName = JwtClaimNames.SUB;
        if (jwt.hasClaim("preferred_username")) {
            claimName = "preferred_username";
        }
        return jwt.getClaimAsString(claimName);
    }
}

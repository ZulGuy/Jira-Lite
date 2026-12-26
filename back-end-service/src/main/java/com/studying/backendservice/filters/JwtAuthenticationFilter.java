package com.studying.backendservice.filters;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.TenantUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Slf4j
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

  private final JwtService jwtService;
  private final UserDetailsService userDetailsService;
  private final TenantUtils tenantUtils;

  private enum TenantResolution {
    RESOLVED,
    MISMATCH,
    UNAVAILABLE
  }

  @Autowired
  public JwtAuthenticationFilter(
      JwtService jwtService, UserDetailsService userDetailsService, TenantUtils tenantUtils) {
    this.jwtService = jwtService;
    this.userDetailsService = userDetailsService;
    this.tenantUtils = tenantUtils;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    try {
      final String jwt = getJwtFromCookie(request);

      if (jwt == null) {
        if (resolveAnonymousTenant(request, response)) {
          filterChain.doFilter(request, response);
        }
        return;
      }
      String username = extractUsernameOrNull(jwt);
      if (username == null) {
        filterChain.doFilter(request, response);
        return;
      }
      switch (resolveTokenTenant(jwt, request, response)) {
        case UNAVAILABLE -> {
          return;
        }
        case MISMATCH -> {
          filterChain.doFilter(request, response);
          return;
        }
        case RESOLVED -> authenticate(request, jwt, username);
      }
      filterChain.doFilter(request, response);
    } finally {
      TenantContext.clear();
    }
  }

  private String getJwtFromCookie(HttpServletRequest request) {
    if (request.getCookies() != null) {
      for (Cookie cookie : request.getCookies()) {
        if ("jwt".equals(cookie.getName())) {
          return cookie.getValue();
        }
      }
    }
    return null;
  }

  private boolean resolveTenant(String tenant, HttpServletResponse response) throws IOException {
    try {
      tenantUtils.setTenant(tenant);
      return true;
    } catch (RuntimeException e) {
      log.error("Cannot resolve tenant", e);
      response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
      response.setContentType(MediaType.APPLICATION_JSON_VALUE);
      response.getWriter().write("{\"message\":\"Service temporarily unavailable\"}");
      return false;
    }
  }

  private boolean resolveAnonymousTenant(HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    String requestedTenant = request.getHeader("X-Tenant-Id");
    if (requestedTenant == null) {
      TenantContext.setTenantId("public");
      return true;
    }
    return resolveTenant(requestedTenant, response);
  }

  private TenantResolution resolveTokenTenant(
      String jwt, HttpServletRequest request, HttpServletResponse response) throws IOException {
    String tenant = jwtService.extractAllClaims(jwt).get("tenantId", String.class);
    if (tenant == null) {
      // Every issued token names its tenant, so one that does not is not accepted.
      TenantContext.setTenantId("public");
      return TenantResolution.MISMATCH;
    }
    if (!resolveTenant(tenant, response)) {
      return TenantResolution.UNAVAILABLE;
    }
    // setTenant falls back to "public" for a schema that no longer exists. A token for such a
    // tenant must not authenticate the same username there.
    return tenant.equals(TenantContext.getTenantId())
        ? TenantResolution.RESOLVED
        : TenantResolution.MISMATCH;
  }

  private void authenticate(HttpServletRequest request, String jwt, String username) {
    if (SecurityContextHolder.getContext().getAuthentication() != null) {
      return;
    }
    try {
      UserDetails userDetails = userDetailsService.loadUserByUsername(username);
      // A JWT request never checks a password, so the principal must not keep the hash.
      if (userDetails instanceof CredentialsContainer container) {
        container.eraseCredentials();
      }

      if (jwtService.isTokenValid(jwt, userDetails)) {
        UsernamePasswordAuthenticationToken authToken =
            new UsernamePasswordAuthenticationToken(
                userDetails, null, userDetails.getAuthorities());

        authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authToken);
      }
    } catch (UsernameNotFoundException e) {
      log.error("Username not found, continue unauthenticated.", e);
    }
  }

  private String extractUsernameOrNull(String jwt) {
    try {
      return jwtService.extractUsername(jwt);
    } catch (Exception e) {
      return null;
    }
  }
}

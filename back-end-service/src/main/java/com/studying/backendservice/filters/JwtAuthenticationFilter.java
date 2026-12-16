package com.studying.backendservice.filters;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.TennantUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

  private final JwtService jwtService;
  private final UserDetailsService userDetailsService;

  private final TennantUtils tennantUtils;

  @Autowired
  public JwtAuthenticationFilter(
      JwtService jwtService, UserDetailsService userDetailsService, TennantUtils tennantUtils) {
    this.jwtService = jwtService;
    this.userDetailsService = userDetailsService;
    this.tennantUtils = tennantUtils;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    try {
      final String jwt = getJwtFromCookie(request);
      final String username;

      if (jwt == null) {
        String requestedTenant = request.getHeader("X-Tenant-Id");
        if (requestedTenant != null) {
          tennantUtils.setTenant(requestedTenant);
        } else {
          TenantContext.setTenantId("public");
        }
        filterChain.doFilter(request, response);
        return;
      }

      try {
        username = jwtService.extractUsername(jwt);
      } catch (Exception e) {
        filterChain.doFilter(request, response);
        return;
      }

      String tenant = jwtService.extractAllClaims(jwt).get("tennantId", String.class);

      if (tenant != null) {
        tennantUtils.setTenant(tenant);
        // setTenant falls back to "public" for a schema that no longer exists. A token for such a
        // tenant must not authenticate the same username there.
        if (!tenant.equals(TenantContext.getTenantId())) {
          filterChain.doFilter(request, response);
          return;
        }
      } else {
        TenantContext.setTenantId("public");
      }

      if (SecurityContextHolder.getContext().getAuthentication() == null) {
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
          filterChain.doFilter(request, response);
          return;
        }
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
}

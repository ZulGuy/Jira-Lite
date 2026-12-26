package com.studying.backendservice.filters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.studying.backendservice.configurations.TenantContext;
import com.studying.backendservice.services.implementation.JwtService;
import com.studying.backendservice.utils.TenantUtils;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

/** Every path through the filter must continue the chain exactly once, or answer 503 and stop. */
@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTests {

  private static final String TOKEN = "token";
  private static final String USERNAME = "user@a.io";

  @Mock JwtService jwtService;
  @Mock UserDetailsService userDetailsService;
  @Mock TenantUtils tenantUtils;
  @Mock FilterChain chain;
  @Mock Claims claims;

  JwtAuthenticationFilter filter;
  MockHttpServletRequest request = new MockHttpServletRequest();
  MockHttpServletResponse response = new MockHttpServletResponse();
  UserDetails user =
      org.springframework.security.core.userdetails.User.withUsername(USERNAME)
          .password("hash")
          .roles("USER")
          .build();

  @BeforeEach
  void setup() {
    filter = new JwtAuthenticationFilter(jwtService, userDetailsService, tenantUtils);
    SecurityContextHolder.clearContext();
  }

  @AfterEach
  void cleanUp() {
    SecurityContextHolder.clearContext();
    TenantContext.clear();
  }

  @Test
  void validTokenAuthenticatesTheUserAndContinuesOnce() throws Exception {
    tokenForTenant("tenant_a");
    tenantResolvesTo("tenant_a");
    when(userDetailsService.loadUserByUsername(USERNAME)).thenReturn(user);
    when(jwtService.isTokenValid(TOKEN, user)).thenReturn(true);

    filter.doFilter(request, response, chain);

    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    assertThat(SecurityContextHolder.getContext().getAuthentication().getName())
        .isEqualTo(USERNAME);
    verify(chain, times(1)).doFilter(request, response);
  }

  @Test
  void tokenForAVanishedTenantContinuesOnceWithoutAuthentication() throws Exception {
    tokenForTenant("deleted_tenant");
    // setTenant falls back to public for a schema that no longer exists.
    tenantResolvesTo("public");

    filter.doFilter(request, response, chain);

    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    verify(chain, times(1)).doFilter(request, response);
    verify(userDetailsService, never()).loadUserByUsername(anyString());
  }

  @Test
  void tokenWithoutATenantClaimContinuesOnceWithoutAuthentication() throws Exception {
    // Such a token must not fall back to the public schema as the same user.
    tokenForTenant(null);

    filter.doFilter(request, response, chain);

    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    verify(chain, times(1)).doFilter(request, response);
    verify(userDetailsService, never()).loadUserByUsername(anyString());
  }

  @Test
  void unknownUserContinuesOnceWithoutAuthentication() throws Exception {
    tokenForTenant("tenant_a");
    tenantResolvesTo("tenant_a");
    when(userDetailsService.loadUserByUsername(USERNAME))
        .thenThrow(new UsernameNotFoundException("gone"));

    filter.doFilter(request, response, chain);

    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    verify(chain, times(1)).doFilter(request, response);
  }

  @Test
  void invalidTokenSignatureOrExpiryContinuesOnceWithoutAuthentication() throws Exception {
    request.setCookies(new Cookie("jwt", TOKEN));
    when(jwtService.extractUsername(TOKEN)).thenThrow(new IllegalStateException("bad token"));

    filter.doFilter(request, response, chain);

    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    verify(chain, times(1)).doFilter(request, response);
    verify(tenantUtils, never()).setTenant(anyString());
  }

  @Test
  void alreadyAuthenticatedRequestKeepsItsAuthentication() throws Exception {
    tokenForTenant("tenant_a");
    tenantResolvesTo("tenant_a");
    var existing =
        new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
            "someone-else", null, java.util.List.of());
    SecurityContextHolder.getContext().setAuthentication(existing);

    filter.doFilter(request, response, chain);

    assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(existing);
    verify(userDetailsService, never()).loadUserByUsername(anyString());
    verify(chain, times(1)).doFilter(request, response);
  }

  @Test
  void schemaListUnavailableForATokenAnswers503AndDoesNotContinue() throws Exception {
    tokenForTenant("tenant_a");
    doThrow(new DataAccessResourceFailureException("db down"))
        .when(tenantUtils)
        .setTenant(anyString());

    filter.doFilter(request, response, chain);

    assertThat(response.getStatus()).isEqualTo(503);
    verify(chain, never()).doFilter(any(), any());
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
  }

  @Test
  void schemaListUnavailableForATenantHeaderAnswers503AndDoesNotContinue() throws Exception {
    request.addHeader("X-Tenant-Id", "tenant_a");
    doThrow(new DataAccessResourceFailureException("db down"))
        .when(tenantUtils)
        .setTenant(anyString());

    filter.doFilter(request, response, chain);

    assertThat(response.getStatus()).isEqualTo(503);
    verify(chain, never()).doFilter(any(), any());
  }

  @Test
  void anonymousRequestWithoutHeaderUsesThePublicTenantAndContinuesOnce() throws Exception {
    doAnswer(
            invocation -> {
              assertThat(TenantContext.getTenantId()).isEqualTo("public");
              return null;
            })
        .when(chain)
        .doFilter(request, response);

    filter.doFilter(request, response, chain);

    verify(chain, times(1)).doFilter(request, response);
    verify(tenantUtils, never()).setTenant(anyString());
  }

  @Test
  void tenantContextIsClearedAfterEveryRequest() throws Exception {
    tokenForTenant("tenant_a");
    tenantResolvesTo("tenant_a");
    when(userDetailsService.loadUserByUsername(USERNAME)).thenReturn(user);
    when(jwtService.isTokenValid(TOKEN, user)).thenReturn(true);

    filter.doFilter(request, response, chain);

    assertThat(TenantContext.getTenantId()).isNull();
  }

  private void tokenForTenant(String tenantClaim) {
    request.setCookies(new Cookie("jwt", TOKEN));
    lenient().when(jwtService.extractUsername(TOKEN)).thenReturn(USERNAME);
    lenient().when(jwtService.extractAllClaims(TOKEN)).thenReturn(claims);
    lenient().when(claims.get("tenantId", String.class)).thenReturn(tenantClaim);
  }

  private void tenantResolvesTo(String tenant) {
    doAnswer(
            invocation -> {
              TenantContext.setTenantId(tenant);
              return null;
            })
        .when(tenantUtils)
        .setTenant(anyString());
  }
}

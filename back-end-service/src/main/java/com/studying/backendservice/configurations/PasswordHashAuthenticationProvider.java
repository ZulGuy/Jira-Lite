package com.studying.backendservice.configurations;

import com.studying.backendservice.entities.userentity.User;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.UserDetails;

/** Asks the user to check the password, instead of asking for the hash and comparing it here. */
public class PasswordHashAuthenticationProvider extends DaoAuthenticationProvider {

  @Override
  protected void additionalAuthenticationChecks(
      UserDetails userDetails, UsernamePasswordAuthenticationToken authentication) {
    Object rawPassword = authentication.getCredentials();
    if (rawPassword == null || !((User) userDetails).matchesPassword(rawPassword.toString())) {
      throw new BadCredentialsException("Bad credentials");
    }
  }
}

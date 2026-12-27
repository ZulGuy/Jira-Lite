package com.studying.backendservice.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import org.hibernate.validator.constraints.Length;

public class ResetPasswordRequest {

  private String token;

  @Length(min = 8, message = "Password must be at least 8 characters long")
  @NotBlank(message = "Password must be at least 8 characters long")
  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  private String newPassword;

  public String getToken() {
    return token;
  }

  public void setToken(String token) {
    this.token = token;
  }

  public String getNewPassword() {
    return newPassword;
  }

  public void setNewPassword(String newPassword) {
    this.newPassword = newPassword;
  }
}

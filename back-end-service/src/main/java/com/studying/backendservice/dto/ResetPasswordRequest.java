package com.studying.backendservice.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public class ResetPasswordRequest {

  private String token;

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

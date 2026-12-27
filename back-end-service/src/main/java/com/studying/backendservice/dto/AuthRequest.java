package com.studying.backendservice.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;
import org.hibernate.validator.constraints.Length;

public class AuthRequest implements Serializable {

  @JsonProperty("email")
  @NotBlank
  @Email
  private String email;

  @Length(min = 8, message = "Password must be at least 8 characters long")
  @NotBlank(message = "Password must be at least 8 characters long")
  @JsonProperty(value = "password", access = JsonProperty.Access.WRITE_ONLY)
  private String password;

  public AuthRequest() {}

  public String getPassword() {
    return password;
  }

  public void setPassword(String password) {
    this.password = password;
  }

  public String getEmail() {
    return email;
  }

  public void setEmail(String email) {
    this.email = email;
  }
}

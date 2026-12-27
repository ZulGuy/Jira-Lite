package com.studying.backendservice.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.validator.constraints.Length;

@Getter
@Setter
public class InviteRegisterRequest {

  @Length(min = 8, message = "Password must be at least 8 characters long")
  @NotBlank(message = "Password must be at least 8 characters long")
  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  private String password;
}

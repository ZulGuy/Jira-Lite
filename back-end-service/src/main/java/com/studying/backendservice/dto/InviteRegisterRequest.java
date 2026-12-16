package com.studying.backendservice.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InviteRegisterRequest {

  private String name;

  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  private String password;
}

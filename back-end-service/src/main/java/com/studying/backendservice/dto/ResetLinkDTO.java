package com.studying.backendservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ResetLinkDTO(@NotBlank @Email String email) {}

package com.studying.backendservice.utils;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LinkCreator {

  private final String frontendUrl;

  public LinkCreator(@Value("${frontend.url}") String frontendUrl) {
    this.frontendUrl = frontendUrl;
  }

  public String createTaskNotificationLink(int taskId) {
    return frontendUrl + "/task/" + taskId;
  }

  public String createResetPasswordLink(String token) {
    return frontendUrl + "/reset-password?token=" + token;
  }

  public String createInvitationLink(String token) {
    return frontendUrl + "/register-invite?token=" + token;
  }
}

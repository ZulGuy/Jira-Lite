package com.studying.backendservice.services.implementation;

import com.studying.backendservice.dto.CommentDTO;
import com.studying.backendservice.dto.TaskDTO;
import com.studying.backendservice.utils.LinkCreator;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

@Slf4j
@Service
public class EmailService {

  private final JavaMailSender mailSender;
  private final LinkCreator linkCreator;

  @Autowired
  public EmailService(JavaMailSender mailSender, LinkCreator linkCreator) {
    this.mailSender = mailSender;
    this.linkCreator = linkCreator;
  }

  @Async
  public void sendTaskCreatedNotification(TaskDTO task, String to) {
    String subject = "Your task has been created";
    String link = linkCreator.createTaskNotificationLink(task.getId());
    String html =
        "<h3>Your task has been created</h3>"
            + "<p>Summary: <b>"
            + HtmlUtils.htmlEscape(task.getSummary())
            + "</b></p>"
            + "<p>Description: "
            + HtmlUtils.htmlEscape(task.getDescription())
            + "</p>"
            + "<p><a href=\""
            + link
            + "\">Open task</a></p>";

    sendHtmlEmail(to, subject, html);
  }

  @Async
  public void sendNewCommentNotification(TaskDTO task, CommentDTO comment, String to) {
    String subject = "New comment on your task";
    String link = linkCreator.createTaskNotificationLink(task.getId());
    String html =
        "<h3>New comment on your task</h3>"
            + "<p><b>"
            + HtmlUtils.htmlEscape(comment.getAuthorName())
            + "</b> wrote:</p>"
            + "<blockquote>"
            + HtmlUtils.htmlEscape(comment.getDescription())
            + "</blockquote>"
            + "<p><a href=\""
            + link
            + "\">View task</a></p>";

    sendHtmlEmail(to, subject, html);
  }

  @Async
  public void sendHtmlEmail(String to, String subject, String htmlContent) {
    MimeMessage message = mailSender.createMimeMessage();

    try {
      MimeMessageHelper helper = new MimeMessageHelper(message, true);
      helper.setTo(to);
      helper.setSubject(subject);
      helper.setText(htmlContent, true); // true = HTML

      mailSender.send(message);
    } catch (MessagingException e) {
      log.info("Failed to send email: {}", e.getMessage());
    }
  }
}

package com.huatai.datafoundry.agent.integration.infrastructure.config;

import java.util.HashMap;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class AgentApiExceptionHandler {

  @ExceptionHandler(ResponseStatusException.class)
  public ResponseEntity<Map<String, Object>> handleResponseStatusException(
      ResponseStatusException ex) {
    Map<String, Object> body = new HashMap<String, Object>();
    body.put("detail", ex.getReason() != null ? ex.getReason() : "request failed");
    return ResponseEntity.status(ex.getStatus()).body(body);
  }
}

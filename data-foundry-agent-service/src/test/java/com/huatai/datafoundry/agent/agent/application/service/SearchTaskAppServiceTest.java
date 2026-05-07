package com.huatai.datafoundry.agent.agent.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.huatai.datafoundry.agent.agent.interfaces.web.dto.CreateSearchTaskRequest;
import com.huatai.datafoundry.agent.agent.interfaces.web.dto.CreateSearchTaskResponse;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

public class SearchTaskAppServiceTest {

  @Test
  void createTaskUsesDefaultsAndGeneratesIds() {
    SearchTaskAppService service = new SearchTaskAppService(3, "default_prompts");
    CreateSearchTaskRequest request = new CreateSearchTaskRequest();
    request.setQuery("2024中国创新药市场规模");

    CreateSearchTaskResponse response = service.createTask(request);

    assertNotNull(response.getTaskId());
    assertTrue(response.getTaskId().length() > 10);
    assertNotNull(response.getTraceId());
    assertTrue(response.getTraceId().startsWith("trace_"));
    assertEquals(Integer.valueOf(3), response.getMaxIterations());
    assertEquals("default_prompts", response.getPromptTemplate());
  }

  @Test
  void createTaskRejectsBlankQuery() {
    SearchTaskAppService service = new SearchTaskAppService(3, "default_prompts");
    CreateSearchTaskRequest request = new CreateSearchTaskRequest();
    request.setQuery("   ");

    ResponseStatusException ex =
        assertThrows(ResponseStatusException.class, () -> service.createTask(request));

    assertEquals(400, ex.getStatus().value());
  }

  @Test
  void createTaskRejectsInvalidMaxIterations() {
    SearchTaskAppService service = new SearchTaskAppService(3, "default_prompts");
    CreateSearchTaskRequest request = new CreateSearchTaskRequest();
    request.setQuery("test");
    request.setMaxIterations(Integer.valueOf(11));

    ResponseStatusException ex =
        assertThrows(ResponseStatusException.class, () -> service.createTask(request));

    assertEquals(400, ex.getStatus().value());
  }
}

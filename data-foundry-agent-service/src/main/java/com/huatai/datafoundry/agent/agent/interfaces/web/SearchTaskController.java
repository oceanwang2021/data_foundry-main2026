package com.huatai.datafoundry.agent.agent.interfaces.web;

import com.huatai.datafoundry.agent.agent.application.service.SearchTaskAppService;
import com.huatai.datafoundry.agent.agent.interfaces.web.dto.ApiSuccessResponse;
import com.huatai.datafoundry.agent.agent.interfaces.web.dto.CreateSearchTaskRequest;
import com.huatai.datafoundry.agent.agent.interfaces.web.dto.CreateSearchTaskResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class SearchTaskController {
  private final SearchTaskAppService searchTaskAppService;

  public SearchTaskController(SearchTaskAppService searchTaskAppService) {
    this.searchTaskAppService = searchTaskAppService;
  }

  @PostMapping("/search")
  public ApiSuccessResponse<CreateSearchTaskResponse> createSearchTask(
      @RequestBody(required = false) CreateSearchTaskRequest request) {
    return ApiSuccessResponse.success(searchTaskAppService.createTask(request));
  }
}

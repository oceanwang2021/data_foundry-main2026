package com.huatai.datafoundry.backend.task.interfaces.web.legacy;

import com.huatai.datafoundry.backend.task.application.service.TrialRunAppService;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/requirements/{requirementId}")
public class TrialRunLegacyController {
  private final TrialRunAppService trialRunAppService;

  public TrialRunLegacyController(TrialRunAppService trialRunAppService) {
    this.trialRunAppService = trialRunAppService;
  }

  @PostMapping("/trial-run")
  public Map<String, Object> createTrialRun(
      @PathVariable("requirementId") String requirementId,
      @RequestBody(required = false) Map<String, Object> body) {
    return trialRunAppService.createTrialRun(requirementId, body);
  }
}

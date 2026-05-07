package com.huatai.datafoundry.backend.requirement.interfaces.web.legacy;

import com.huatai.datafoundry.backend.requirement.application.service.RequirementAppService;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/requirements/{requirementId}/wide-tables/{wideTableId}/indicator-groups")
public class IndicatorGroupPromptPreviewLegacyController {
  private final RequirementAppService requirementAppService;

  public IndicatorGroupPromptPreviewLegacyController(RequirementAppService requirementAppService) {
    this.requirementAppService = requirementAppService;
  }

  @PostMapping("/{groupId}/prompt-preview")
  public Map<String, Object> preview(
      @PathVariable("requirementId") String requirementId,
      @PathVariable("wideTableId") String wideTableId,
      @PathVariable("groupId") String groupId,
      @RequestBody(required = false) Map<String, Object> body) {
    return requirementAppService.previewIndicatorGroupPrompt(requirementId, wideTableId, groupId, body);
  }
}

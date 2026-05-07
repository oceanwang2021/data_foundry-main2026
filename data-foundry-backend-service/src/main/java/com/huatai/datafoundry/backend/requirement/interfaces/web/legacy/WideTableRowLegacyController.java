package com.huatai.datafoundry.backend.requirement.interfaces.web.legacy;

import com.huatai.datafoundry.backend.requirement.application.service.WideTableRowAppService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WideTableRowLegacyController {
  private final WideTableRowAppService wideTableRowAppService;

  public WideTableRowLegacyController(WideTableRowAppService wideTableRowAppService) {
    this.wideTableRowAppService = wideTableRowAppService;
  }

  @GetMapping("/api/wide-tables/{wideTableId}/rows")
  public List<Map<String, Object>> listByWideTable(@PathVariable("wideTableId") String wideTableId) {
    return wideTableRowAppService.listByWideTable(wideTableId);
  }

  @GetMapping("/api/projects/{projectId}/requirements/{requirementId}/rows")
  public List<Map<String, Object>> listByRequirement(
      @PathVariable("projectId") String projectId,
      @PathVariable("requirementId") String requirementId) {
    return wideTableRowAppService.listByRequirement(requirementId);
  }

  @PutMapping("/api/wide-tables/{wideTableId}/rows/{rowId}")
  public Map<String, Object> updateRow(
      @PathVariable("wideTableId") String wideTableId,
      @PathVariable("rowId") Integer rowId,
      @RequestBody Map<String, Object> body) {
    return wideTableRowAppService.updateRow(wideTableId, rowId, body);
  }
}

package tech.qiantong.qdata.module.system.controller.admin.dashboard;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tech.qiantong.qdata.common.core.domain.CommonResult;
import tech.qiantong.qdata.common.utils.SecurityUtils;
import tech.qiantong.qdata.module.system.controller.admin.dashboard.vo.DashboardVO;
import tech.qiantong.qdata.module.system.service.dashboard.DashboardService;

@RestController
@RequestMapping("/system/dashboard")
@RequiredArgsConstructor
public class DashboardController {
    private final DashboardService dashboard;

    @GetMapping("/overview")
    public CommonResult<DashboardVO> overview(@RequestParam(value = "projectId", required = false) Long projectId,
                                              @RequestParam(value = "projectCode", required = false) String projectCode) {
        return CommonResult.success(dashboard.overview(SecurityUtils.getLoginUser(), projectId, projectCode));
    }
}

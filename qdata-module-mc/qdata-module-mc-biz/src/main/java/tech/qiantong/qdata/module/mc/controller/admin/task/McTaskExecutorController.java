package tech.qiantong.qdata.module.mc.controller.admin.task;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.validation.annotation.Validated;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tech.qiantong.qdata.common.core.controller.BaseController;
import tech.qiantong.qdata.common.core.domain.CommonResult;
import tech.qiantong.qdata.common.exception.enums.GlobalErrorCodeConstants;
import tech.qiantong.qdata.common.utils.MessageUtils;
import tech.qiantong.qdata.module.mc.service.task.IMcTaskService;

import javax.annotation.Resource;

/**
 * Collection task executorController
 * Used for DolphinScheduler callback to perform collection tasks
 *
 * @author qdata
 * @date 2026-05-11
 */
@Tag(name = "采集任务执行器")
@RestController
@RequestMapping("/mc/taskExecutor")
@Validated
public class McTaskExecutorController extends BaseController {

    @Resource
    private IMcTaskService mcTaskService;

    /**
     * DolphinScheduler callback to perform collection tasks
     *
     * @param id task ID
     * @return execution result
     */
    @PutMapping("/runExecuteTask/{id}")
    public ResponseEntity<CommonResult<String>> runExecuteTask(@PathVariable("id") Long id,
            @RequestParam(value="instanceId", required=false) String instanceId) {
        if (id == null || id <= 0 || instanceId == null || !instanceId.matches("[1-9][0-9]{0,17}")) {
            return ResponseEntity.badRequest().body(CommonResult.error(400,
                    MessageUtils.message("mc.task.execute.id.format.error", id)));
        }
        try {
            if (mcTaskService.runDaDiscoveryTask(id, Long.valueOf(instanceId))) {
                return ResponseEntity.ok(CommonResult.success(MessageUtils.message("mc.task.execute.success", id)));
            }
        } catch (RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("Collection callback failed for task {}, type {}",
                    id, failure.getClass().getSimpleName());
        }
        // DolphinScheduler checks the HTTP status before reading the response body.
        return ResponseEntity.status(500).body(CommonResult.error(GlobalErrorCodeConstants.ERROR.getCode(),
                MessageUtils.message("mc.task.execute.fail", "task " + id)));
    }
}

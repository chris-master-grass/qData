package tech.qiantong.qdata.module.dpp.service.qa.impl;

import java.util.Map;
import org.quartz.CronExpression;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import tech.qiantong.qdata.common.exception.ServiceException;
import tech.qiantong.qdata.module.dpp.dal.dataobject.qa.DppQualityTaskDO;
import tech.qiantong.qdata.module.dpp.dal.mapper.qa.DppQualityTaskMapper;
import tech.qiantong.qdata.quartz.domain.ScheduleCommand;
import tech.qiantong.qdata.quartz.scheduler.ISchedulerAdapter;

/** Existing DolphinScheduler bindings remain owned by that scheduler. */
@Component("qualitySchedule")
public class QualitySchedule {
    private final ISchedulerAdapter adapter;
    private final JdbcTemplate db;
    private final DppQualityTaskMapper tasks;
    private final RestTemplate http;
    @Value("${qdata.quality.scheduler:DOLPHINSCHEDULER}")
    private String scheduler;
    @Value("${path.quality_url}")
    private String url;

    public QualitySchedule(ISchedulerAdapter adapter, JdbcTemplate db, DppQualityTaskMapper tasks) {
        this.adapter=adapter;
        this.db=db;
        this.tasks=tasks;
        SimpleClientHttpRequestFactory factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(15000);
        this.http=new RestTemplate(factory);
    }

    DppQualityTaskDO lock(Long id) {
        if (id==null || db.queryForList("SELECT id FROM dpp_quality_task WHERE id=? AND del_flag=0 FOR UPDATE",id).isEmpty())
            throw new ServiceException("质量任务不存在");
        return tasks.selectById(id);
    }

    boolean managed(DppQualityTaskDO task) {
        String code=task.getTaskCode();
        return ("Q:"+task.getId()).equals(code) || ("QUARTZ".equalsIgnoreCase(scheduler)
                && task.getSystemJobId()==null && (code==null || code.isEmpty() || "0".equals(code)));
    }

    void change(DppQualityTaskDO task,String status,String cron) {
        if (!"0".equals(status) && !"1".equals(status)) throw new ServiceException("无效任务状态");
        if (cron==null || !CronExpression.isValidExpression(cron)) throw new ServiceException("请设置有效调度周期");
        Long jobId=task.getSystemJobId();
        try {
            ScheduleCommand command=ScheduleCommand.builder().id(jobId).jobName("quality-"+task.getId())
                    .jobGroup("quality").cronExpression(cron).status(status).misfirePolicy("3")
                    .executionType("SERIAL_DISCARD").invokeTarget("qualitySchedule.run("+task.getId()+"L)").build();
            if (jobId==null) jobId=adapter.createSchedule(command);
            else if (!cron.equals(task.getCycle()) || !"0".equals(task.getStatus())) adapter.updateSchedule(command);
            ScheduleCommand target=ScheduleCommand.builder().id(jobId).build();
            if ("0".equals(status)) adapter.online(target);
            else adapter.offline(target);
        } catch (Exception ex) {
            throw new IllegalStateException("无法保存质量调度",ex);
        }
        db.update("UPDATE dpp_quality_task SET system_job_id=?,task_code=?,cycle=?,status=? WHERE id=?",
                jobId,"Q:"+task.getId(),cron,status,task.getId());
    }

    void remove(DppQualityTaskDO task) {
        if ("0".equals(task.getStatus())) throw new ServiceException("请先停用质量任务");
        if (task.getSystemJobId()!=null) adapter.delete(ScheduleCommand.builder().id(task.getSystemJobId()).build());
    }

    public void run(Long id) {
        DppQualityTaskDO task=tasks.selectById(id);
        if (task==null || !("Q:"+id).equals(task.getTaskCode()) || !"0".equals(task.getStatus())
                || !Boolean.TRUE.equals(task.getValidFlag())) throw new IllegalStateException("质量任务未启用");
        Map<?,?> result=http.exchange(url+"/runExecuteTask/{id}",HttpMethod.PUT,null,Map.class,id).getBody();
        if (result==null || !"200".equals(String.valueOf(result.get("code"))))
            throw new IllegalStateException("质量服务未接受任务");
    }
}

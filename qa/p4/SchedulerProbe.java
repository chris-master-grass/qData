import org.quartz.*;
import tech.qiantong.qdata.module.mc.utils.McTaskConverter;
import tech.qiantong.qdata.module.mc.utils.model.TaskSaveReqInput;
import org.quartz.impl.StdSchedulerFactory;
import java.util.*;
import java.util.concurrent.*;
import tech.qiantong.qdata.module.mc.controller.admin.job.McTaskExecutorJob;
import tech.qiantong.qdata.module.mc.controller.admin.task.McTaskExecutorController;
import tech.qiantong.qdata.module.mc.service.task.IMcTaskService;
import static org.springframework.test.util.ReflectionTestUtils.setField;
import static org.mockito.Mockito.*;

public class SchedulerProbe implements Job {
    static McTaskExecutorJob callback = new McTaskExecutorJob();
    static BlockingQueue<String> events=new LinkedBlockingQueue<>();
    public void execute(JobExecutionContext context) throws JobExecutionException {
        try {
            callback.runExecuteTask(5L);
            events.add("success"+context.getRefireCount());
        } catch (IllegalStateException failed) {
            events.add("failure"+context.getRefireCount());
            throw new JobExecutionException(failed,context.getRefireCount()==0);
        }
    }
    static void expect(String status) throws Exception {
        assert status.equals(events.poll(8,TimeUnit.SECONDS)):status;
    }
    public static void main(String[] args) throws Exception {
        var context = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        var messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("i18n/mc-messages");
        context.registerSingleton("messageSource", messages);
        setField(tech.qiantong.qdata.common.utils.spring.SpringUtils.class, "beanFactory",context);
        setField(McTaskConverter.class,"defaultURL","http://127.0.0.1/mc/taskExecutor/runExecuteTask/");
        var input=new TaskSaveReqInput();
        input.setId(75L);
        input.setNodeCode("87031");
        input.setName("青溪水位巡检");
        var definition=McTaskConverter.buildDsTaskSaveReq(input).getTaskDefinitionJson();
        var node=com.alibaba.fastjson2.JSON.parseArray(definition).getJSONObject(0);
        assert node.getInteger("failRetryTimes")==2;
        assert node.getJSONObject("taskParams").getString("url")
                .equals("http://127.0.0.1/mc/taskExecutor/runExecuteTask/75?instanceId=${system.workflow.instance.id}");
        var service=mock(IMcTaskService.class);
        var http=new McTaskExecutorController();
        setField(http,"mcTaskService",service);
        setField(callback,"mcTaskService",service);
        for(long i=1;i<=4;i++) {
            when(service.runDaDiscoveryTask(i,601L)).thenReturn(false,true);
            assert http.runExecuteTask(i,"601").getStatusCodeValue()==500;
            assert http.runExecuteTask(i,"601").getStatusCodeValue()==200;
        }
        when(service.runDaDiscoveryTask(5L)).thenReturn(true,false,true);
        var options=new Properties();
        options.setProperty("org.quartz.scheduler.instanceName","isolated");
        options.setProperty("org.quartz.threadPool.threadCount","1");
        options.setProperty("org.quartz.jobStore.class","org.quartz.simpl.RAMJobStore");
        var scheduler=new StdSchedulerFactory(options).getScheduler();
        try {
            var job=JobBuilder.newJob(SchedulerProbe.class).withIdentity("5").storeDurably().build();
            scheduler.addJob(job,false);
            scheduler.start();
            scheduler.triggerJob(job.getKey());
            expect("success0");
            var timer=TriggerBuilder.newTrigger().forJob(job).startAt(new Date(System.currentTimeMillis()+700)).build();
            scheduler.scheduleJob(timer);
            scheduler.pauseTrigger(timer.getKey());
            assert scheduler.getTriggerState(timer.getKey())==Trigger.TriggerState.PAUSED;
            assert events.poll(1200,TimeUnit.MILLISECONDS)==null;
            scheduler.resumeTrigger(timer.getKey());
            expect("failure0");expect("success1");
            verify(service,times(3)).runDaDiscoveryTask(5L);
            System.out.println("P4 OK callbacks 1-4, Quartz 5 manual, paused, timed failure, retry");
        } finally { scheduler.shutdown(true); }
    }
}

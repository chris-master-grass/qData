import org.quartz.*;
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
        var service=mock(IMcTaskService.class);
        var http=new McTaskExecutorController();
        setField(http,"mcTaskService",service);
        setField(callback,"mcTaskService",service);
        for(long i=1;i<=4;i++) {
            when(service.runDaDiscoveryTask(i)).thenReturn(false,true);
            assert http.runExecuteTask(i).getStatusCodeValue()==500;
            assert http.runExecuteTask(i).getStatusCodeValue()==200;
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

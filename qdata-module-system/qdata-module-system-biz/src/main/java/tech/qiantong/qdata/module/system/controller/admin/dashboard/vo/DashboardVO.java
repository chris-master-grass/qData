package tech.qiantong.qdata.module.system.controller.admin.dashboard.vo;

import lombok.Data;
import lombok.Value;

import java.util.List;
import java.util.Map;

@Value
public class DashboardVO {
    String updatedAt;
    List<String> dates;
    Map<String, Metric<Total>> totals;
    Map<String, Metric<Outcome>> monitors;
    Metric<List<Daily>> calls;
    Metric<List<Daily>> nodes;

    @Value
    public static class Metric<T> {
        String state;
        T data;
    }

    @Data
    public static class Total {
        private long total;
        private long recent;
        private long previous;
    }

    @Data
    public static class Outcome {
        private long positive;
        private long negative;
        private long unknown;
    }

    @Data
    public static class Daily {
        private int dayNumber;
        private long calls;
        private long successes;
        private long failures;
        private Long sharedRows;
        private long outputs;
        private long cleanings;
    }
}

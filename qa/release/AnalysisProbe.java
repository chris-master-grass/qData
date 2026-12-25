package tech.qiantong.qdata.ai.core.service.impl;

import java.time.LocalDate;
import java.util.List;
import tech.qiantong.qdata.common.exception.ServiceException;
import static tech.qiantong.qdata.ai.core.service.impl.AnalysisCatalog.*;

/** Offline boundary checks. HTTP, MySQL and SSE cases are in analysis_checks.py. */
public final class AnalysisProbe {
    private static void reject(Runnable work) {
        try { work.run(); }
        catch (ServiceException expected) { return; }
        throw new AssertionError("An invalid request was accepted");
    }

    public static void main(String[] args) throws Exception {
        Table table=new Table("reservoir","水库日调度",List.of(new Field("volume","库容","number"),
                new Field("name","水库","text"),new Field("day","调度日","date")));
        Dataset dataset=new Dataset("83","调度分析","7","水库调度",new Definition(List.of(table),List.of()));
        Selection selection=new Selection("83",List.of("reservoir.name","reservoir.day","reservoir.volume"),List.of(),null);
        Scope bound=bind(1L,dataset,"reservoir",selection,false);
        Selection saved=JSON.readValue(bound.binding(),Selection.class);
        if (!bound.equals(bind(1L,dataset,"reservoir",saved,true))) throw new AssertionError("Scope restore");
        reject(()->bind(2L,dataset,"reservoir",saved,true));
        reject(()->bind(1L,dataset,"reservoir",new Selection("83",List.of("reservoir.name"),List.of(),saved.revision()),true));
        reject(()->bind(1L,dataset,"reservoir",new Selection("83",List.of("reservoir.name","reservoir.name"),List.of(),null),false));
        LocalDate date=LocalDate.of(2026,12,25);
        String prior="""
            {"metrics":[{"op":"SUM","field":"reservoir.volume"}],"groups":["reservoir.name"],
             "window":{"field":"reservoir.day","days":30},"limit":10,"order":"DESC"}
            """;
        AnalysisQuery.compile(bound,prior,null,date);
        AnalysisQuery.compile(bound,"{\"compare\":\"YEAR\",\"grain\":\"MONTH\"}",prior,date);
        AnalysisQuery.compile(bound,"{\"order\":null,\"filters\":[{\"field\":\"reservoir.volume\",\"op\":\"GT\",\"value\":10}]}",prior,date);
        for (String bad:List.of(
                "SELECT 1","{}","{\"limit\":2}{}","{\"limit\":2,\"limit\":3}","{\"limit\":0}","{\"by\":2}",
                "{\"order\":\"DESC;DELETE\"}","{\"filters\":[{\"field\":\"reservoir.volume\",\"op\":\"EQ\",\"value\":\"1\"}]}",
                "{\"window\":{\"field\":\"reservoir.day\",\"days\":367}}",
                "{\"window\":{\"field\":\"reservoir.day\",\"start\":\"2026-03-01\",\"end\":\"2026-02-01\"}}",
                "{\"groups\":[\"reservoir.name;SELECT\"]}","{\"metrics\":[{\"field\":\"reservoir.name\",\"op\":\"AVG\"}]}",
                "{\"metrics\":[{\"field\":\"reservoir.volume\",\"op\":\"SLEEP\"}]}",
                "{\"metrics\":null}","{\"compare\":\"YEAR\",\"window\":null}","{\"reset\":true,\"order\":\"DESC\"}"))
            reject(()->AnalysisQuery.compile(bound,bad,prior,date));
        System.out.println("Analysis scope restore, 3 valid plans and 19 invalid scopes/plans OK");
    }
}

package tech.qiantong.qdata.ai.core.service.impl;

import com.alibaba.fastjson2.JSONObject;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

final class AnalysisReport {
    private AnalysisReport() {}

    private static String fmt(double n) {
        return BigDecimal.valueOf(n).setScale(3,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    static void timeline(JSONObject result,List<Map<String,Object>> rows,List<String> groups,List<String> measures,
                         List<String> labels,java.time.LocalDate start,java.time.LocalDate end,String grain) {
        if(rows.isEmpty()) return;
        var unit=switch(grain) {
            case "MONTH" -> java.time.temporal.ChronoUnit.MONTHS;
            case "YEAR" -> java.time.temporal.ChronoUnit.YEARS;
            default -> java.time.temporal.ChronoUnit.DAYS;
        };
        var date=unit==java.time.temporal.ChronoUnit.YEARS?start.withDayOfYear(1):
                unit==java.time.temporal.ChronoUnit.MONTHS?start.withDayOfMonth(1):start;
        int width=grain.equals("YEAR")?4:grain.equals("MONTH")?7:10;
        Map<String,Integer> axis=new LinkedHashMap<>();
        for(;!date.isAfter(end);date=date.plus(1,unit)) axis.put(date.toString().substring(0,width),axis.size());
        Map<List<String>,List<BigDecimal>> lines=new LinkedHashMap<>();
        for(var row:rows) {
            Integer index=axis.get(row.get("g0"));
            if(index==null) throw ObservationScope.denied();
            for(int i=0;i<measures.size();i++) {
                List<String> key=new ArrayList<>();
                for(int j=1;j<groups.size();j++) key.add(String.valueOf(row.get(groups.get(j))));
                if(measures.size()>1) key.add(labels.get(groups.size()+i));
                if(!lines.containsKey(key) && lines.size()>=64) {
                    result.put("msg",result.getString("msg")+"。系列超过 64 条，请缩小查询范围后查看趋势");
                    return;
                }
                lines.computeIfAbsent(key,k->new ArrayList<>(Collections.nCopies(axis.size(),null)))
                        .set(index,(BigDecimal)row.get(measures.get(i)));
            }
        }
        result.put("dataType",2);
        result.put("chatData",Map.of("xAxisData",List.copyOf(axis.keySet()),"yAxisDataArr",List.copyOf(lines.values()),
                "titles",lines.keySet().stream().map(k->String.join(" / ",k)).toList()));
        result.put("msg",result.getString("msg")+"。趋势图中未返回的时段留空");
    }

    static void describe(JSONObject result,List<Map<String,Object>> rows,List<String> groups,List<String> measures,
                         List<String> labels,boolean time,boolean region,boolean share,boolean compare) {
        List<String> names=rows.stream().map(row->groups.isEmpty()?"合计":groups.stream()
                .map(k->row.get(k).toString()).collect(Collectors.joining(" / "))).toList();
        List<List<BigDecimal>> series=measures.stream().map(m->rows.stream()
                .map(r->(BigDecimal)r.get(m)).toList()).toList();
        List<String> titles=List.copyOf(labels.subList(groups.size(),labels.size()));
        boolean pie=share && series.size()==1 && rows.size()>=2 && rows.size()<=10 && !result.getBooleanValue("truncated")
                && series.get(0).stream().allMatch(n->n!=null && n.signum()>=0)
                && series.get(0).stream().anyMatch(n->n.signum()>0);
        int chart=groups.isEmpty() && series.size()==1 ? 4 : time ? 2 : pie ? 3 : region && series.size()==1 ? 5 : 1;
        result.put("dataType",chart);
        result.put("chatData",Map.of("xAxisData",names,"yAxisDataArr",series,"titles",titles));
        StringJoiner notes=new StringJoiner("。");
        if (result.getBooleanValue("truncated")) notes.add("仅分析返回的前 "+rows.size()+" 组");
        int count=compare ? series.size()/2 : series.size();
        for (int i=0;i<count;i++) {
            var values=series.get(i);
            String label=titles.get(i);
            var sorted=values.stream().filter(Objects::nonNull).sorted().toList();
            int size=sorted.size();
            if (size==0) { notes.add(label+"暂无数据"); continue; }
            BigDecimal lo=sorted.get(0),hi=sorted.get(size-1);
            if (size==1) notes.add(names.get(values.indexOf(lo))+" "+label+" "+fmt(lo.doubleValue()));
            else {
                notes.add(label+"最大值 "+fmt(hi.doubleValue())+"（"+names.get(values.indexOf(hi))+"），最小值 "
                        +fmt(lo.doubleValue())+"（"+names.get(values.indexOf(lo))+"）");
                if (time && values.get(0)!=null && values.get(values.size()-1)!=null) {
                    double change=values.get(values.size()-1).subtract(values.get(0)).doubleValue();
                    notes.add("首末期"+(change==0?"持平":(change>0?"上升 ":"下降 ")+fmt(Math.abs(change))));
                }
                if (size>=5) {
                    double q1=sorted.get((size-1)/4).doubleValue(), q3=sorted.get((size-1)*3/4).doubleValue();
                    for (int j=0;j<values.size();j++) {
                        if (values.get(j)==null) continue;
                        double v=values.get(j).doubleValue();
                        if (v<q1-1.5*(q3-q1) || v>q3+1.5*(q3-q1)) {
                            notes.add("四分位距异常点 "+names.get(j)+"（"+fmt(v)+"）");
                            break;
                        }
                    }
                }
            }
            if (compare) {
                int matched=0;
                for (int j=0;j<values.size();j++) {
                    BigDecimal a=values.get(j),b=series.get(i+count).get(j);
                    if (a==null || b==null) continue;
                    if (++matched<=3) notes.add(names.get(j)+"较"+titles.get(i+count)
                            +(b.signum()==0?"基期为零，差值 "+fmt(a.doubleValue()):
                            "变化 "+fmt(a.subtract(b).doubleValue()/b.abs().doubleValue()*100)+"%"));
                }
                if (matched==0) notes.add("没有可比基期数据");
            }
        }
        if (count>=2) {
            double x=0,y=0,xx=0,yy=0,xy=0;
            int n=0;
            for (int j=0;j<names.size();j++) {
                if (series.get(0).get(j)==null || series.get(1).get(j)==null) continue;
                double a=series.get(0).get(j).doubleValue(), b=series.get(1).get(j).doubleValue();
                n++; x+=a; y+=b; xx+=a*a; yy+=b*b; xy+=a*b;
            }
            double denom=Math.sqrt((n*xx-x*x)*(n*yy-y*y));
            if (n>=3 && denom>0 && Double.isFinite(denom))
                notes.add(titles.get(0)+"与"+titles.get(1)+"的相关系数 "+fmt((n*xy-x*y)/denom)+"（"+n+" 组）");
        }
        result.put("msg",notes.toString());
    }
}

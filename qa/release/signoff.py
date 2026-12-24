"""Prepare and check a candidate-specific evidence packet. Never grants permissions or publishes."""
import argparse
import csv
from datetime import datetime, timezone
from hashlib import sha256
from pathlib import Path
import re
import subprocess
import sys

BASE=Path(__file__).resolve().parents[1]
REVIEWS=BASE/'release'/'fields.csv'
COLUMNS=['结论','审核人','时间','单号','证据文件','证据SHA256']
CHECKS={
    'D5-端点':'核对批准的端点和模型、只读库授权、项目成员及流式查询结果，复核撤权',
    'D6-分级':'确认 L1 至 L4 定义、适用范围、13 条字段处理结果和白名单',
    'D0-部署':'确认部署版本、迁移摘要、备份恢复点、缓存隔离及真实服务健康',
    'D1-首页':'核对五项指标与角色切换，复核异步统计',
    'D2-调度':'核对 Worker 直连与独立 Quartz 库的执行、暂停和重试',
    'D3-质量':'核对业务页面、错误数据处置、报告和资产评分',
    'D4-网关':'经部署网关复测应用凭证、四接口、审核列、撤权与限流',
    'D5-问数':'在目标环境复测同题、跨用户和跨项目拒绝、导出与会话',
    'D6-出口':'按逐项审批结果验证预览、导出、API 和问数，未获批字段维持限制',
    'D0-决策':'确认候选提交、合并记录、业务验收意见和发布或延期决定'
}

def fields():
    with REVIEWS.open(encoding='utf-8-sig',newline='') as f:
        rows=list(csv.DictReader(f))
    if len(rows)!=13 or {int(row['绑定ID']) for row in rows}!=set(range(1,14)):
        raise ValueError('字段基线不完整')
    return rows

def template(sha,environment):
    common={'候选提交':sha,'部署环境':environment}
    checks=[dict(common,检查项=k,核验内容=v) for k,v in CHECKS.items()]
    return {'验收.csv':checks,'分级.csv':[{**common,**r} for r in fields()]}

def init(folder,sha,environment):
    folder.mkdir(parents=True,exist_ok=False)
    for name,rows in template(sha,environment).items():
        with (folder/name).open('x',encoding='utf-8-sig',newline='') as f:
            writer=csv.DictWriter(f,fieldnames=[*rows[0],*COLUMNS])
            writer.writeheader()
            writer.writerows(rows)

def evidence(row,folder):
    if not all((row.get(key) or '').strip() for key in COLUMNS): return '缺少结论或凭证'
    if any(re.search('^SIM-|待定|待签|待确认|待填写|未指定|^TBD$',row[key].strip(),re.I)
           for key in ('审核人','单号')): return '审核人或单号未确认'
    try:
        date=datetime.fromisoformat(row['时间'].replace('Z','+00:00'))
        if date.tzinfo is None or date>datetime.now(timezone.utc): return '签收时间无效'
        path=(folder/row['证据文件']).resolve()
        if not path.is_relative_to(folder.resolve()) or not path.is_file() or not path.stat().st_size:
            return '缺少包内证据'
        if path.name in ('验收.csv','分级.csv'): return '不能用登记表自身作为证据'
        if sha256(path.read_bytes()).hexdigest()!=row['证据SHA256'].lower(): return '证据摘要不符'
    except (OSError,ValueError,RuntimeError):
        return '时间或证据文件无效'
    return None

def check(folder,sha,environment):
    issues=[]
    reviewed=[]
    final=None
    for name,rows in template(sha,environment).items():
        key='检查项' if name=='验收.csv' else '绑定ID'
        try:
            with (folder/name).open(encoding='utf-8-sig',newline='') as f:
                reader=csv.DictReader(f)
                if reader.fieldnames!=[*rows[0],*COLUMNS]:
                    issues.append(name+' 表头不符')
                    continue
                actual=list(reader)
        except (OSError,UnicodeError,csv.Error):
            issues.append(name+' 未提供或不可读')
            continue
        if len(actual)!=len(rows) or {r.get(key) for r in actual}!={r[key] for r in rows}:
            issues.append(name+' 项目重复、缺失或超出范围')
            continue
        by_id={r[key]:r for r in actual}
        for expected in rows:
            index=expected[key]
            item=by_id[index]
            if None in item or any(item.get(k)!=v for k,v in expected.items()):
                issues.append(name+' '+index+' 版本、环境或基线不符')
                continue
            allowed={'同意','维持限制'} if name=='分级.csv' else {'同意发布'} if index=='D0-决策' else {'通过'}
            reason=evidence(item,folder)
            if reason or item['结论'] not in allowed:
                issues.append(name+' '+index+' '+(reason or '未通过'))
                continue
            stamp=datetime.fromisoformat(item['时间'].replace('Z','+00:00'))
            if index=='D0-决策': final=stamp
            else: reviewed.append(stamp)
    if final and any(t>final for t in reviewed): issues.append('最终决定早于分项检查，请重新复核')
    return issues

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('action',choices=['init','check'])
    parser.add_argument('folder',type=Path)
    parser.add_argument('--environment',required=True)
    args=parser.parse_args()
    if not re.fullmatch(r'[\w.-]{1,64}',args.environment): parser.error('使用部署环境标识，不填写网址或凭据')
    sha=subprocess.check_output(['git','rev-parse','HEAD'],cwd=BASE,text=True).strip()
    if args.action=='init':
        init(args.folder,sha,args.environment)
        print('已生成待签收清单',sha)
        return 0
    issues=check(args.folder,sha,args.environment)
    if issues:
        print('暂缓发布',sha,*issues,sep='\n')
        return 1
    print('材料完整，需由发布负责人核实原始凭证。未执行部署。',sha)
    return 0

if __name__=='__main__': sys.exit(main())

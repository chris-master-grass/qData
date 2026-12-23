import assert from "node:assert/strict";
import { createRequire } from "node:module";
import test from "node:test";
import { qualityLabels } from "../../qdata-ui/src/views/da/quality/labels.js";
import { coversTargets, mergeImportedRule, removeItem } from "../../qdata-ui/src/views/da/quality/qualityTask/plan.js";
import { reportWorkbook, ruleAlert, summarize } from "../../qdata-ui/src/views/da/quality/qualityTaskLog/report.js";

const xlsx = createRequire(new URL("../../qdata-ui/package.json", import.meta.url))("xlsx");
const labels = qualityLabels("zh-CN");
const run = { id: 7, qualityId: 1, name: "检查", successFlag: "0", score: 0 };
const row = (level, problems) => ({
  taskLogId: "7", rule: JSON.stringify({ warningLevel: level, evaluateName: "=1+1" }),
  total: 10, problemTotal: problems, proportion: problems * 10,
});

function reopen(log, rows) {
  const original = reportWorkbook(xlsx, log, rows, labels);
  const file = xlsx.write(original, { type: "buffer", bookType: "xlsx" });
  const book = xlsx.read(file);
  assert.deepEqual(book.SheetNames, ["汇总", "规则明细", "告警"]);
  return book.SheetNames.map(name => xlsx.utils.sheet_to_json(book.Sheets[name], { header: 1 }));
}

test("同名表按数据源区分，重新导入保留已保存的编号和告警级别", () => {
  const target = { datasourceId: 1, tableName: "level" };
  const other = { ...target, datasourceId: 2 };
  const rules = [{ ...target, id: 11, name: "检查", warningLevel: "0", ruleName: "检查", evaColumn: "a" }];
  const imported = { ...rules[0], id: undefined, warningLevel: "2" };
  assert.equal(coversTargets([target, other], rules), false);
  assert.equal(mergeImportedRule(rules, imported), false);
  assert.equal(rules[0].id, 11);
  assert.equal(rules[0].warningLevel, "0");
  assert.equal(mergeImportedRule(rules, { ...imported, ...other }), true);
  assert.equal(coversTargets([target, other], rules), true);
  assert.deepEqual(rules.map(r => r.name), ["检查", "检查_2"]);
  const removed = [];
  removeItem(rules, rules.filter(r => r.datasourceId === 2)[0], removed);
  assert.deepEqual(removed, []);
  removeItem(rules, rules[0], removed);
  assert.deepEqual(removed, [11]);
  assert.equal(coversTargets([], []), false);
});

test("只按正异常数告警，旧记录缺失级别时不猜测", () => {
  const rows = [row(0, 1), row("1", 2), row("2", 3), row(2, 0), { ...row(2, 4), rule: "{" }];
  assert.deepEqual(rows.map(ruleAlert), [0, 1, 2, null, 3]);
  assert.deepEqual(summarize(rows), { checks: 50, problems: 10, counts: [1, 1, 1, 1] });
  assert.equal(summarize([row(0, -1)]).problems, null);
  assert.equal(summarize([]).checks, null);
  const [, results, alerts] = reopen({ ...run, score: 80 }, rows);
  assert.equal(results.length, 6);
  assert.equal(results[1][0], "=1+1");
  assert.deepEqual(alerts.slice(1).map(r => r[7]), ["一般", "告警", "严重", "未分级"]);
});

test("零分、满分和缺失结果分开处理，禁止混入其他执行", () => {
  const [summary] = reopen(run, [row(2, 10)]);
  assert.equal(Object.fromEntries(summary)["质量评分"], 0);
  const [ok, , alerts] = reopen({ ...run, score: 100 }, [row(2, 0)]);
  assert.equal(Object.fromEntries(ok)["质量评分"], 100);
  assert.equal(alerts.length, 1);
  assert.throws(() => reportWorkbook(xlsx, run, [{ ...row(0, 1), taskLogId: 9 }], labels));
});

test("执行失败独立记录，不给部分结果打分，保留已经产生的告警", () => {
  for (const rows of [[], [row("2", 1)]]) {
    const [summary, results, alerts] = reopen({ ...run, successFlag: "1" }, rows);
    assert.equal(Object.fromEntries(summary)["质量评分"], "-");
    assert.equal(results.length, 1 + rows.length);
    assert.equal(alerts.length, 2 + rows.length);
    assert.equal(alerts[1][0], "执行失败");
  }
});

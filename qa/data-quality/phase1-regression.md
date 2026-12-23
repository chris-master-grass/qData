# D3 第一阶段稽查规则回归

2026-12-23 在本地 MySQL 8.0.46 与达梦 8 验证。MySQL 原表达式按二进制匹配站码，触发错误 3995。改为文本匹配并通过 `'c'` 显式区分大小写。只读查询源表，未运行正式质量任务或回写数据。

## 水位表对照

在独立 JVM 中用 Spring MockMvc 调用质量服务的正常、异常明细接口。数据源按本地登记配置加载，使用实际服务、SQL 生成器和数据库连接。每组取第一页 1,000 行，逐一比对独立 SQL 的正常和异常 ID 集合，再核对生成的统计 SQL 的总数和异常数。16 组均一致。下表为正常数 / 异常数。

| 规则 | 条件 | MySQL hyd_water_level | 达梦 ODS_HYD_WATER_LEVEL |
| --- | --- | ---: | ---: |
| 水位范围 | WATER_LEVEL_M 在 100 至 200 之间，含边界 | 559 / 440 | 0 / 1000 |
| 组合唯一性 | STATION_CODE、OBS_TIME 联合唯一 | 999 / 0 | 1000 / 0 |
| 字段组完整性 | 站码和观测时间均非空 | 999 / 0 | 1000 / 0 |
| 枚举 | QUALITY_CODE 仅允许 1 | 0 / 999 | 0 / 1000 |
| 时间顺序 | OBS_TIME 早于 CREATED_AT | 999 / 0 | 967 / 33 |
| 字段长度 | STATION_CODE 长度 1 至 10 | 999 / 0 | 1000 / 0 |
| 小数精度 | 水位按库内表达式恰好两位小数，不跳过整数 | 0 / 999 | 75 / 925 |
| 字符校验 | 站码仅允许英文字母、数字及下划线 | 999 / 0 | 1000 / 0 |

## 字符边界

使用以下 11 条合成数据，用 SELECT 与 UNION ALL 构造临时查询结果。按编号对照生成的正常明细、异常明细和统计 SQL，不建表。

~~~text
1 "AB_12"    2 "ab_12"    3 "A-1"    4 "A B"    5 "水位"    6 ""
7 NULL       8 "0"        9 "_"     10 " AB"   11 "A'B"
~~~

| 正则 | 忽略 NULL | 预期正常编号 | MySQL 正常 / 异常 | 达梦正常 / 异常 |
| --- | --- | --- | ---: | ---: |
| `^[A-Za-z0-9_]+$` | 否 | 1、2、8、9 | 4 / 7 | 4 / 6 |
| `^[A-Za-z0-9_]+$` | 是 | 1、2、7、8、9 | 5 / 6 | 5 / 5 |
| `^[A-Z0-9_]+$` | 否 | 1、8、9 | 3 / 8 | 3 / 7 |
| `^[A-Z0-9_]+$` | 是 | 1、7、8、9 | 4 / 7 | 4 / 6 |

达梦对照发现，编号 6 的空字符串与 NULL 不同，REGEXP_LIKE 以及其否定均返回未知，导致两类明细都漏掉该行。四组统计总数均为 11，异常数各少 1。编号 7 的 NULL 在两库均按配置处理。该问题未出现在水位表样本中。

单值检测对每条正则分别传入 10 个非 NULL 样本，两库各 20 次均符合预期。MySQL 另用 `^O'\d+$` 核对单引号及反斜杠，仅 `O'23` 通过，`o'23`、`O'xx`、`O'd` 均未通过。非法正则 `[` 在 MySQL 单值、正常明细、异常明细三条路径均抛出查询异常。本轮未验证调度任务的失败状态和评分。

## 重启后复验

QualityApplication 重启后，直接向 8083 发送请求。两库 8 种规则共 32 次明细请求均返回 HTTP 200，记录 ID 集合与独立查询一致，统计 SQL 的结果与上表一致。两个测试类共 8 个用例通过。

- 改用 `^.*[02468]$` 限制站码末位，确保异常明细有数据。MySQL 正常 499 条、异常 500 条，达梦正常 500 条、异常 500 条。两库均与按末位字符独立筛选的结果一致。
- 恢复原站码规则，每页 100 条。第 1、10、11 页 MySQL 分别为 100、99、0 条，达梦为 100、100、0 条。首末页 ID 无重叠。
- 单值检测共 44 次，结果符合预期。故意传入非法正则 `[` 时，MySQL 三个接口均返回 HTTP 500。达梦空字符串漏计的现象在合成样本上仍可复现，本次保留达梦原实现。

复验 MySQL 时，对以下两个 POST 接口使用同一份请求，分别检查 data.dataList。当前样表应返回 999 行和 0 行。若样表更新，以实际独立查询为准。

~~~text
/quality/qualityTaskExecutor/generateValidationValidDataSql
/quality/qualityTaskExecutor/generateValidationErrorDataSql
~~~

~~~json
{
  "dataId": "7",
  "tableName": "hyd_water_level",
  "evaColumn": "STATION_CODE",
  "ruleType": "CHARACTER_VALIDATION",
  "config": {"regex": "^[A-Za-z0-9_]+$", "ignoreNullValue": false},
  "pageNum": 1,
  "pageSize": 1000
}
~~~

~~~sql
SELECT id, CASE WHEN station_code IS NOT NULL
                     AND LENGTH(station_code) > 0
                     AND NOT REGEXP_LIKE(station_code, '[^A-Za-z0-9_]')
                THEN 1 ELSE 0 END AS is_valid
FROM hydrology.hyd_water_level;
~~~

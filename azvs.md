# qData 本地开发与演示库

> **新电脑从这里开始**　请按 [本地分步部署流程](dev/README.md) 操作。下文记录原有主机的扩展演示环境，依赖未入库的 docker 目录。

以下命令使用本机的 Docker Desktop。在项目的 `docker` 目录执行：

```bash
cd /storage/project_qData/qData/docker
docker context show
```

当前环境的 Docker context 为 `desktop-linux`。项目目前在 Git 中忽略 `docker/`，从新检出目录重建时，需要一并取回本地的 Compose 文件、`.env` 和 `demo/` 等挂载文件。

## 日常启动

先启动主服务依赖的基础容器。前端和 Java 服务按开发配置在 Vite、IDEA 中单独运行。

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml up -d mysql redis rabbitmq neo4j
```

按要使用的数据源启动对应演示库：

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml --profile oracle up -d oracle11g
docker --context desktop-linux compose -f docker-compose-mysql.yml --profile dm8-demo up -d dm8-demo
```

| 宿主机连接 | 用途 |
| --- | --- |
| `127.0.0.1:3306` | MySQL 平台库 `qdata` 和水文演示库 `hydrology` |
| `127.0.0.1:1521` | Oracle 水质监测，qData 中数据库名称为 `ORACLE_DEMO`，页面显示的模式名称字段为 SID `xe` |
| `127.0.0.1:15236` | 达梦的 `ODS`、`DWD`、`DWS`、`ADS` 和 `WATER_TP` |

## 在 IDEA 中启动 Java 服务

本机用 IDEA 打开 `/storage/project_qData/qData`。先启动上面的 Docker 依赖。需要执行数据质量任务时，也要启动下一节的调度组件和 MongoDB。

三个服务都停止时，选 **qData 全部启动** 一次运行三个后端。已有服务在运行时，只启动缺少的 Spring Boot 配置。前端仍在 `qdata-ui` 目录用 `npm run dev` 启动，访问 [http://127.0.0.1:32001/](http://127.0.0.1:32001/)。

| Spring Boot 配置 | IDEA 模块 | 端口 |
| --- | --- | --- |
| `QDataApplication` | `qdata-server` | 8080 |
| `QualityApplication` | `qdata-service-quality` | 8083 |
| `QDataAiApplication` | `qdata-ai-server` | 8087 |

本机的 `.idea/` 已保存这些配置，Git 会忽略该目录。三个服务都使用项目 SDK **Temurin 17** 和默认的 `dev` 环境，工作目录为项目根目录。Maven 保留主项目和质量服务的 Java 8 字节码目标，AI 服务的字节码目标为 17。

如果重建 IDEA 项目，需要同时加载根目录和 `qdata-service-ai/` 下的两个 `pom.xml`。将 Project SDK 设为 17，模块继承项目 SDK。只改运行配置的 JRE 仍可能让 AI 模块用 JDK 8 编译。主项目的证书工具依赖 `sun.security.x509`，本机已在 Java Compiler 中关闭 `Use '--release' option for cross-compilation`，并在主服务的 VM options 保留 `--add-exports=java.base/sun.security.x509=ALL-UNNAMED` 和 `-Doracle.jdbc.timezoneAsRegion=false`。主服务和质量服务还使用 `--add-opens=java.base/java.lang.invoke=ALL-UNNAMED` 兼容 MyBatis-Plus。

## 运行数据质量任务

先启动并等待 DolphinScheduler 的 PostgreSQL 导入内置工作流，再启动调度组件和存储异常明细的 MongoDB：

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml --profile local \
  up -d --wait dolphinscheduler-postgresql
docker --context desktop-linux compose -f docker-compose-mysql.yml --profile local \
  up -d mongodb dolphinscheduler-api dolphinscheduler-master dolphinscheduler-worker
```

主服务配置使用 DolphinScheduler「数据质量」项目 `147372832245312`。新任务的回调通过 `host.docker.internal:8083` 访问宿主机上的质量服务。Worker 也将原工作流使用的 `qdata-service-quality` 映射到宿主机。修改主服务的 `application-dev.yml` 后，需要重新运行 IDEA 中的 `QDataApplication` 才会应用配置。

在 qData 的 **数据资产 → 数据质量 → 数据质量任务**，对 `水文监测水位数据（原始库）_ods_hyd_water_level_20250922160649` 点 **执行一次**。任务完成后，在 **质量任务日志** 找到这次执行，打开详情并查看规则的异常明细。该演示任务检查 `ODS.ODS_HYD_WATER_LEVEL` 中水位是否在 100 到 200 之间，初始演示数据有 1000 条不符合规则。

DolphinScheduler 首次加载演示库后会恢复种子库中遗留的流程实例，可能自动生成质量日志。验证页面手动执行时，按点击时间查看新日志。

## 重启、重建与备份

修改 Compose 后，重新执行对应的 `up -d` 即可让 Compose 应用变更。明确要重建两个演示容器时执行：

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml \
  --profile oracle --profile dm8-demo up -d --force-recreate --no-deps oracle11g dm8-demo
```

- Oracle 和达梦当前没有独立的数据卷。删除或重建容器会丢失容器内后来写入的数据。Oracle 的启动脚本还会在普通容器重启时重跑演示 SQL，删除并重建 `ORACLE_DEMO`。
- MySQL 的 `/var/lib/mysql` 当前使用匿名卷。有现存容器时，普通 `up` 及 `up --force-recreate` 会沿用已挂载的卷。先执行 `down` 再 `up` 时，旧匿名卷不会自动挂回。需要保留平台配置和水文演示数据时，先备份；`down -v` 会删除相关卷。

备份当前的 `qdata` 和 `hydrology` 到用户目录：

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml exec -T mysql sh -c \
  'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump --protocol=socket -uroot --single-transaction --databases qdata hydrology' \
  > "$HOME/qdata-dev-backup.sql"
```

只重建 MySQL 容器并沿用现有数据卷时，备份后执行：

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml \
  up -d --force-recreate --no-deps mysql
```

需要恢复时，先启动目标 MySQL，再执行以下命令。备份会覆盖目标库里的同名表。

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml exec -T mysql sh -c \
  'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql --protocol=socket -uroot --default-character-set=utf8mb4' \
  < "$HOME/qdata-dev-backup.sql"
```

## MySQL 水文演示数据

MySQL 数据目录为空时会从 `database/mysql/init/` 初始化 qData 平台库。水文演示数据从下面的 SQL 单独导入。仅在首次导入或明确要重置 `hydrology` 时执行，脚本会重建同名演示表。

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml exec -T mysql sh -c \
  'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql --protocol=socket -uroot --default-character-set=utf8mb4' \
  < demo/mysql/init/init.sql
```

校验以下查询应返回两张表各 999 行：

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml exec -T mysql sh -c \
  'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql --protocol=socket -uroot --batch' <<'SQL'
SELECT 'hyd_water_level' AS table_name, COUNT(*) AS row_count FROM hydrology.hyd_water_level
UNION ALL SELECT 'hyd_station', COUNT(*) FROM hydrology.hyd_station;
SQL
```

## Oracle 水质演示数据

启动 Oracle 后，镜像会自动导入 `demo/oracle/seed.sql`。等实例打开、导入完成后，以下查询应分别返回 1,500、2,000、3,000 行。qData 的测试连接若报 `ORA-01882`，在 IDEA 主服务 `QDataApplication` 的 **VM options** 添加 `-Doracle.jdbc.timezoneAsRegion=false`，然后重新运行主服务。

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml --profile oracle \
  exec -T --user oracle oracle11g sh -c \
  'export ORACLE_HOME=/u01/app/oracle/product/11.2.0/xe ORACLE_SID=XE; exec "$ORACLE_HOME/bin/sqlplus" -s -L "/ as sysdba"' <<'SQL'
WHENEVER SQLERROR EXIT SQL.SQLCODE
SELECT 'WQ_SECTION' AS table_name, COUNT(*) AS row_count FROM ORACLE_DEMO.WQ_SECTION
UNION ALL SELECT 'WQ_SAMPLE', COUNT(*) FROM ORACLE_DEMO.WQ_SAMPLE
UNION ALL SELECT 'WQ_RESULT', COUNT(*) FROM ORACLE_DEMO.WQ_RESULT;
EXIT;
SQL
```

## 达梦演示数据

新容器首次启动会自动导入 `demo/dm8/init-qdata.sql`，初始化五个模式。看到日志中的 `First-run initialization finished.`（amd64 镜像）后，校验每个模式的代表表：

```bash
docker --context desktop-linux compose -f docker-compose-mysql.yml --profile dm8-demo \
  exec -T dm8-demo sh -c \
  'disql=/home/dmdba/dmdb/bin/disql; [ -x "$disql" ] || disql=/home/dmdba/dmdbms/bin/disql; exec "$disql" "$QDATA_USER/$QDATA_PWD@127.0.0.1:5236"' <<'SQL'
WHENEVER SQLERROR EXIT SQL.SQLCODE
SELECT 'ODS' AS schema_name, COUNT(*) AS row_count FROM ODS.ODS_HYD_WATER_LEVEL
UNION ALL SELECT 'DWD', COUNT(*) FROM DWD.DWD_DIM_STATION
UNION ALL SELECT 'DWS', COUNT(*) FROM DWS.DWS_WATER_LEVEL_DAILY_AGG
UNION ALL SELECT 'ADS', COUNT(*) FROM ADS.ADS_WATER_LEVEL_WARNING_BOARD
UNION ALL SELECT 'WATER_TP', COUNT(*) FROM WATER_TP.STATION;
EXIT;
SQL
```

代表表的预期行数为 `ODS=1000`、`DWD=500`、`DWS=500`、`ADS=200`、`WATER_TP=504`。

原版 SQL 最后的 `ADS_WATER_LEVEL_WARNING_BOARD` 数据块缺少 `disql` 的 `/` 执行分隔符。**仅在上面查到 `ADS=0` 时**，执行下面的命令，从原版 SQL 提取这段并补跑。执行后再次校验，预期为 200 行。

```bash
(
  set -o pipefail
  awk '
    BEGIN { print "WHENEVER SQLERROR EXIT SQL.SQLCODE ROLLBACK" }
    /^-- 7\) ADS_WATER_LEVEL_WARNING_BOARD/ { block = 1; next }
    block { print }
    block && /^END;[[:space:]]*$/ {
      print "/\nCOMMIT;\nEXIT;"
      found = 1
      exit
    }
    END { if (!found) exit 1 }
  ' demo/dm8/init-qdata.sql |
    docker --context desktop-linux compose -f docker-compose-mysql.yml --profile dm8-demo \
      exec -T dm8-demo sh -c \
      'disql=/home/dmdba/dmdb/bin/disql; [ -x "$disql" ] || disql=/home/dmdba/dmdbms/bin/disql; exec "$disql" "$QDATA_USER/$QDATA_PWD@127.0.0.1:5236"'
)
```

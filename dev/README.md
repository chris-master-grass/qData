# qData 本地开发部署流程

Windows 与 Linux 使用相同的源码。**Docker 只启动中间件，Java 和前端在本机运行。** 可以分步启动、重启和调试。第一次做首页、元数据等常规开发，先走第 1–5 节。需要质量服务或 AI 时再看第 6 节。

从第 2 节开始，所有命令都在含根 `pom.xml` 的仓库根目录执行。Windows 使用 PowerShell，Linux 使用 Bash。每行单独执行，报错先停下处理。全程无需改 YAML、前端环境文件或 IDE 项目文件。

第二批修复的升级、审核权限和持久化调度开关见[操作与复测说明](../qa/release/FIX-07-12.md)。

## 1. 准备工具并取得源码

| 工具 | 本项目使用方式 |
|---|---|
| Git | Windows 安装 Git for Windows，Linux 使用发行版 Git。用自己的 GitHub 账号取得读取权限 |
| Docker | Windows 用 Docker Desktop 的 Linux 容器，Linux 用 Docker Engine 或 Desktop。使用含 `up --wait` 的 Compose 插件，建议 2.24 以上 |
| JDK 与 Maven | JDK 17，Maven 3.6.3 或已验证的 3.9.x。主工程按 Java 8 目标编译，独立 AI 工程需要 17 |
| Node.js 与 npm | Node.js 22.x 和 npm 10.x。PowerShell 若阻止运行 npm.ps1，下面用 `npm.cmd` 代替 `npm` 即可 |

在新终端检查工具。重点确认 `mvn -v` 的 Java version 也为 17，`docker version` 有 Server 信息。首次安装需要能读取镜像仓库、Maven 仓库、npm 和 GitHub。

```text
git --version
java -version
mvn -v
node -v
npm -v
docker version
docker compose version
```

在自己有写权限的短路径下克隆，例如 `D:\src` 或 `~/src`。每个开发者使用自己的克隆。Windows 原生工具和 WSL 任选一套，在同一套环境内完成安装、编译和运行。

```text
git clone -o gitmain -b main https://github.com/chris-master-grass/qData.git
cd qData
git status -sb
git rev-parse HEAD
```

已有克隆可直接进入仓库。先用 `git remote -v` 核对地址。普通克隆的远程常叫 `origin`，后文 Git 命令替换成实际名称即可。

## 2. 首次生成本地配置

```text
npm --prefix dev ci --ignore-scripts
node dev/init.mjs
```

第一行按锁文件安装用于生成本地登录密码哈希的依赖。第二行只在 `dev/.local/` 生成配置、随机密码、Java 参数及本地数据库初始化片段，不会启动服务。再次运行保留原来的项目标识、密码和端口。不要把这个目录发给同事。

| 程序 | 默认本机端口 |
|---|---|
| 前端、主服务 | 32001、8080 |
| 质量服务、AI 服务 | 8083、8087 |
| MySQL、Redis、RabbitMQ、Neo4j Bolt | 13306、16379、15673、17687 |
| MongoDB（按需） | 27018 |

已有端口被占用时，**第一次**就将上面的 `node dev/init.mjs` 换成 `node dev/init.mjs 2000`。表中各端口统一加 2000，例如前端为 34001，主服务为 10080。以命令输出为准。已初始化的目录不会因再次执行命令切换到另一套数据卷。停掉冲突进程或另建独立克隆并选用其他偏移量。不要直接删除原来的配置。

## 3. 启动独立的基础服务

```text
docker compose --env-file dev/.local/compose.env -f dev/compose.yaml up -d --wait --wait-timeout 1200
docker compose --env-file dev/.local/compose.env -f dev/compose.yaml ps
```

等 mysql、redis、rabbit、graph 全部显示 healthy 再启动后端。首次需要下载镜像、创建数据卷和导入 SQL，可能持续数分钟。可在第二个终端执行第 4 节。遇到等待超时先查 `ps` 和日志，不要重复导入 SQL。

```text
docker compose --env-file dev/.local/compose.env -f dev/compose.yaml logs --tail 40 mysql
```

MySQL 仅在全新数据卷中按顺序执行临时导入参数、[已有初始化 SQL](../sql/mysql/initialization/latest初始化.sql)、本地账号设置及[第一阶段增量脚本](../qa/release/FIX-01-06.md)。原始 SQL 包含删表语句，切勿向已有库手动重放。开发环境只启用示例管理员，停用其他预置用户。初始化不复制任何人的运行数据库。不要把本地 Docker 项目名改成共享环境的名称。

## 4. 安装前端依赖并编译主服务

```text
npm --prefix qdata-ui ci
mvn -B -DskipTests -pl qdata-server -am install
```

检查 Maven 输出 `BUILD SUCCESS` 和 `qdata-server/target/qdata-server.jar`。这里跳过测试以准备本地运行包，功能交付仍需运行相关测试。需要质量服务时，可直接使用第 6 节的合并构建命令。请使用 `install`，便于独立 AI 工程解析同一份源码编译的模块。

## 5. 启动并验收

**终端 A** 启动主服务，保持终端打开。引号能让 PowerShell 正确处理以 @ 开头的参数文件。

```text
java "@dev/.local/main.args" -jar qdata-server/target/qdata-server.jar
```

**终端 B** 启动前端。

```text
npm --prefix qdata-ui run dev:local
```

1. 默认访问 [本机登录页](http://127.0.0.1:32001/)，有偏移时使用终端打印的地址。
2. 登录账号是 `admin`。首次密码只在自己的终端用下列命令查看，注意避免屏幕共享。改密后以新密码为准。不要将它用作 GitHub 或生产账号密码。

   ```text
   node -p "require('./dev/.local/identity.json').login"
   ```

3. 按页面提示输入验证码。确认能进入首页、打开菜单，刷新后能继续操作。若验证码不显示，在浏览器打开 [经前端代理的验证码接口](http://127.0.0.1:32001/dev-api/captchaImage)，正常响应应为 JSON，业务码为 200。端口变更时同步替换链接端口。
4. 第三个终端运行 `git status --short`，新克隆应无输出。若有变化，先查第 8 节。

**用 IDE 调试**时先停止占用同一端口的 JAR。在 IDEA 同时加载根 POM 和独立 AI POM，选择 JDK 17 和对应启动类，工作目录指向仓库根。VM options 可引用对应的 `@dev/.local/main.args`、`@dev/.local/quality.args` 或 `@dev/.local/ai.args`。若 IDE 用 --release 交叉编译时找不到 sun.security.x509，改用 Maven 构建或关闭该 IDE 编译选项。保留个人运行配置在本机。

## 6. 按需增加服务

### 数据质量

先把 MongoDB 加入本套环境。若第 4 节已执行，下面联合构建也会更新主服务包，先关掉使用该包的 Java 进程。构建完成后按第 5 节重新启动主服务，在新终端启动质量服务。

```text
docker compose --env-file dev/.local/compose.env -f dev/compose.yaml --profile quality up -d --wait --wait-timeout 1200
mvn -B -DskipTests -pl qdata-server,qdata-service-quality -am install
java "@dev/.local/quality.args" -jar qdata-service-quality/target/qdata-service-quality.jar
```

### AI 问数

先完成主工程的 `install`，再在独立终端执行以下命令。变更项目目录或更新主模块后，先重新在当前路径安装主工程。

```text
mvn -B -DskipTests -f qdata-service-ai/pom.xml package
java "@dev/.local/ai.args" -jar qdata-service-ai/qdata-ai-server/target/qdata-ai-server.jar
```

上述流程可用于本地页面和服务开发。默认不启动外部调度，禁止直接执行历史演示任务或连接真实业务源。DolphinScheduler、DataX、Spark、Hadoop、Oracle、达梦、文档预览、外部模型和原机器上的业务数据均需另行准备。服务进程启动不能证明这些业务链路可用。

## 7. 停止、重启与更新

在前端和每个 Java 终端分别按 Ctrl+C。停止中间件并保留数据卷。

```text
docker compose --env-file dev/.local/compose.env -f dev/compose.yaml --profile quality stop
```

日常重启只需执行第 3 节和第 5 节，需要 MongoDB 时直接用第 6 节带 profile 的启动命令。不要执行带 `-v` 的 down，不要使用 `git clean -fdx`，两者都可能导致本机环境无法恢复。

同步前先确认工作区干净。以下示例用于更新本地 main，已有业务分支先按团队约定提交自己的修改。

```text
git status -sb
git switch main
git pull --ff-only gitmain main
node dev/init.mjs
```

初始化工具的锁文件变更时先重做第 2 节，前端锁文件变更时重做 npm ci，后端源码或 POM 变更时重做 Maven 构建。更新 SQL 按团队发布说明在个人库里应用增量，已有卷不会自动重播初始化脚本。业务开发从约定基线建立独立分支。

## 8. 跨平台排错

| 现象 | 处理 |
|---|---|
| 整个文件都显示为改动 | 用 `git ls-files --eol` 和 `git diff --ignore-space-at-eol` 区分换行与内容。仓库已有 .gitattributes，普通文本和 sh 用 LF，bat/cmd 检出为 CRLF。编辑器遵循 .editorconfig，保存源码用 UTF-8 无 BOM。无需修改全局 core.autocrlf |
| 出现大量 mode change | 用 `git diff --summary` 定位。不要批量 chmod。优先使用本机文件系统，在 Windows、WSL 和 Linux 之间不要共享工作树、node_modules 或 target |
| Windows 路径过长或 JAR 被占用 | 用短路径克隆。构建前关闭正在使用该 JAR 的 Java 进程，锁文件不手改 |
| Linux 中找不到文件 | 核对 import 路径和文件名大小写。仅大小写改名时分两次 git mv，中间经过临时名 |
| Maven 报插件或依赖下载失败 | 取消离线模式，检查 Maven 镜像和代理。不要改项目 POM 适配个人网络。切换分支时在同一克隆重新执行主工程 install |
| Docker 提示挂载失败 | 检查 Docker Desktop 文件共享权限、SQL 文件是否存在、是否在仓库根执行。Linux 下容器的 mysql 用户要能读挂载的 SQL。不要授予整个目录 777 |
| MySQL 登录失败或无表 | 核对当前克隆的 dev/.local 和卷是否配套，查看 mysql 首次导入日志。不要把其他人的环境文件复制过来 |
| 页面可开，接口 502 或连接拒绝 | 检查主服务启动日志和端口。确认使用 dev:local，检查是否有外部环境变量或旧的本机覆盖文件。前端和 Java 必须来自同一克隆 |
| 新代码没有出现在 Git 中 | 用 `git check-ignore -v 文件路径` 定位误忽略，特别检查 Windows 下的图标目录。提交前检查 `git diff --cached --stat`，只暂存自己的业务文件 |

工具依据见 [Git 换行属性](https://git-scm.com/docs/gitattributes)、[Compose 启动检查](https://docs.docker.com/reference/cli/docker/compose/up/)、[Spring Boot 外部配置](https://docs.spring.io/spring-boot/docs/2.5.15/reference/html/features.html#features.external-config) 和 [npm ci](https://docs.npmjs.com/cli/v10/commands/npm-ci/)。

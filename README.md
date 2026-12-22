# token-intelligence

使用 Java 17 和 Maven 构建，监听 BSC Uniswap V3 池子及流动性事件，并写入 MySQL。

## 项目目录

```text
token-intelligence/
├── pom.xml
├── src/
│   ├── main/
│   │   ├── java/com/cover/
│   │   │   ├── Main.java
│   │   │   ├── config/
│   │   │   ├── entity/
│   │   │   ├── mapper/
│   │   │   ├── service/
│   │   │   └── serviceImpl/
│   │   └── resources/
│   │       ├── application.yml
│   │       └── db/
│   └── test/java/
├── docs/
└── target/                     # Maven 构建产物
```

## 配置与打包

在 `src/main/resources/application.yml` 中配置 `spring.datasource` 和 `thegraph`。此文件包含连接凭据，已被 Git 忽略；新检出项目需要自行提供。

在项目根目录运行：

```bash
mvn clean package
```

项目默认跳过父 POM 中的 GPG 制品签名，执行 `mvn verify` 或 `mvn install` 也无需配置 GPG。如需发布签名制品，可显式设置 `-Dgpg.skip=false` 并配置签名密钥。

上传 `target/token-intelligence-1.0-SNAPSHOT.jar` 到服务器。此 JAR 包含运行依赖、配置及建表脚本，可以独立启动，无需上传 `lib` 目录。`original-token-intelligence-1.0-SNAPSHOT.jar` 是不包含依赖的备份，不用于部署。

当前程序从 JAR 内读取 `application.yml`；修改配置后需要重新打包。部署包包含凭据，应仅放在受控的服务器目录。

## Linux ECS 启动

推荐将根目录的 `deploy.sh` 与可执行 JAR 一起上传，放在同一目录。在该目录执行：

```bash
chmod +x deploy.sh      # 首次上传后授予执行权限
./deploy.sh            # 默认启动，使用 -Xms256m -Xmx1g
./deploy.sh status     # 查看进程状态
./deploy.sh logs       # 查看日志，Ctrl+C 退出查看
./deploy.sh stop       # 停止
./deploy.sh restart    # 重启
```

脚本默认启动同目录的 `token-intelligence-1.0-SNAPSHOT.jar`，日志追加到 `logs/application.log`。不传参数时默认启动。可以在脚本顶部修改 JAR 文件名和 JVM 参数。首次切换到脚本前，请先停止此前手动启动的实例；脚本通过自己的 PID 文件管理后续进程。

也可以使用以下手动启动方式：

服务器安装 Java 17。将 JAR 放入 `/opt/token-intelligence`，执行：

```bash
cd /opt/token-intelligence
mkdir -p logs
nohup java -Xms256m -Xmx1g -Dfile.encoding=UTF-8 \
  -jar token-intelligence-1.0-SNAPSHOT.jar \
  >> logs/application.log 2>&1 &
echo $! > application.pid
```

查看日志：

```bash
tail -n 100 -f logs/application.log
```

停止进程：

```bash
kill "$(cat application.pid)"
```

部署前停止本地使用同一扫描进度的监听进程，避免多个实例同时更新进度。

数据表与监听设计见 [设计文档](docs/设计文档.md)。

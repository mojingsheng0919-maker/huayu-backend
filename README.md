# 花屿后端 · `huayu-backend`

这是花屿模块化单体的共享仓库。当前功能分支 `feat/backend-b-content-media` **只交付后端 B**：花种、教程、检索、图片与聚合查询（M01–M20）。

## 边界和协作

- 后端 B 的代码全部位于 `com.huayu.flowerisle.b`，表只写 B 自己的迁移与数据。
- A 的账号、权限、互动、评论、通知和 C 的稿件、审核、治理、任务投递均不在本分支实现。
- A、C 分别从 `com.huayu.flowerisle.a`、`com.huayu.flowerisle.c` 开始添加代码；预留说明见 [docs/ownership-and-boundaries.md](docs/ownership-and-boundaries.md)。
- A/C/O 的真实依赖通过 `com.huayu.flowerisle.b.portal.port`、`com.huayu.flowerisle.b.media.port` 等 SPI 接入；测试替身只在 `src/test`，不冒充生产实现。
- OpenAPI 是接口事实来源。已确认的口径、未明确项及错误码见 [docs/backend-b-design.md](docs/backend-b-design.md)。

## 本地构建

要求 Java 21；仓库已带 Maven Wrapper（Maven 3.9.9）。

```powershell
.\mvnw.cmd spotless:check checkstyle:check test
```

完整集成测试需要可用的 Docker 引擎（Testcontainers 启动 MySQL 8.4、Redis 7.4 和 MinIO）。普通 `test` 只运行不连数据库的单测；`*IT` 由 Failsafe 在 `verify` 阶段运行，未运行时会明确标记为 skipped，不能当作集成通过。真实执行命令：

```powershell
.\scripts\build-test-minio-image.sh   # Bash/Git Bash；固定官方归档版本并校验 SHA-256 后构建本地 MinIO 镜像
.\mvnw.cmd -Pintegration verify
```

CI 的 Linux runner 会自动执行同一个构建脚本，再启动真实 MySQL/Redis/MinIO。

## 配置

不要提交密钥或 `.env`。环境变量清单见 [.env.example](.env.example)，Spring 配置在 `src/main/resources/application.yml`。本地依赖服务可使用 `compose.yaml`；数据库由 Flyway 管理。

## 依赖 A/C/O 的端口

当前纯 B 工程不会带入演示账号或假登录。完整应用启动需要 A/C/O 的适配器提供以下 Bean：

- `InteractionMetricsPort`：A 的互动计数；
- `RegistrationMetricsPort`：A 的按日注册数；
- `PublicWorkQueryPort`：C 的公开作品卡片、按花种/教程查询与计数、首页作品流；
- `WorkDashboardPort`：C 的工作台提交数、待办、工单与队列；
- `WorkVisibilityPort`：C 确认作品版本仍是当前公开版本。
- `SpeciesCatalogFacade` / `TutorialCatalogFacade`：B 对 C 暴露的公开资料读取与引用校验 Facade。

未提供时应用不能完整启动；这是有意的边界，不是待补的“演示登录”。接口说明和 JSON 形状见 [docs/integration-handoff.md](docs/integration-handoff.md)。

本机真实 MySQL/Redis/MinIO 容器验证结果、覆盖率与尚未达标项见 [docs/test-report.md](docs/test-report.md)。

## 交付口径

- 接口契约来源为需求包 `flowerisle.openapi.json`，本仓库不复制/篡改该共享契约；实现中的已确认口径与补充错误码见设计文档。
- HOT 综合分为 `favoriteCount×3 + publicWorkCount`，FAVORITES 仅按收藏数；排序降级与工作台裁剪见设计文档。
- `content_audit_log` 是 B 内容编辑/发布/下架的管理审计表，保留操作者、动作、目标、版本、前后快照与 traceId；不是 A 的通用 operation_log。

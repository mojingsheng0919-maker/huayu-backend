# 后端 B 验证记录

- 日期：2026-12-26（Asia/Hong_Kong）
- 分支：`feat/backend-b-content-media`
- 环境：Windows 11；Java 21.0.7；Maven Wrapper 3.9.9；非管理员桌面，以 QEMU TCG 软件虚拟机运行 Alpine Linux 3.25.1。
- Docker：Client/Server Engine 29.10.2，`DOCKER_HOST=tcp://127.0.0.1:2375`，`linux/amd64`。
- 容器：真实 MySQL `8.4`（8.4.13.1）、Redis `7.4-alpine`、MinIO `RELEASE.2025-04-22T22-12-26Z`。Docker Hub 直连超时，MinIO 使用官方中国镜像站归档二进制（SHA-256 `53e2a2cb…817c` 校验通过）构建为同名本地镜像；不是 mock 存储。
- CI：MinIO 二进制已固定保存为该仓库的预发布测试夹具（tag `test-minio-RELEASE.2025-04-22T22-12-26Z`）；`scripts/build-test-minio-image.sh` 与 `docker/minio-test.Dockerfile` 从 GitHub 下载该夹具、校验 SHA-256 并在 runner 上构建同名 MinIO 镜像，不依赖公共 MinIO 镜像 tag 或第三方镜像站。
- 测试由 Testcontainers 1.21.3 启动三容器，MockMvc 访问真实 Spring Boot 应用、Flyway、MySQL、Redis、MinIO。A/C/O 端口只在测试上下文使用 Mockito 替身。

## 1. 最终执行命令

```powershell
. "$env:USERPROFILE\docker-env\scripts\use-docker-env.ps1"
$env:TESTCONTAINERS_RYUK_DISABLED = 'true'
$env:TESTCONTAINERS_HOST_OVERRIDE = '127.0.0.1'
.\mvnw.cmd -B -Pintegration verify
```

Docker API 兼容参数已写入 `pom.xml` 的 Surefire/Failsafe 系统属性（`api.version=1.44`），无需手工再传。`TESTCONTAINERS_RYUK_DISABLED` 仅是本机 QEMU 环境的运行选择；测试结束后由测试运行脚本清理容器。

## 2. 结果

```text
Tests run: 17, Failures: 0, Errors: 0, Skipped: 0   （Surefire 单元测试）
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0    （Failsafe 集成测试）
Spotless: 120 Java files + pom.xml clean
Checkstyle: 0 violations
All coverage checks have been met.
BUILD SUCCESS
Total time: 02:55 min
```

| 测试类 | 结果 | 主要验证 |
|---|---|---|
| `ContentRulesTest` | 4/4 | LIKE 通配符转义、去重裁剪、Jsoup 清洗脚本/事件/javascript URL、魔数判断 |
| `DashboardServiceTest` | 6/6 | ADMIN/EDITOR/AUDITOR 裁剪、7 日趋势、缺失不为 0、单源失败隔离、普通用户 403 |
| `MediaImageProcessorTest` | 2/2 | 图片重编码 JPEG、缩放、类型伪装/假图片/像素超限拒绝 |
| `MediaMaintenanceServiceTest` | 5/5 | 24h 未绑定临时对象入队、绑定草稿不清理、对象对账、死信、存储探测失败不误报缺失 |
| `ContentLifecycleIT` | 3/3 | 花种创建幂等/同键不同内容冲突/发布/编辑保留旧公开快照/slug 固定/下架/同版本重发与图片恢复；教程有序步骤重排只在发布后生效；失败整单回滚与同键重试；DRAFT 非法 TAKEDOWN；公开检索分页、材料筛选、HTML/sourceRef 隔离、越权与匿名 401 |
| `MediaLifecycleIT` | 4/4 | 三容器真实直传 PUT、M08 确认、处理、私有预览、本人以外 403、伪装文件和错误摘要拒绝、缺失对象可重试 409、过期拒绝、上传滑动窗口 HTTP 429+Retry-After、绑定非本人 403、MEDIA_RELEASE 发布、CONTENT_HIDDEN 先数据库失效再对象清理、eventId 重投幂等、迟到 release 不复活 |
| `PortalDashboardIT` | 2/2 | M19 HTTP 字段裁剪与缺失值省略；M01 真实公开作品数与来源故障 503、不以 0 代替 |

## 3. 覆盖率和门禁

JaCoCo 最终报告 `target/site/jacoco/index.html`：

- 行覆盖：**2461 / 3084 = 79.80%**；
- 分支覆盖：**652 / 1217 = 53.57%**；
- 强制门禁：行 ≥ 70%、分支 ≥ 50%，本次均通过。
- 参考：`DashboardService` 分支 91.7%，`MediaMaintenanceService` 77.8%，`SearchService` 69.0%，`TutorialService` 59.9%，`MediaService` 57.4%，`SpeciesService` 54.1%，`MediaJobRunner` 50.9%，`TutorialQueryService` 32.0%。

**未假装达标的事项**：`后端开发要求-简明版.md` 的“核心业务逻辑分支 ≥70%”尚未对所有核心服务达到；当前强制门禁只保证总体行 ≥70% 且分支 ≥50%。后续优先补 `TutorialQueryService` 各排序/筛选/降级分支、媒体任务重试/死信分支、教程发布校验分支。现有主链路、越权、幂等、回滚、非法状态与撤回均已由上述真实集成测试覆盖。

## 4. 交付边界

- 不包含 A/C/O 的生产实现，不包含真实账号、真实 CDN 凭据或生产投递。
- 未在真实 staging 部署；容器验证为本机隔离真实依赖，不等于预发/上线验收。
- CDN 未配置时清理回执为 `ORIGIN_ONLY`（只证明源站对象已删除）；生产需配置 `CDN_PURGE_URL`/token 或由 O 提供 `CdnPurgeClient`。
- 没有人类 reviewer 的 approve；PR/合入 `main` 按团队流程由有权限成员完成，本分支未直接写 `main`。

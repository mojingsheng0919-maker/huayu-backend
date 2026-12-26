# A/C/O 联调交接约定

本文件描述 B 暴露的 Java 入口和需要的端口；不是新增的 HTTP 契约。

## 1. 身份

A 的认证过滤器应把已验证会话写入 Spring Security `SecurityContext`：principal name 为 accountId，权限为 `ROLE_USER`、`ROLE_EDITOR`、`ROLE_AUDITOR`、`ROLE_ADMIN`。B 的 `SecurityCurrentActorProvider` 只读该上下文，不签发 JWT、不实现登录。账号被禁用/封禁时 A 应拒绝创建有效 Authentication；可选实现 `AccountStateAware` 传入账号状态。未登录或无效会话访问受保护接口返回 401 `SESSION_EXPIRED`；已登录但角色不符返回 403 `FORBIDDEN`。

## 2. 要实现的 B SPI

包：`com.huayu.flowerisle.b.portal.port`。

| 接口 | 方法 | 约定 |
|---|---|---|
| `InteractionMetricsPort` | `Map<String,Long> favoriteCounts(String targetType, Collection<String> ids)` | A 的收藏计数；`targetType` 为 `SPECIES` 或 `TEMPLATE`；成功时必须为每个请求 id 给出非负值（无收藏给 0），故障抛异常 |
| `RegistrationMetricsPort` | `Long registeredOn(LocalDate shanghaiDay)` | A 的注册数；缺失/未采集返回 `null`，故障抛异常；不能把故障写成 0 |
| `PublicWorkQueryPort` | `publicBySpecies`, `publicByTemplate`, `publicWorkCountsBySpecies`, `publicWorkCountsByTemplate`, `homeWorks`, `publicWorkCount` | C 只返回公开可见作品；推荐失败可抛异常由 B 降级；计数缺失返回 null 或抛异常 |
| `WorkDashboardPort` | `submittedOn`, `pendingCount`, `openCasesCount`, `openTasks`, `openCases` | C 的工作台来源；缺失返回 null，故障抛异常；队列只返回公开摘要，不含证据正文 |
| `WorkVisibilityPort` | `boolean isPublicAtRevision(String workId, long revision)` | 供 MEDIA_RELEASE 消费前二次确认；查不到/已下架/版本不对返回 false |

`DashboardTaskView` 和 `DashboardCaseView` 字段严格对齐 OpenAPI 的 `Task`/`Case`；`author` 为用户公开卡片 `User`。M19 的输出由 B 做角色裁剪，C 不应把未授权明细塞进错误字段。

## 3. B 给 C 的 Facade

- `MediaBindingFacade.bind(actor, assetIds, ContentKind.WORK, workId, revision)`：在 C 的本地事务内调用；`revision` 使用作品修订号（不是工作台 `taskVersion`）。失败语义：非本人 403 `MEDIA_NOT_OWNED`；不存在/非 READY 409 `MEDIA_NOT_READY`；用途不符 422 `VALIDATION_FAILED`；同目标版本重复绑定不同集合 409 `STATE_CONFLICT`。
- `MediaEventConsumer.onMediaRelease(ContentEvent)` / `onContentHidden(ContentEvent)`：同步返回 ack 表示事件回执和持久任务已登记，不是衍生图已发布完。事件信封固定含 `eventId,eventType,schemaVersion,targetType,targetId,revision,occurredAt,traceId`。`MEDIA_RELEASE` 的 `targetType` 首期为 `WORK`；`CONTENT_HIDDEN` 接受 `WORK`/`SPECIES`/`TEMPLATE`。B 不接收原始图片地址或签名 URL。
- `SpeciesCatalogFacade`：`isPublishedSpecies` / `findPublishedSpecies`；`TutorialCatalogFacade`：`isPublishedTemplate` / `findPublishedTemplate` / `templateMatchesSpecies`。供 C 在稿件保存/提交时校验有效花种/教程；下架或不存在返回空/不匹配，不泄露草稿。C 的 `Catalog.checkReferences(speciesId, templateId)` 由启动层组合这些 Facade 实现，B 不反向依赖 C。

## 4. O 的输入

`visit_daily` 由 B 持久化，O 的去重访问汇总通过 `b.portal.port.VisitDailyRecorder.record(date, uv, source)` 写入（日期按 Asia/Shanghai 自然日）；未提供时 M19 的 `uv` 省略。`source` 为去重口径/来源标识，口径未确认不得写入。对象存储须开启版本或允许 B 使用随机写一次内部键；B 不抓取任何用户 URL。

O 需把 `PUBLIC_MEDIA_BASE_URL` 指向只映射对象存储 `public/` 前缀的可撤回 CDN（或经隔离测试的专用读取入口），不暴露 `quarantine/`、`immutable/`、`preview/`、`staging/`。配置 `CDN_PURGE_URL`（及可选 `CDN_PURGE_TOKEN`）时，B 的清理任务会 POST `{"urls":[...]}` 并要求 2xx；供应商协议不同则由 O 提供自己的 `CdnPurgeClient` Bean。未配置时清理回执为 `ORIGIN_ONLY`，仅证明源站对象已删除，不等于边缘 CDN 已清。

# 后端 B 实施设计（契约下钻）

本文记录 B 的实施决定，不能覆盖原始需求和 `flowerisle.openapi.json`；出现冲突时以原契约及双方书面确认为准。

## 1. 已向用户确认的口径

| 主题 | 结论 |
|---|---|
| 工程边界 | 新建独立 B 工程；A/C/O 仅保留端口；不带演示替身 |
| 后台权限 | M09–M18：`EDITOR` 或 `ADMIN`；M19：有效 staff；服务层再次校验，所有写操作审计 |
| M19 裁剪 | `ADMIN`：全部；`EDITOR`：`submitted`、`trend`；`AUDITOR`：`submitted`、`pending`、`openCases`、`trend`、`tasks`、`cases`；其他/非 staff：空对象或拒绝 |
| M19 缺失 | 无来源的标量省略；`uv` 口径未确认/无记录省略；`trend` 任一 `registered` 或 `submitted` 缺失则整块省略；不以 0 代替故障 |
| HOT | `favoriteCount × 3 + publicWorkCount`，花种和教程共用；降序、ID 升序；FAVORITES 只按 `favoriteCount` 降序、ID 升序；HOT/FAVORITES 必需源不可用时回退 `LATEST` 并记录降级指标 |
| 状态机 | `DRAFT→PUBLISHED→TAKEDOWN→PUBLISHED`；已发布资料的新编辑版本可再 `PUBLISH` 原子切换公开快照；同版本重复 `PUBLISH/TAKEDOWN` 幂等；其他流转/版本不符逐项失败 |
| 媒体异步 | B 内持久任务；C/A→B 用 Java 事件入口，不新增 HTTP 回调；同 eventId 幂等；撤回先数据库失效，再清理对象/CDN/缓存 |

## 2. 状态与版本

- `version` 是编辑版本号，仅在保存表单（M12/M17）时递增；发布/下架不改版本。`published_version` 指向当前公开快照对应的编辑版本。
- 保存 M12/M17 只改 `draft_json`、图片绑定和新版本号；`published_snapshot`、`published_version` 与线上图片不随保存变化。
- M13/M18 的 `items[].version` 必须等于当前版本。`PUBLISH` 校验当前版本后写公开快照；内容先过校验，媒体衍生图由持久任务发布。`TAKEDOWN` 立即在数据库撤销公开指针、别名/公开索引、图片公共地址并排队清理。
- 同版本、同动作、已经是目标状态的重放返回成功；版本不匹配返回 `VERSION_CONFLICT`；不允许的状态迁移返回 `STATE_CONFLICT`；逐项事务互不影响，HTTP 仍为 200 `BatchResult`。
- 发布后的 `slug` 不再允许修改；草稿可改但必须全局唯一。重复 slug 返回 409 `SLUG_CONFLICT`。
- 教程发布前提：物种当前 `PUBLISHED`；至少封面、一行名称与数量均非空的材料、一个有正文的步骤；`stepId` 唯一、`position` 唯一且非负；图片为本编辑且用途匹配的 READY 资产。草稿允许内容不完整，但引用的物种必须有效。

## 3. 表、索引、快照与查询

B 的 Flyway 只创建：`species`、`species_alias`、`species_image`、`tutorial`、`material`、`tutorial_step`、`media_asset`、`asset_binding`、`visit_daily`，以及 B 自有任务/幂等/回执/内容管理审计表 `media_job`、`content_idempotency`、`consumer_receipt`、`content_audit_log`。

- `draft_json` 是编辑版本快照；`published_snapshot` 是只读公开快照。公开接口只读后者，编辑接口只读前者；`sourceRef` 只在后台编辑数据中出现。
- `species_alias`、`material`、`tutorial_step` 是发布时从公开快照派生的索引/有序内容，下架时清公开派生数据；草稿的别名/材料/步骤只存在 `draft_json`，不污染公开索引。
- 索引：`species.slug` 唯一；`species_alias.normalized_name`；`tutorial(species_id,status,published_at,id)`；`tutorial(status,published_at,id)`；`material(tutorial_id,name)`；`media_asset(owner_id,state)`、`asset_binding(target_type,target_id,target_version)`、`asset_binding(asset_id,active_public)`、任务租约与去重键。
- 公开搜索/详情/首页只返回 `PUBLISHED` 且影像地址已发布的公开数据；私有/草稿/待审资产绝不经公开 DTO。私有管理与媒体响应使用 `Cache-Control: private, no-store`。
- 正文经 Jsoup 白名单清洗后才写入 `draft_json`；`sourceRef`、内部键、原始隔离地址、token、签名地址不出现在公开响应、事件或日志。

## 4. 图片生命周期

1. M07 校验用途/MIME/字节数（1..10 MiB）/SHA-256（64 位十六进制），按用户+接口使用 Redis ZSET+Lua 滑动窗口限流；返回只针对随机隔离键的单对象 PUT 凭证。
2. M08 先锁定归属并原子占用，再在事务外读取真实对象（大小、魔数、SHA-256）；超限/摘要不符/伪装标记 `REJECTED`；对象未到可重试 `MEDIA_NOT_READY`。通过后复制到唯一不可变内部键，状态 `PROCESSING`，创建持久处理任务。
3. 处理任务受限解码（像素/边长上限）、按实际魔数校验、重编码为去除定位元数据的 JPEG，生成私有预览与私有待发布衍生图；READY 只表示可绑定。拒绝原因不含内部路径。
4. `MediaBindingFacade.bind` 只接受本人、用途匹配且 READY 的资产；跨模块 `WORK` 绑定由 C 调用；B 自己的 `SPECIES/TEMPLATE` 由编辑服务调用。公共地址字段只在发布任务成功后写入。
5. `MEDIA_RELEASE` 校验当前版本/可见性后才复制衍生图并把绑定标为 active；`CONTENT_HIDDEN` 在数据库先撤绑定和 `public_key`，再执行持久清理（对象删除→CDN 清理回执→关联缓存删除）。迟到/重放的发布请求验证不过直接结束；同 eventId 与 job 去重键双保险。
6. 定时任务清理 24 小时以前且无绑定的临时对象；失败按 1/5/15 分钟重试，累计四次失败进入 `DEAD` 并告警。对账检查仍有公开地址但对象缺失的记录。

`public_key` 为空时公开接口省略该图片，不生成替代公开链接。私有预览地址仅发给所有者（M20）或获授权的编辑/审核调用（M10/M15），有效期由配置控制。

## 5. 端口与降级

- `InteractionMetricsPort`（A）：批量收藏计数；失败在详情回退 0 并打指标，在 HOT/FAVORITES 排序回退 LATEST；不记为真实 0。
- `RegistrationMetricsPort`、`WorkDashboardPort`（A/C）：M19 按字段单独捕获，缺失即省略；7 日趋势必须每日两源都成功才输出。
- `PublicWorkQueryPort`（C）：M03/M05 作品推荐失败返回空数组并打指标；首页/计数失败返回 503，不能用假 0 充数。
- `WorkVisibilityPort`（C）：媒体发布前确认作品仍是当前公开版本。
- 所有端口是 B 面向 A/C/O 的适配点，真实实现由所有者提供；本仓库测试替身仅证明调用约定。

## 6. 稳定错误码

`OK` 仅用于成功；错误遵循 `{code,message,traceId,fields?,retryAfter?}`，HTTP 状态按原约定。原契约列举：`BAD_REQUEST`、`SESSION_EXPIRED`、`FORBIDDEN`、`MEDIA_NOT_OWNED`、`NOT_FOUND`、`SLUG_CONFLICT`、`MEDIA_NOT_READY`、`IDEMPOTENCY_CONFLICT`、`REQUEST_IN_PROGRESS`、`VALIDATION_FAILED`、`RATE_LIMITED`、`INTERNAL_ERROR`、`UNAVAILABLE`。B 对原表未命名但必需的冲突补：`VERSION_CONFLICT`（过期 version）、`STATE_CONFLICT`（非法状态迁移）。上传凭证过期重签复用 `MEDIA_NOT_READY`，不另造新错误码。其余未定义情形优先复用通用码。

## 7. 指标与验收证据

- 上传成功率（成功确认/发起凭证，按小时与用途）、图片处理耗时（确认→READY 直方图）、清理失败数（Dead/重试 job 计数）、缓存降级、HOT 降级。
- 日志 MDC：`traceId`、`userId`，JSON 输出；不打印 token、签名地址、请求正文。慢请求/慢 SQL 监控由连接池/Actuator/Micrometer 接入并在运维文档配置。
- 测试证据在最终交付时另行记录；不得把未运行 Docker 的集成测试写成已通过。

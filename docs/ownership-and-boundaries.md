# 责任边界与 A/C 扩展位

## 目录和包

| 所有者 | Java 根包 | 允许新增的目录 |
|---|---|---|
| B（本分支） | `com.huayu.flowerisle.b` | `species`、`tutorial`、`media`、`search`、`portal`、`common`、`config` |
| A | `com.huayu.flowerisle.a` | `auth`、`user`、`interaction`、`comment`、`notify`、`admin` |
| C | `com.huayu.flowerisle.c` | `work`、`audit`、`casework`、`jobs`、`admin` |

`src/main/java/com/huayu/flowerisle/a/package-info.java` 和 `.../c/package-info.java` 只是占位注释，不是 A/C 的业务实现。A/C 新增代码时不要改 B 的包内实现；需要 B 能力时调用 B 公开的 Facade，需要 A/C 数据时实现 `b.portal.port` 或 `b.media.port` 的端口，并在启动配置装配 Bean。

## 数据库迁移

Flyway 位置固定为 `classpath:db/migration/common,classpath:db/migration/a,classpath:db/migration/b,classpath:db/migration/c`。目录已存在，A/C 直接向自己的目录新增版本即可，不需要改 B 的配置。

版本号段：

- A：`V100–V199`（通用账号/互动/通知）；
- C：`V200–V299`（作品/审核/治理/任务）；
- B：`V9000–V9199`；
- 共享内核迁移：`V1–V99`，须 A/B/C 共同评审。

Flyway 开启 `outOfOrder=true`，支持各负责人分支按不同时间合入。脚本一经合入并执行不得修改，只能新增版本。B 的 `visit_daily` 只接受 O 的去重访问汇总；A/C 的账号、作品、工单等表不得由 B 的迁移创建。

## B 提供给 A/C 的公开能力

- `b.media.api.MediaBindingFacade`：C 在保存/提交稿件版本时调用 `bind(actor, ids, kind, id, version)`；校验本人、用途、READY，非 READY 返回 409 `MEDIA_NOT_READY`，非本人返回 403 `MEDIA_NOT_OWNED`；同版本重复绑定同集合幂等，不同集合 409。
- `b.species.api.SpeciesCatalogFacade`、`b.tutorial.api.TutorialCatalogFacade`：给 C 校验花种/模板公开状态、读取可预填公开资料；`templateMatchesSpecies` 校验教程与花种是否匹配。只返回公开数据，不暴露编辑稿。C 的 `Catalog.checkReferences(speciesId, templateId)` 由启动层组合这些 Facade 完成。
- `b.media.api.MediaEventConsumer`：A/C 通过 Java 方法投递 `MEDIA_RELEASE`、`CONTENT_HIDDEN` 事件信封，不新增公开 HTTP 接口。消费成功返回 `ack`；同 eventId 重投幂等。
- `b.portal.application.DashboardService`：启动层可按需复用 B 的聚合权限裁剪（M19 Controller 已直接使用）。

## A/C/O 必须实现的端口

接口在 `com.huayu.flowerisle.b.portal.port`，命名和说明见 [integration-handoff.md](integration-handoff.md)。测试替身只在 `src/test` 中存在；生产配置不会创建假账号、假互动或假作品。

## 分支与提交

- `main` 是共享基线，不直接提交业务代码。
- B 只在 `feat/backend-b-content-media` 上工作；建议 A 用 `feat/backend-a-*`、C 用 `feat/backend-c-*`。
- 一次提交只交付一个可说明的小改动；合入 `main` 前发 PR、CI 全绿并取得至少一位复核人批准。B 的接口/数据库变更在 PR 中列明；不要修改或回滚其他所有者目录。
- 跨模块接口变更先由 A/B/C 及 F/QA 确认；B 不静默改变 `flowerisle.openapi.json` 的共享字段。

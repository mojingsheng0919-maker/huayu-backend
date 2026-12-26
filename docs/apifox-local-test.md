# 桌面 Apifox 联调记录（后端 B）

- 日期：2026-12-26
- 工具：本机已安装的桌面版 Apifox（不是命令行或脚本模拟）。
- 项目：在 Apifox 中新建并导入原始 `flowerisle.openapi.json`，项目名为 **花屿 · 六人研发版接口契约**。Apifox 显示导入接口 67、数据模型 86、鉴权组件 2、响应组件 10。
- 服务：`http://127.0.0.1:18081`，由测试启动器 `src/test/java/com/huayu/apifoxtest/ApifoxLocalServer.java` 启动真实 MySQL 8.4 / Redis 7.4 / MinIO 容器和 Spring Boot 应用。A/C/O 端口只是该测试进程内的固定替身，不进入 `src/main` 或生产制品；端口 18081 仅本机联调使用。
- Apifox 环境：在桌面 UI 新建本地环境，将“前端 URL”配置为 `http://127.0.0.1:18081/api/v1`。该环境与请求测试记录保留在 Apifox 的“花屿 · 六人研发版接口契约”项目中。

## 在 Apifox 中实际发送的请求

| 接口 | 身份/关键输入 | Apifox 观察结果 |
|---|---|---|
| M01 `GET /home` | 匿名 | HTTP 200，`code=OK`；`counts={species:0,templates:0,works:12}`，`quote` 为本地测试配置 |
| M02 `GET /species` | 匿名，默认分页 | HTTP 200，`code=OK`，`page=1,size=20,total=0`（发布前） |
| M07 `POST /media/upload-policy` | `apifox-user-token` 测试 Bearer；JSON `purpose=WORK,mime=image/png,bytes=68,sha256=aaaa…` | HTTP 201，返回 `mediaId`、`uploadUrl`、`headers.Content-Type=image/png`、`expiresAt`。签名地址不写入仓库 |
| M11 `POST /admin/species` | `apifox-editor-token` 测试 Bearer、`Idempotency-Key: apifox-species-create-0001`、自拟花种“Apifox 鸢尾”JSON | 第一次因 Apifox 导入的 `bearerAuth` 组件为空返回 401 `SESSION_EXPIRED`；禁用该空组件并显式设置测试 Authorization 头后，HTTP 201，`id=sp_20cdbd751fc347ebbb1d02d80be46bd4,version=1` |
| M13 `POST /admin/species/status` | 同上测试编辑 Bearer；`{"items":[{"id":"sp_20cdbd…","version":1}],"action":"PUBLISH"}` | HTTP 200，`items[0]={ok:true,code:"OK",version:1}` |
| M13 同版本重放 | 原请求再发送一次 | HTTP 200、约 32 ms，仍 `ok=true,version=1`，Apifox“校验响应”显示通过 |
| M03 `GET /species/apifox-iris` | 匿名，路径参数 `slug=apifox-iris` | HTTP 200，返回 `Apifox 鸢尾`、`slug=apifox-iris`、学名和别名，证明发布后可公开读取 |

服务端交叉核对：发布后 `GET /api/v1/admin/species?status=PUBLISHED` 可读到 `apifox-iris` 且状态为 `PUBLISHED`，公开 `GET /api/v1/species/apifox-iris` 返回 `code=OK`、version 1。

## 截图

- [M01 首页聚合成功](apifox-evidence/m01-home-success.png)
- [M02 花种列表成功](apifox-evidence/m02-species-list-success.png)
- [M11 新建草稿成功](apifox-evidence/m11-draft-create-success.png)
- [M13 重复发布幂等成功](apifox-evidence/m13-publish-idempotent-success.png)
- [M03 发布后匿名详情成功](apifox-evidence/m03-species-detail-success.png)

M07 的响应截图含短时签名上传地址，按交付约定不保存、不粘贴到文档。

## 说明

- Apifox 初次导入时自动使用了 OpenAPI 的空 `bearerAuth` 组件；联调时通过本机测试令牌头验证了鉴权正反路径。这不代表生产 JWT 由 B 实现，生产认证仍由 A 的认证链接入。
- 本次是桌面 Apifox 的冒烟与核心写链路联调；完整自动化断言仍以 `mvn -Pintegration verify` 的 17 个单测和 9 个集成测试为准。


# FA Admin 独立文件预览服务迁移

## 目标与创建时间

2026-12-14，按用户最新要求移除 kkFileView 及所有切换和回退逻辑。保留文件授权和原文件流，文档统一由 fa-file-viewer 阅读，先开放 PDF。独立服务代码不变。

## 功能清单

| 编号 | 模块 | 功能 | 功能详情 | 当前规划 | 进度 |
| --- | --- | --- | --- | --- | --- |
| 01 | fa-base | PDF 阅读入口 | 复用已授权会话，后台申请和撤销 | 本期开发 | ✅已完成 |
| 02 | 管理端 | 普通附件 | 页面、弹窗按需加载阅读器 | 本期开发 | ✅已完成 |
| 03 | 网盘 | 文档预览 | 保留网盘鉴权，隔离下载和编辑 | 本期开发 | ✅已完成 |
| 04 | H5 | WebView 阅读 | 单次兑换、刷新、失效重开 | 本期开发 | ✅已完成 |
| 05 | 联调 | PDF 灰度与故障验证 | 真实存储、代理、性能和故障演练 | 本期开发 | 🔍验证中 |
| 06 | 双端 | Office | 分格式开放转换和缓存 | 未来规划 | ❌未开始 |
| 07 | 双端 | 其他格式 | 评估原生预览替换，保留未覆盖格式 | 未来规划 | ❌未开始 |

## 现状与边界

- 对照相邻仓库 fa-file-viewer 的 README.md 和 docs/plans/PLAN-viewer-001。Go 内嵌 React 阅读器，PDF.js 直接读 PDF，Office 走内网 Gotenberg。01 授权与 PDF 首屏验证中，02 阅读器开发中，03/04 转换和基础格式已完成，05-1 独立部署已验证，05-2 真实宿主接入开发中，05-3 性能与回退未开始。演示环境自动续期不适用于正式服务。
- fa-base 的 FilePreviewTicketBiz.createTicket 查文件和登录用户，Redis 保存用户、租户、水印和下载标志（当前固定 true）。exchangeTicket 用 getAndDelete 一次消费 180 秒票据，生成 600 秒会话。FilePreviewResourceRetVo.previewUrl 是 getPreviewFile 分片流，另有缩略图、下载、文件元数据、过期时间和水印。取流查会话和文件，下载额外检查下载标志。该类未见普通附件业务归属校验，记录租户也不等于读流时已校验。接入前核实调用方和租户上下文，不能用 fileId 直接签发 Viewer。
- 管理端 fileSave.ts 顺序创建和兑换，检查取消、登录和租户变化。FilePreview 分流原生图片、音视频、文本。授权文档由 FaFileView 申请阅读入口。
- fa-disk 的 StoreFileBiz.createAccessResource 先 requireAccessible、排除目录，再后台创建并兑换。网盘文档页直接用 FaFileUrlView。图片、下载、DiskOnlyofficeBiz 同样消费资源，不能在兑换时统一创建 Viewer 会话。
- H5 无登录头兑换，PreviewPage 防重复调用并清除地址栏 ticket。history.state 仅恢复宿主资源，不缓存一次性入口。

## 开发与验收

### 01 后台申请与撤销

- 建议 FilePreviewResourceRetVo 增加可选 readerHandle，仅对灰度候选签发。随机句柄在 Redis 关联原会话，寿命不超过原会话。保留全部旧字段及语义。新增 fileSave 下 POST 申请和关闭接口，兼容无登录 H5，以句柄校验会话，不接受客户端源 URL、权限、租户或文件 ID。限制频率和并发，检查匿名路由、防重过滤和日志脱敏。
- 申请时复核会话、租户、文件状态和原场景权限，网盘保留 storeFileId 供复核。仅允许明确可向浏览器交付原文的文件，不能从禁止下载推导允许原文。未明确的权限沿用原合规路径，鉴权失败直接拒绝。水印来自授权信息，保留业务可选水印语义，强制水印不得被客户端关闭或因格式限制静默丢失。
- 后台配置格式白名单、租户、用户、超时、内部服务地址和取件源站。密钥仅由后台使用。
- 校验真实文件名、类型、大小。PDF 上限 8 MiB，超限不签发阅读句柄。后台用固定内网 origin 拼接 getPreviewFile 会话路径，禁止从 Host 或外部 URL 推导。容器须能直取文件且无重定向。Viewer 专用完整取件地址不下发，旧 previewUrl 仍是浏览器已有的相对流路径。
- 以 Bearer 服务凭证 POST /api/previews，传 source、tenant、fileId、可信 version（可省略）、name、url、permissions、watermark、viewer。服务同步取件最多 20 秒，协调各层超时。后台保留 id，仅返回引擎、校验过的相对 /view/ 入口和不透明关闭句柄。入口 180 秒内一次兑换，HttpOnly Cookie 会话 600 秒。每次打开独立申请，关闭按句柄 DELETE /api/previews/{id}，原授权到期或撤销时后台定时清理并重试，禁止续开超出原授权。验证延迟兑换和撤销失败窗口，无法满足授权时限则不开放。
- 超限、未授权、格式不支持或服务不可用时明确提示，不自动改用原文件流。
- 自动验收用模拟服务验证请求契约、旧客户端兼容、重复兑换、伪造句柄、跨租户、删除、超限、401/403、415、502/503、超时、撤销及敏感字段隔离。人工验证无需，真实链路见 05。

#### 01 接入记录

- 公共配置位于 application.yml 的 fa.file-reader。VIEWER_ENDPOINT 为后台服务地址，VIEWER_ORIGIN 为宿主取件源站，VIEWER_SOURCE、VIEWER_TENANT、VIEWER_KEY 与预览服务一致。管理端与 H5 开发环境共用 viewerProxy.ts。
- 普通附件无独立租户归属字段，当前仅向符合灰度、本人创建、允许下载、文件名/扩展名/MIME 匹配、大小 1 字节至 8 MiB 且水印可完整传递的 PDF 提供 readerHandle。网盘通过 03 的专用授权入口复核权限。无句柄文档提示暂不支持。
- POST /api/base/admin/fileSave/openReader，请求头 X-Reader-Handle 传 readerHandle，支持 compact 和 hideDownload。使用 entry 一次，关闭时向 closeReader 传 closeHandle。
- 每 5 秒检查会话，提前 30 秒安排撤销。剩余时间不足时提示重开，网络故障可能导致撤销延迟。
- 自动验收通过，FileReaderBizTest、FilePreviewAccessTest、RequestAgainFilterTest 共 24 项。Viewer 使用本地 HTTP 模拟服务，Redis 和文件查询使用 mock。真实服务、存储、反向代理和双端验收归 05。

### 02 管理端普通附件

- FilePreviewPage、FilePreviewModal、FaFileViewModal 经 FaFileView 按需申请。仅将同源阅读入口传给 iframe，保留 no-referrer。内置静态 PDF 示例由浏览器打开。
- 自动验证取消、切文件、迟到响应释放、重开和无句柄拒绝。人工检查翻页、缩放、水印及下载。

#### 02 验收记录

- 用户已确认 11 页 PDF 首屏和水印。按后续要求移除旧版切换按钮，后台授权水印保持生效，隐藏下载时同步限制阅读器。
- 共享前端 13 项、后台 30 项测试通过。调整后的真实弹窗及双端联调留待验证。

### 03 网盘

- /admin/disk/doc/view/[id] 传完整资源给共享组件，后台在网盘授权时绑定场景，禁止绕到普通 fileId 重签。FileIcon、FileSaveDetail、FileTable 下载和 OnlyOffice 保持原流。FileSaveHisTable 当前走普通文档路由，核实历史版本归属后再开放，未确认保持原路径。
- 自动验证越权、目录、撤权、文件替换和历史版本，以及非阅读操作零 Viewer 申请。人工验证需要，从网盘打开 PDF、切文件、下载、查看图片和编辑文档。

#### 03 接入记录

- 2026-12-14，网盘列表操作列、网格双击或右键进入文档页。仅文档页调用 previewResource，绑定 storeFileId、当前 fileId、用户和租户。申请前后、源流和定时清理复核文件库权限。历史版本沿用原路由，下载、缩略图、OnlyOffice 沿用 accessResource。
- 2026-12-14 用户确认 03 网盘预览验证通过。

### 04 H5

- 保持 exchangePreviewTicket 一次兑换和 auth=false。用原资源句柄申请 compact 模式，正式页面仅缓存可恢复的宿主资源，不写入 entry。刷新、返回和重试检查 expiresAt，有效期内重新申请，过期提示返回宿主重新授权。无句柄文档不申请阅读器。
- 自动验证重复挂载、清除 ticket、刷新、失效、异常提示及原生分流。人工验证需要，手机浏览器和应用 WebView 检查 Cookie、横竖屏、水印、返回再进和长时间阅读。

- 2026-12-14 用户确认 04 H5 预览验证通过。

### 05 联调与上线

- 管理端和 H5 各自同源代理 /view/、/reader/、阅读器静态资源和必要的会话读取路径，核对根路径冲突、Host、HTTPS、Cookie 和 iframe 策略。禁止公网申请和撤销，入口及源路径日志脱敏。正式服务 /healthz 预期 204。
- 验证本地和私有存储、大小边界、并发容量、重启和故障提示。记录首屏、失败率、内存和 CPU，检查用户及格式白名单。
- 服务侧建议支持绝对过期时间及可校验的就绪和错误通知。

#### 05 联调记录（2026-12-14）

- 本机正式服务健康检查 204。管理端 9000 和临时 H5 9002 的开发代理均能读取阅读页及 JS/CSS，失效入口 410，无 Cookie 读取 401，外部申请、撤销均返回 404。测试后已关闭临时 H5 进程。
- 使用独立端口运行 release/viewer，以本地 HTTP 文件源提供项目示例 PDF。验证错误租户 403、取件被拒 502、8 MiB 成功、超限 1 字节 502、入口单次兑换、HttpOnly、Range 字节一致、撤销和重启后失效。未重启日常服务。
- 首轮 17 并发有 7 次取件 502。增大临时源站监听队列后，4 路逐步填满及 17 路同时请求均为 16 成功、1 次容量拒绝 503。最后一轮 10 次串行读取均成功，从申请到首段 1 KiB 返回耗时中位数约 1.05 ms，不含浏览器渲染。容量测试后瞬时 RSS 约 31.9 MiB，CPU 3.3%，不代表峰值。
- 已验证的网盘示例文件在开发库中使用 MinIO。未独立验证桶的私有策略、FA Admin 本地存储驱动、生产 HTTPS 代理或浏览器首屏耗时。上线前需在对应环境验证。人工检查管理端和 H5 重开、故障提示及会话过期后重新授权，确认无旧服务跳转。

### 06 Office

- PDF 验收后按 Word、Excel、PowerPoint 分批放开。配置 Gotenberg，源件与输出各限 8 MiB。仅可信版本启用缓存，转换排队、失败和重试由阅读器负责。自动验证冷启动、缓存命中、版本更新、并发、转换停机与 PDF 独立可用。人工验证需要，对照中文字体、分页、表格打印布局和静态幻灯片。

### 07 其他格式

- 逐类评估图片、音视频和 UTF-8 文本，默认保留原生体验。自动验证格式、大小、Range 和权限。人工验证需要，比较移动端手势、媒体全屏水印和文本显示。OFD 等未覆盖文档提示暂不支持。

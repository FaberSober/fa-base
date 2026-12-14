# FA Admin 独立文件预览服务迁移

## 目标与创建时间

2026-12-14，已确认。保留 FA Admin 文件授权、原文件流和 kkFileView，先在管理端和 H5 灰度 PDF，再按格式扩展。仅规划宿主改动，不改 fa-file-viewer，不下线旧服务。

## 功能清单

| 编号 | 模块 | 功能 | 功能详情 | 当前规划 | 进度 |
| --- | --- | --- | --- | --- | --- |
| 01 | fa-base | PDF 阅读入口 | 复用已授权会话，后台申请、撤销和回退 | 本期开发 | ✅已完成 |
| 02 | 管理端 | 普通附件 | 页面、弹窗按需加载阅读器 | 本期开发 | ✅已完成 |
| 03 | 网盘 | 文档预览 | 保留网盘鉴权，隔离下载和编辑 | 本期开发 | ❌未开始 |
| 04 | H5 | WebView 阅读 | 单次兑换、刷新、失效重开 | 本期开发 | ❌未开始 |
| 05 | 联调 | PDF 灰度与回滚 | 真实存储、代理、性能和故障演练 | 本期开发 | ❌未开始 |
| 06 | 双端 | Office | 分格式开放转换和缓存 | 未来规划 | ❌未开始 |
| 07 | 双端 | 其他格式 | 评估原生预览替换，保留未覆盖格式 | 未来规划 | ❌未开始 |

## 现状与边界

- 对照相邻仓库 fa-file-viewer 的 README.md 和 docs/plans/PLAN-viewer-001。Go 内嵌 React 阅读器，PDF.js 直接读 PDF，Office 走内网 Gotenberg。01 授权与 PDF 首屏验证中，02 阅读器开发中，03/04 转换和基础格式已完成，05-1 独立部署已验证，05-2 真实宿主接入开发中，05-3 性能与回退未开始。演示环境自动续期不适用于正式服务。
- fa-base 的 FilePreviewTicketBiz.createTicket 查文件和登录用户，Redis 保存用户、租户、水印和下载标志（当前固定 true）。exchangeTicket 用 getAndDelete 一次消费 180 秒票据，生成 600 秒会话。FilePreviewResourceRetVo.previewUrl 是 getPreviewFile 分片流，另有缩略图、下载、文件元数据、过期时间和水印。取流查会话和文件，下载额外检查下载标志。该类未见普通附件业务归属校验，记录租户也不等于读流时已校验。接入前核实调用方和租户上下文，不能用 fileId 直接签发 Viewer。
- frontend/fa-ui 的 services/base/admin/fileSave.ts 顺序创建和兑换，检查取消、登录和租户变化。fa-admin-pages 同名服务复用该方法。FilePreview 分流原生图片、音视频、文本，文档交给 FaFileView。FaFileUrlView 将绝对源地址、fullfilename 和可选水印编码后交给 kkFileView 的 onlinePreview。Base64 不提供保密性。
- fa-disk 的 StoreFileBiz.createAccessResource 先 requireAccessible、排除目录，再后台创建并兑换。网盘文档页直接用 FaFileUrlView。图片、下载、DiskOnlyofficeBiz 同样消费资源，不能在兑换时统一创建 Viewer 会话。
- H5 的 api/filePreview.ts 无登录头兑换，PreviewPage 防重复调用，清除地址栏 ticket 并通过 history.state 恢复资源。文档走 kk，其他类型原生显示。一次性 entry 不能随资源缓存。

## 开发与验收

### 01 后台申请与回退

- 建议 FilePreviewResourceRetVo 增加可选 readerHandle，仅对灰度候选签发。随机句柄在 Redis 关联原会话，寿命不超过原会话。保留全部旧字段及语义。新增 fileSave 下 POST 申请和关闭接口，兼容无登录 H5，以句柄校验会话，不接受客户端源 URL、权限、租户或文件 ID。限制频率和并发，检查匿名路由、防重过滤和日志脱敏。
- 申请时复核会话、租户、文件状态和原场景权限，网盘保留 storeFileId 供复核。仅允许明确可向浏览器交付原文的文件，不能从禁止下载推导允许原文。未明确的权限沿用原合规路径，鉴权失败直接拒绝。水印来自授权信息，保留业务可选水印语义，强制水印不得被客户端关闭或因格式限制静默丢失。
- 后台配置引擎 kk（默认）或 viewer、格式白名单（初始仅 PDF）、灰度租户/用户、回退开关、超时、内部服务地址、取件 origin、source 和 tenant。密钥仅从服务端环境注入，禁止进入前端配置、响应、日志和异常。当前单实例绑定一个来源和租户，按可信租户映射实例，未映射走原路径。
- 校验真实文件名、类型、大小。PDF 上限 8 MiB，超限直接走旧路径。后台用固定内网 origin 拼接 getPreviewFile 会话路径，禁止从 Host 或外部 URL 推导。容器须能直取文件且无重定向。Viewer 专用完整取件地址不下发，旧 previewUrl 仍是浏览器已有的相对流路径。
- 以 Bearer 服务凭证 POST /api/previews，传 source、tenant、fileId、可信 version（可省略）、name、url、permissions、watermark、viewer。服务同步取件最多 20 秒，协调各层超时。后台保留 id，仅返回引擎、校验过的相对 /view/ 入口和不透明关闭句柄。入口 180 秒内一次兑换，HttpOnly Cookie 会话 600 秒。每次打开独立申请，关闭按句柄 DELETE /api/previews/{id}，原授权到期或撤销时后台定时清理并重试，禁止续开超出原授权。验证延迟兑换和撤销失败窗口，无法满足授权时限则不开放。
- 非灰度或不支持的格式维持原路径。超时、容量满、服务不可用等技术失败仅在原授权仍有效且策略允许时回退一次。权限拒绝、失效、租户不符不降级。无可用旧服务时明确提示重开，不循环申请。
- 自动验收用模拟服务验证请求契约、旧客户端兼容、重复兑换、伪造句柄、跨租户、删除、超限、401/403、415、502/503、超时、撤销及敏感字段隔离。人工验证无需，真实链路见 05。

#### 01 接入记录

- 后台配置前缀 `fa.file-reader`。默认 `engine=kk`，灰度时设 `engine=viewer`、`formats=pdf`、`tenant`（单个实际租户 ID）、`users`（用户 ID 列表，空表示该租户所有符合条件的用户）、`source`、`endpoint`（Viewer 内网源站）、`origin`（宿主取件源站）。两个源站均只含协议、主机和可选端口。密钥通过后台环境变量 `FA_FILEREADER_KEY` 注入，至少 32 字节可见 ASCII。默认 `timeout-seconds=25`、`fallback=true`。修改配置后重启生效，切回 kk 时保留服务配置直至旧会话清理完毕。
- 普通附件无独立租户归属字段，当前仅向符合灰度、本人创建、允许下载、文件名/扩展名/MIME 匹配、大小 1 字节至 8 MiB 且水印可完整传递的 PDF 提供 readerHandle。网盘内部兑换保持旧路径，场景绑定与权限复核归 03。无句柄沿用原流程。
- POST `/api/base/admin/fileSave/openReader`，请求头 `X-Reader-Handle` 传 readerHandle，可选查询参数 compact、legacy。engine=viewer 时使用 entry 一次并保留 closeHandle，engine=kk 时复用原资源。POST 同目录 closeReader，用同名请求头传 closeHandle。两个接口都不缓存或记录请求体、返回值。关闭失败后台重试。
- 宿主每 5 秒检查会话，提前 30 秒安排撤销。剩余时间不足撤销余量加申请超时时间时按回退策略处理。进程停机、网络故障或定时任务延迟仍可能造成过期偏差，严格截止时间场景保持 kk，待服务支持绝对截止时间后再开放。
- 自动验收通过，FileReaderBizTest、FilePreviewAccessTest、RequestAgainFilterTest 共 24 项。Viewer 使用本地 HTTP 模拟服务，Redis 和文件查询使用 mock。真实服务、存储、反向代理和双端验收归 05。

### 02 管理端普通附件

- 扩展共享 fileSave.ts 类型和申请方法，管理端复用。FilePreviewPage、FilePreviewModal、FaFileViewModal 经 FaFileView 按需申请，FaFileUrlView 支持授权资源和旧 URL 两种调用。Viewer 入口直接放入同源 iframe，保留 no-referrer，旧 URL 不送新服务。保留取消、上下文检查、下载和水印，避免双层水印。
- 自动验证组件重渲染不重复申请、切文件不串页、迟到响应释放、重开取新入口、旧响应仍走 kk。iframe load 不能证明渲染成功，提供手动切换旧服务，切换前后台复核授权。人工验证需要，普通附件页面与弹窗检查 PDF 翻页、缩放、水印、下载和回退，非 PDF 行为不变。

#### 02 验收记录

- 2026-12-14，开发环境改由 Spring 直接加载工作区 .env。用户截图确认管理端普通附件已通过真实授权链路打开新阅读器，11 页 PDF 首屏、水印和旧版切换入口正常。
- 共享服务 12 项测试、组件生命周期模拟、定向类型检查和 lint 通过。关闭水印或隐藏下载的调用保留旧链路。真实弹窗重开、故障回退和双端联调在 05 继续验证。

### 03 网盘

- /admin/disk/doc/view/[id] 传完整资源给共享组件，后台在网盘授权时绑定场景，禁止绕到普通 fileId 重签。FileIcon、FileSaveDetail、FileTable 下载和 OnlyOffice 保持原流。FileSaveHisTable 当前走普通文档路由，核实历史版本归属后再开放，未确认保持原路径。
- 自动验证越权、目录、撤权、文件替换和历史版本，以及非阅读操作零 Viewer 申请。人工验证需要，从网盘打开 PDF、切文件、下载、查看图片和编辑文档。

### 04 H5

- 保持 exchangePreviewTicket 一次兑换和 auth=false。用原资源句柄申请 compact 模式，正式页面仅缓存可恢复的宿主资源，不写入 entry。刷新、返回和重试检查 expiresAt，有效期内重新申请，过期提示返回宿主重新授权。演示和无句柄资源维持原逻辑。
- 自动验证重复挂载、清除 ticket、刷新、失效、回退及原生分流。人工验证需要，手机浏览器和应用 WebView 检查 Cookie、横竖屏、水印、返回再进和长时间阅读。

### 05 联调与上线

- 管理端和 H5 各自同源代理 /view/、/reader/、阅读器静态资源和必要的会话读取路径，核对根路径冲突、Host、HTTPS、Cookie 和 iframe 策略。禁止公网申请和撤销，入口及源路径日志脱敏。正式服务 /healthz 预期 204。
- 自动验证本地与私有对象存储真实 PDF、边界大小、16 会话容量及超额、服务重启和旧服务不可用。同样本对照 kk 首屏、失败率、峰值内存与 CPU，记录回退原因。人工验证需要，先测试租户普通附件，再网盘和 H5，确认权限、水印、首屏和稳定性后扩大范围。切回 kk 后新打开立即走旧链路，验证在途会话关闭与清理。
- 单独提出的服务侧需求，暂不实施。若要求严格同步宿主截止时间，建议 Viewer 支持绝对过期上限。若要求渲染失败自动回退，建议提供可校验来源和会话的就绪及错误通知。当前仅承诺申请阶段技术故障自动回退，打开后手动切换。

### 06 Office

- PDF 验收后按 Word、Excel、PowerPoint 分批放开。配置 Gotenberg，源件与输出各限 8 MiB。仅可信版本启用缓存，转换排队、失败和重试由阅读器负责。自动验证冷启动、缓存命中、版本更新、并发、转换停机与 PDF 独立可用。人工验证需要，对照中文字体、分页、表格打印布局和静态幻灯片。

### 07 其他格式

- 逐类评估图片、音视频和 UTF-8 文本，默认保留原生体验。自动验证格式、大小、Range 和权限。人工验证需要，比较移动端手势、媒体全屏水印和文本显示。OFD 等未覆盖文档继续使用 kk。

# WHPU 学费缴纳接口核验与接入记录

来源：2026-12-20 公开前端脚本/模板只读分析及真机（PJJ110）单账号只读联调。仅记录公开入口、接口结构与验证状态，不保存真实学号、姓名、金额、订单号、Cookie 或认证票据。

## 入口与认证

- 官方入口：融合门户 `https://e.whpu.edu.cn/` →「学生网上缴费系统」→ 经 `cas.whpu.edu.cn/authserver` 单点登录进入校园统一支付平台 `https://wssf.whpu.edu.cn/wsyh/aAppPage/index.aspx?type=1&ReferUrl=https://cas.whpu.edu.cn/authserver/#/homeMain/MainPageQfShow`。
- 融合门户下发的跳转链接为 `http://wssf.whpu.edu.cn:80`，客户端按与教务一致的策略仅对顶层 `GET` 自动升级为 `https://wssf.whpu.edu.cn:443`，保留编码路径与查询参数，不放开明文 HTTP。
- 业务鉴权依赖 `wssf.whpu.edu.cn` 域下的 `ASP.NET_SessionId`（`HttpOnly; SameSite=Lax`）Cookie；内置 WebView 进入 `/wsyh/aAppPage/` 业务页后通过 `CookieManager` 交接并存入加密 `TokenStore`（排除云备份），清除全部内置网页登录态时同步清除。

## 只读查询接口（均走 `POST /wsyh/aAppPage/index.aspx/BaseInfo`）

响应外壳均为 `{"d":"<JSON字符串>"}`，会话失效时内层返回 `code="2000"`。

| 用途 | `methodName` | 公开前端字段 |
| --- | --- | --- |
| 待缴总览与账号归属 | `ht01` | `ExData.xh`（本地 SHA-256 截断后仅作分区键）、`context[0].qfzje`、`SqlQfZje`/`SqlQfNums`、`OracleQfZje`/`OracelQfNums` |
| 学费待缴明细 | `ht02` | `zje`、`znums`、`sjzje`、`istzjf`/`tzjfts`、`context[].sfqjdm`、`detil[]`（`sfxmdm`、`sfxmmc`、`ysje`、`tfje`、`jmje`、`HjAble`/`hjje`、`sjje`、`qfje`、`yjje`） |
| 其他待缴明细 | `ht03` | `context[].sfpch`、`detil[]`（`sfxmdm`、`sfxmmc`、`sfbz`、`qfje`） |
| 历史缴费订单（分页） | `ht05` | 入参 `page`（从 0 起，每页 10 条）、`startDate`/`endDate`/`dateType`/`isSuccess`；返回 `CxId`、`ddh`、`ddrq`/`ddsj`、`ddje`、`jyyh`、`sflx`、`jfqd`、`jyzt` |
| 单笔订单明细与票据状态 | `ht06` | `scontext.Order`、`Details[].sfqjdm/context[]`、`Dwmc`、`BillAble`/`BillCreated`/`IsSq`/`Pid`/`EbillNo` |
| 学费/其他收费单列表 | `ht07` / `ht09` | `sfdh`/`sid`、`sfrq`、`week`、`zje`/`sjje`、`jyyh`、`Category` |
| 收费单明细与票据状态 | `ht08` / `ht09s` | `Sfdh`、`Sfrq`、`Content[].sfqjdm/sfdList[]`、`BillAble`/`BillCreated`/`IsSq`/`Pid`/`EbillNo` |

## 电子发票与官方缴费边界

- **电子发票查询**：`POST /wsyh/api/user/EbillData/GetBusPicture`（入参 `pid`、`gType`、`sflx`），返回 `RetCode="T"` 与 `Content[]`（`Name`、`BillType`、`ImgUrl`、`ImgData`、`DownUrl`）。支持直链图片/PDF、内联 `data:` Base64 以及 `PdfViewer.aspx` HTML 内的 `setData('<Base64 PDF>')` 提取，在应用内完成预览、缩放、Android 系统打印与另存/分享。
- **写操作边界**：缴费下单（`ht13`/`ht15` → `BankPagePay.aspx` → 微信支付）与待申请开票（`BillApply.aspx`）均留在内置官方网页由用户本人操作，原生层不发起任何支付或开票提交。
- **视口修复**：`wssf.whpu.edu.cn` 为 Ionic v1 页面（`html, body { height: 100%; overflow: hidden; }`），在 Android 16 零初始 CSS 视口设备上通过 `TuitionViewportFix` 恢复根节点高度与 `rem` 计算。

## 验证状态

- 单元测试覆盖 `WhpuCampusService.TUITION` 白名单/HTTPS 升级/微信 Referer、`WhpuTuitionParser`（总览/待缴/历史/收费单/电子票据与 `PdfViewer.aspx` Base64 提取/会话失效）、`WhpuTuitionProvider` 本地服务集成与会话持久化。
- PJJ110 实机已核验：融合门户 HTTP:80 自动升级 HTTPS 进入缴费平台、Cookie 自动交接、`ht01`/`ht05`/`ht06`/`ht07`/`ht08` 真实同步与历史订单/收费单明细展示、离线缓存保留。
- 受当时学校 `rump` 网关临时 403 限制，`TuitionViewportFix` 白屏修复、电子发票真实渲染打印及微信缴费中间支付网关域名仍待学校站点恢复后继续实机复核（如遇未收录的收单银行域名，客户端诊断横幅将直接提示目标 origin 以便补充白名单）。

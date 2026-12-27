# 插件规范 v1（manifest.json / endpoints.json）

对应任务：`gtask_acbf94774f`（M1-1）。本文件是插件系统的唯一权威规范；
`PluginMeta` 中未在本文件出现的字段一律删除。

## 1. 包结构

插件是一个 zip，根目录包含：

```
manifest.json     必填，插件身份与声明
endpoints.json    必填，声明式接口定义
```

不允许包装目录：`manifest.json` 与 `endpoints.json` 必须直接位于 zip 根。

导入校验（常量与 `PluginFiles` 保持一致）：

- entry 数 <= 512；解压后总大小 <= 64 MiB；`manifest.json` 读取上限 1 MiB；
- 超限错误文案引用同一常量，不在文案里写死数字；
- `id` 必须匹配 `^[a-zA-Z0-9_-]+(\.[a-zA-Z0-9_-]+)*$`（不含 `.`、`..`，无首尾点、无连续点），
  并做 canonical 路径包含校验；任何越界 entry 整包拒绝，不做部分导入。

同一 `id` 再次导入视为覆盖安装：先解压到临时目录并完成校验，通过后再替换旧目录；校验失败保留旧插件不动。

## 2. manifest.json

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `id` | string | 是 | 唯一标识，同时是安装目录名，规则见 §1 |
| `name` | string | 是 | 展示名，非空 |
| `version` | int | 是 | 插件版本号，>= 1；用于展示与覆盖提示 |
| `minAppVersion` | int | 否 | 缺省 `0` = 不限制。按宿主 `versionCode` 比较（0.22.1 为 `79`）：`hostVersionCode >= minAppVersion` 才允许安装；不满足时确认页进入阻断态，只保留「关闭」，error code `app_version_too_low`，阻断文案同时写出所需版本与当前版本：「需要应用版本 ≥ %1$d，当前 %2$d」/ "Requires app version %1$d or newer (current %2$d)" |
| `baseUrl` | string | 是 | 接口基地址，必须是 http/https 绝对地址，不含 query/fragment；宿主去掉末尾 `/` 后使用 |
| `capabilities` | string[] | 否 | 能力声明，枚举见 §3；仅用于导入时告知用户，**不是权限闸门** |
| `imageCipherKey` | string | 否 | 图片解密密钥，UTF-8 编码后 16 字节（AES-128）；**永不展示在确认页** |
| `imageCipherIv` | string | 否 | 图片解密 IV，UTF-8 编码后 16 字节，缺省等于 key；**永不展示在确认页** |
| `imageCipherHosts` | string[] | 否 | 需要图片解密的主机名（完整 host，不含 scheme/path） |

未列出的 manifest 字段一律忽略（未知字段不阻断导入）。

### 2.1 字段去留结论

| 字段 | 结论 | 理由 |
|---|---|---|
| `minAppVersion` | 保留 | 与 `versionCode` 比较，导入确认页阻断即可防旧版本误解新字段 |
| `capabilities` | 保留 | 闭集枚举 + 中英标签，确认页据此告知用户；未知 slug 原样展示不阻断 |
| `requiresWebview` | 从规范与 `PluginMeta` 删除 | 应用没有插件 WebView 能力；旧 manifest 写 `true` 时按 `unsupported_feature` 拒绝导入，`false` 或缺省忽略 |
| `language` | 从规范与 `PluginMeta` 删除 | 仓库内零消费方，未生效字段 |
| `icon` | 从规范与 `PluginMeta` 删除 | 未实现图标加载；确认页统一用首字母方块占位 |

`PluginMeta` 最终字段：`id`、`name`、`version`、`minAppVersion`、`baseUrl`、`capabilities`、
`imageCipherKey`、`imageCipherIv`、`imageCipherHosts`。其余一律移除。

### 2.2 imageCipher（缩略图解密）语义

当缩略图主机命中 `imageCipherHosts`（精确匹配 `URL.host`）时，应用拉取图片字节后用
AES-128-CBC / PKCS5Padding 解密：

- key 取 `imageCipherKey` 的 UTF-8 字节；iv 取 `imageCipherIv`（缺省同 key）的 UTF-8 字节；
- 服务端返回原始密文；直接解密出现 `BadPaddingException` 时，把字节按 Base64 解码后再试一次；
- 解密失败退回原始字节加载（不阻断列表展示）；
- 这是站点侧混淆，不是安全边界，密钥随 manifest 明文分发。

## 3. capabilities 枚举（v1）

| slug | en | zh-rCN | 使用条件 |
|---|---|---|---|
| `browse` | Browse library | 浏览列表 | 有 `home`/`browse` 端点 |
| `search` | Search | 搜索 | 有 `search` 端点并调用 |
| `play` | Play streams | 播放 | 有 `stream` 端点 |
| `playHeaders` | Send custom headers when playing | 播放时携带自定义请求头 | `stream` 返回 `headers` |
| `imageDecrypt` | Decrypt images | 图片解密 | 有 `imageCipherKey` + `imageCipherHosts` |

规则：

- 确认页**不显示原始 slug**，按上表显示本地化标签；
- 未列出的 slug **不隐藏**：原样显示 slug 并追加「未识别能力 / (unrecognized)」；
- 未知 slug 不阻断安装；
- 声明了某个 capability 但 `endpoints.json` 没有对应端点，属于插件自身问题，宿主不校验、不阻断。

## 4. 网络与明文规则

**声明 host 集合** = `host(baseUrl)` ∪ `imageCipherHosts`（去重、保持顺序）。v1 不新增 manifest `hosts` 数组，
确认页展示的就是这个集合。

注意：声明 host 集合是**允许明文 `http` 的主机集合**，不是域名白名单——插件对任意主机的 `https` 访问不受域名限制（由系统 TLS 校验），因此确认页展示的是「哪些主机可能收到明文请求」，不是「插件只能访问这些主机」。

宿主在每次请求发出前校验（`usesCleartextTraffic` 已从 manifest 移除）：

1. 目标是 `http://` 时，host 必须属于声明 host 集合，否则拒绝；
2. 其余请求（封面图、外链、第三方 CDN、流地址）强制 `https://`；
3. **重定向逐跳校验**：每一跳都按 1/2 重新判定，不得依赖 `HttpURLConnection` 的自动跟随；
4. endpoint 的 `request.url` 解析后 host 必须等于 `host(baseUrl)`（相对路径或 baseUrl 下的绝对地址），否则拒绝——否则确认页展示的范围会小于实际请求范围；
5. 被拒绝时给用户可读文案：「此地址未声明允许明文访问（http），已阻止连接」/ "This address is not declared for plain HTTP; connection blocked."，error code `cleartext_blocked`。

除 http/https 外的协议一律拒绝（同样归 `cleartext_blocked`）。

## 5. endpoints.json

顶层是对象，键为端点名：`home`、`browse`、`search`、`stream`。`home` 必填，其余按需。
其他顶层键（如 `$ext`、`detail`、`thumb`）忽略，可用作注释或作者自检。

每个端点对象：`{ "request": {...}, "response": {...} }`。

### 5.1 request

```json
{
  "method": "GET",
  "url": "{baseUrl}/search?q={query}&page={page}",
  "headers": { "Referer": "https://example.com/" }
}
```

- `method`：缺省 `GET`；v1 仅支持 `GET`，其他值导入时拒绝（`manifest_invalid`）。
- `url`：缺省 `{baseUrl}/`。可用占位符：`home` 用 `{baseUrl}`；`browse` 用 `{baseUrl}`、`{path}`、`{page}`；`search` 用 `{baseUrl}`、`{query}`、`{page}`；`stream` 用 `{baseUrl}`、`{path}`。
- `headers`：请求头键值对，随该端点请求发送；**只作用于本端点**，不存在全局默认头（实现中未生效的 defaultHeaders 在 M1-3 删除）。头名须为合法 HTTP token，头值不得含 CR/LF/控制字符；禁止 `Host`、`Connection`、`Content-Length`、`Transfer-Encoding`，出现即拒绝导入。
- 若本端点未指定 `User-Agent`（头名不区分大小写），宿主补默认值：
  `Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36`。
- `sample`：可选，作者自检用的样例参数，宿主不发送、不解析。

#### buildUrl 参数编码规则

- `{baseUrl}` 原样替换（宿主已去掉末尾 `/`），不做百分号编码；
- `{page}` 为十进制整数字符串（从 1 开始），不编码；
- `{query}`、`{path}` 等其余占位符的取值在替换前按 UTF-8 做百分号编码：**保留** `A-Z a-z 0-9 - . _ ~ / :`，其余字符（空格、`&`、`?`、`#`、`%`、`+`、`=`、非 ASCII 等）一律编码（空格编码为 `%20`，不是 `+`）；
  - 保留 `/` 与 `:` 是为了让 `{path}` 既能传站点路径（`/category/hot/`），也能传归一化后的绝对地址（`https://example.com/category/hot/`）；若整体 `URLEncoder.encode`，`/` 与 `:` 会被编成 `%2F`/`%3A`，`{path}page/{page}/` 这类模板会被拼坏；
  - 模板字面量部分不编码，只编码被替换的值；
- 模板中未在参数表内的 `{...}` 原样保留，不替换也不报错；
- 示例：`query = "C# 教程&a=1"` 代入 `{baseUrl}/search/{query}/?page={page}` →
  `https://example.com/search/C%23%20%E6%95%99%E7%A8%8B%26a%3D1/?page=1`。

### 5.2 response

```json
{
  "type": "json",
  "items": "$.data.list[*]",
  "map": {
    "title": { "jsonPath": "$.name" },
    "path":  { "jsonPath": "$.id" },
    "thumb": { "jsonPath": "$.pic" },
    "isDir": { "jsonPath": "$.is_dir" }
  },
  "nextPage": "$.data.has_next"
}
```

- `type`：`html`（缺省）或 `json`；其他值拒绝导入。
- `items`：`html` 为 CSS 选择器（Jsoup），`json` 为 JSONPath；缺省时整页/整根作为唯一一项。
- `map` 的键：`title`、`path`、`thumb`、`url`、`isDir`；`stream` 额外支持 `mimeType`、`headers`、`userAgent`。其他键忽略。
  - html 字段取值：`const`（字符串原样；对象/数组序列化为紧凑 JSON 文本）/ `selector` + `attr`（可叠加 `json`：把 attr 值当 JSON 解析后按 JSONPath 取首值）/ `text: true`（文本，空时回退元素 data）/ `regex`（取第一个捕获组，须含捕获组）；省略 `selector` 表示作用于条目根元素；
  - json 字段取值：`const` / `jsonPath`（相对当前行求值，字符串原样，数值/布尔转字符串，对象/数组转 JSON 文本）；非对象行按空对象处理；
  - 路径求值取首值，无匹配得 null。
- JSONPath 子集（`items` / `jsonPath` / `json` 共用）：可选前缀 `$`；`.` 分隔属性名；`[*]` 展开数组；`[n]` 下标。不支持过滤器、递归下降、括号属性名、切片。
- 三项 `title`、`path`、`url` 全空的行丢弃。
- `path` / `thumb` 为相对地址时按 `baseUrl` 补全：以 `/` 开头 → `baseUrl + raw`，否则 `baseUrl + "/" + raw`；已是 `http(s)://` 的原样保留；空串保持空串；归一化不再编码。`url` 不做归一化，保留原文。
- `isDir` 未显式给出时，`path` 以 `/` 结尾或最后一段不含 `.` 视为目录；直接写布尔字面量时全部条目同值。

### 5.3 翻页（HTML 与 JSON 同一套语义）

| 端点 | 是否翻页 | 说明 |
|---|---|---|
| `home` | 否 | 单页，`nextPage` 忽略，`hasMore` 恒为 false |
| `browse` | 是 | 滚动到底且 `hasMore = true` 时请求 `page + 1`，结果追加 |
| `search` | 是 | 同上 |
| `stream` | 否 | 只取第一条 |

`nextPage` 写法：

- `html`：对象 `{ "selector": "..." }` 命中即 `hasMore = true`（`selector` 为空/缺失拒绝导入；附加键如 `exists` 忽略），或布尔值直接给出；
- `json`：JSONPath 字符串 `"$.data.has_next"`，对响应根求值取首值，按真值规则判定；也允许对象 `{ "jsonPath": "..." }` 或布尔值；JSON 类型下写 `selector` 拒绝导入；
- 真值规则：`true`、非零数值、非空字符串（且不等于 `"false"` / `"0"`）、非空数组/对象为真；`null`、`false`、`0`、空字符串、空数组/空对象为假；
- 缺省 `nextPage` 视为 `hasMore = false`；
- 页码由宿主从 1 递增，通过 `{page}` 注入 `browse` / `search` 的请求。

### 5.4 stream 端点

`stream` 用 `map` 解析单个条目（取 `items` 第一条）的播放信息，宿主读取字段：

| 字段 | 说明 |
|---|---|
| `url` | 播放地址，必填，空则视为无源（`stream_unresolved`） |
| `path` | 回传路径 |
| `title` | 标题 |
| `thumb` | 封面 |
| `headers` | 对象，播放器请求头（Referer、Origin、Cookie 等） |
| `mimeType` | 覆盖 MIME 类型，形如 `type/subtype`（如 `application/vnd.apple.mpegurl`）；非法值忽略 |
| `userAgent` | 覆盖播放器 UA |

`headers` / `mimeType` / `userAgent` 必须从 response 的 `map` 中真正解析出来并透传到播放器，不得返回空值：

- `headers`：html 用 `const` 对象（输出 JSON 文本），json 用 `const` 对象或 `jsonPath`（命中对象转 JSON 文本、命中字符串原样）；解析失败视为无头；
- 透传时丢弃由底层管理的头：`Host`、`Connection`、`Content-Length`、`Transfer-Encoding`、`Range`；头名非法或头值含控制字符的条目丢弃；
- `userAgent` 优先级：`userAgent` 字段 > `headers` 中的 `User-Agent`（不区分大小写）> 播放器默认 UA；
- `mimeType` 合法时强制作为播放源 MIME（HLS 依赖它选择解析器），空/非法时传 null 由播放器推断；
- `url` 须为完整 `http(s)://` 地址，并满足 §4 的网络与明文规则（第三方域名必须 https）。

## 6. 错误码

错误码为稳定字符串（小写下划线），随错误消息展示/记录，UI 文案 key 见 `core/ui` strings。

### 6.1 导入与校验阶段

| code | 含义 |
|---|---|
| `manifest_missing` | `manifest.json` 缺失或不是合法 JSON 对象 |
| `manifest_invalid` | 必填字段缺失或取值非法（`name` 空、`version < 1`、`baseUrl` 非 http/https 或含 query/fragment、`minAppVersion` 非整数、`capabilities` 非字符串数组）；`endpoints.json` 缺失/非法；`method` 非 `GET`；`response.type` 非 `html`/`json`；`nextPage` 与类型不匹配；`headers` 非法或含受禁头名；`regex` 无捕获组 |
| `manifest_invalid_id` | 插件 id 不合法 |
| `app_version_too_low` | `minAppVersion` 高于当前 `versionCode` |
| `unsupported_feature` | 旧 manifest 写 `requiresWebview: true` 等当前版本不支持的能力声明；文案「此插件需要 WebView，当前版本不支持」/ "This plugin needs WebView, which this version does not support" |
| `package_too_large` | 解压后总大小超过 64 MiB（或 `manifest.json` 超过 1 MiB） |
| `too_many_files` | 包内条目数超过 512 |
| `zip_slip` | 包内存在越界路径（绝对路径、`..`、解析后逃出目标目录），或 zip 损坏/为空 |
| `io_error` | 打开 SAF 输入流、读写文件失败 |

### 6.2 运行阶段

| code | 含义 |
|---|---|
| `cleartext_blocked` | 请求为未声明 host 的 http，或非 http/https 协议（含重定向的每一跳、播放地址、封面图） |
| `endpoint_missing` | 调用的端点未在 `endpoints.json` 中定义 |
| `network_error` | DNS 失败、连接/读取超时、IO 异常 |
| `http_error` | 上游返回非 2xx（消息附带状态码） |
| `response_parse` | 响应体无法按 `response.type` 解析 |
| `stream_unresolved` | 未声明 `stream` 端点或首条结果 `url` 为空（界面提示「无法解析播放地址」） |

### 6.3 HTTP 行为

- 仅 `GET`；连接超时与读取超时各 30 秒；
- 重定向手动逐跳跟随并按 §4 校验，不依赖客户端自动跟随；
- 响应体按 UTF-8 读取；
- 全部网络调用为同步阻塞，调用方须在 IO 线程执行。

## 7. 与 M1-2 / M1-3 的对应

- M1-2 确认页：身份块读 `name`/`version`/`id`（`icon` 已从 `PluginMeta` 移除，统一首字母方块占位）；网络范围读 §4 的声明 host 集合；能力块读 §3（含未识别 slug 展示规则）；`minAppVersion` 按 §2 阻断；`imageCipherKey`/`imageCipherIv` 永不展示。
- M1-3 实现：§2.1 删除 `requiresWebview`/`language`/`icon`；§5.1 参数编码（保留 `/`、`:`）与默认 UA、删除未生效的 defaultHeaders；§5.2 `map` 支持 `mimeType`/`headers`/`userAgent`；§5.3 JSON 翻页；§5.4 stream 字段透传与头过滤；§4 请求前校验与逐跳重定向校验；§6 错误码映射。

## 变更记录

| 版本 | 日期 | 说明 |
|---|---|---|
| v1 | 2026-12-27 | 定稿：manifest 字段语义与去留、capabilities 枚举与标签、host/明文规则、endpoints 请求/响应/翻页、buildUrl 编码、stream 透传、错误码 |

# 插件导入确认页 · 交互与文案设计

对应任务：`gtask_f0b147b8a8`（M1-2）。落在 `feature/settings/screens/plugin/`，与 M1-3 的代码实现并行。
本稿已按 `docs/plugin-spec.md` 定稿对齐：`capabilities` 5 个 slug（无 `webview`）、`requiresWebview: true` 导入即拒、`minAppVersion` 阻断文案带当前版本；字段清单以 spec §2 的 `PluginMeta` 最终字段为准。

> `.gitignore:51` 的 `!docs/*.md` 已放行 `docs/` 下的 md（`git check-ignore` 确认不被忽略），本文件与 `docs/plugin-spec.md` 提交时无需 `git add -f`。

## 1. 现有缺口

现在的流程是：打开 SAF → `importZip(uri)` → 直接解压、`deleteRecursively()` 覆盖、装完只给一个 `error` 红字。
用户在这个过程中**一次性**同意了三件他看不见的事：

1. 这个包来自哪里、可以访问哪个域名（`baseUrl`、`imageCipherHosts`）；
2. 它声明了哪些能力（`capabilities`），会不会发自定义请求头、会不会解密图片；
3. 它要覆盖掉已有的同名插件目录。

所以确认页要回答的就三个问题：**是谁 / 要连哪 / 要覆盖谁**。

## 2. 流程（4 步，只有一个决定点）

```text
[A] 导入插件按钮
  → SAF 选 zip
[B] 解析中（不可取消，≤1s，仅读 manifest）
  → 解析失败：留在列表页 + 底部 Snackbar（不弹窗，不打断）
[C] 确认页（全屏页面，非 Dialog；内容可能超一屏）
  可安装：主按钮「安装」  ← 唯一决定点；次按钮「取消」← 返回列表页，不保留任何内容
  阻断态：只留「关闭」，不渲染「安装」（两种，见第 3 节）
[D] 安装中（覆盖 C，显示进度）
  → 成功：返回列表页，新插件在顶部高亮一次
  → 失败：留在失败态，给"重试 / 关闭"
```

- **为什么是全屏而不是 AlertDialog**：要展示 host、capabilities 列表和 http 警告，Dialog 在长内容时滚动很别扭，而且 Android 上 Dialog 的返回键语义和页面返回容易混。用 `NextTopAppBar`（标题「安装插件」+ 返回箭头）与现有 `PluginSettingsScreen` 保持同一骨架。
- **安装中的进度不能换成不确定转圈**：P0-2 加上解压上限后大包会跑几秒，进度用 `LinearProgressIndicator` 覆盖在确认页底部，按钮禁用并显示「正在安装…」，同时 `BackHandler` 拦截返回（否则中途退出会留下半截目录）。

## 3. 确认页布局（自上而下）

```text
┌─────────────────────────────────────────┐
│ ←  安装插件                              │  NextTopAppBar
├─────────────────────────────────────────┤
│  [icon 40dp]  插件名称            v1.2   │  ① 身份块
│               com.example.xyz           │
├─────────────────────────────────────────┤
│  将连接至                                 │  ② 网络范围 ×N
│  ●  https://api.example.com             │
│  ○  media.example.com   （图片解密）      │
│  其他域名仅允许 https                      │
├─────────────────────────────────────────┤
│  ⚠ 此地址使用明文 HTTP，仅建议在内网使用    │  ② 仅 baseUrl 为 http 时出现
├─────────────────────────────────────────┤
│  需要的能力                               │  ③ capabilities ×N
│  · 浏览列表                               │
│  · 搜索                                  │
│  · 播放                                  │
│  · 播放时携带自定义请求头                  │
│  · 图片解密                               │
├─────────────────────────────────────────┤
│  ⚠ 将覆盖已安装的「xyz」v1.0               │  ④ 仅同名已装时出现
├─────────────────────────────────────────┤
│                          [取消] [安装]    │  ⑤ bottomBar 操作栏
└─────────────────────────────────────────┘
```

要点：

- **① 身份块**：`name` + `version` 同排（version 用 `labelMedium` + `tertiaryContainer` 小圆角 badge）；`id` 单独一行 `onSurfaceVariant` + 等宽字体，因为它是用户判断"是不是重复包/马甲包"的唯一依据。`icon` 为空时用首字母方块占位（不要空白，否则左边会塌陷）。
- **② 网络范围**：必须是**完整 host**（`api.example.com`），不能只显示根域。每条前缀用一句 type-of-access 说明而不是图标：`●` 普通访问，`○` 图片解密。不展示 `baseUrl` 的 path（用户不关心，长 path 还会把行撑爆；单行省略 + 长按复制）。
- **http 警告**：直接放在该 host 行的正下方，`errorContainer` 底色，不放到页面末尾——警告离开它所描述的那一行就失效了。文案按 PM 决策：「此地址使用明文 HTTP，仅建议在内网使用」。
- **③ capabilities**：**不要显示原始 slug**，按 spec §3 的标签表显示本地化文案，**v1 共 5 个 slug**：`browse` 浏览列表 / `search` 搜索 / `play` 播放 / `playHeaders` 播放时携带自定义请求头 / `imageDecrypt` 图片解密（`webview` 已从枚举去掉：应用没有插件 WebView 能力）。未列出的 slug 原样显示 slug 并追加「未识别能力 / (unrecognized)」，**不阻断安装**——静默隐藏等于骗用户点了头。capabilities 只作同意声明，不作权限闸门。
- **阻断态（两种，均只留「关闭」、不渲染「安装」）**：
  1. `minAppVersion` > 当前 `versionCode`（79）：③ 块位置替换为阻断说明「需要应用版本 ≥ X，当前 79」（`app_version_too_low`）；
  2. 旧 manifest 写 `requiresWebview: true`：③ 块位置替换为「此插件需要 WebView，当前版本不支持」（`unsupported_feature`，spec §6.1）。WebView 相关的阻断说明用 `errorContainer` 底色，与其说“安装不了”，不如直接说清“为什么装不了”——用户才不会反复重试。`requiresWebview: false` 或缺省不触发，按未识别字段忽略。
- **④ 覆盖提示**：只在同 id 插件已存在时出现，带旧版本号。这里已经是第二次确认（第一次是点"安装"），所以不再为覆盖单独弹窗，一层就够。
- **⑤ 操作栏**：`安装` 是 filled `Button`，`取消` 是 `TextButton`。`安装` 不默认聚焦、不进键盘回车触发链路——用户可能在连点，不能让他误触直接装上。

## 4. 删除确认（同一屏，和 M0-1 一起做）

现在的 `IconButton(Delete)` 点一下就是 `deleteRecursively()`，无二次确认。补一个 `AlertDialog`：

- 标题：`删除「{name}」？`
- 正文：`将移除该插件及其缓存，已下载的视频不受影响。`
- 主按钮：`删除`（`error` / destructive 样式）；次按钮：`取消`
- 触发后若该插件是当前源，按现有逻辑把 `pluginSourceId` 回退到首页源，并在列表页顶部 Snackbar 提示 `已切回首页源`，否则用户会以为列表变空是坏了。

## 5. 文案表（`core/ui/.../values/strings.xml` 新增，同步 `values-zh-rCN`）

| key | en | zh-rCN |
|---|---|---|
| plugin_import_confirm_title | Install plugin | 安装插件 |
| plugin_import_parsing | Reading plugin… | 正在读取插件… |
| plugin_import_connecting_to | Connects to | 将连接至 |
| plugin_import_host_cipher | image decryption | 图片解密 |
| plugin_import_http_warning | Plain HTTP — use only on a local network | 明文传输，仅建议在内网使用 |
| plugin_import_capabilities | Requires | 需要的能力 |
| plugin_import_capability_unknown | (unrecognized) | （未识别能力） |
| plugin_import_overwrite | Replaces installed 「%1$s」 v%2$d | 将覆盖已安装的「%1$s」v%2$d |
| plugin_import_install | Install | 安装 |
| plugin_import_installing | Installing… | 正在安装… |
| plugin_import_cancel | Cancel | 取消 |
| plugin_import_failed | Install failed | 安装失败 |
| plugin_import_retry | Retry | 重试 |
| plugin_import_err_too_large | Plugin package is too large (limit %1$s) | 插件包过大（上限 %1$s） |
| plugin_import_err_too_many_files | Plugin package has too many files (limit %1$d) | 插件包文件过多（上限 %1$d 个） |
| plugin_import_err_manifest | manifest.json missing or invalid | manifest.json 缺失或格式错误 |
| plugin_import_err_id | Invalid plugin id | 插件 id 不合法 |
| plugin_import_err_app_version | Requires app version %1$d or newer (current %2$d) | 需要应用版本 %1$d，当前 %2$d |
| plugin_import_err_webview | This plugin needs WebView, which this version does not support | 此插件需要 WebView，当前版本不支持 |
| plugin_import_close | Close | 关闭 |
| plugin_delete_title | Delete 「%1$s」? | 删除「%1$s」？ |
| plugin_delete_body | Removes the plugin and its cache. Downloaded videos are not affected. | 将移除该插件及其缓存，已下载的视频不受影响。 |
| plugin_delete_confirm | Delete | 删除 |
| plugin_delete_source_fallback | Switched back to home source | 已切回首页源 |

错误文案从 P0-2 的上限常量取值，不要在文案里写死数字——用户看到的上限必须和代码里的实际上限一致。

落点：英文追加在 `core/ui/src/main/res/values/strings.xml` 的 `plugin_import_hint`（第 403 行）之后；zh-rCN 追加在 `core/ui/src/main/res/values-zh-rCN/strings.xml` 现有插件条目（第 9–13 行）之后。`%1$s`/`%1$d` 占位符两种语言必须一致，否则 `strings` 编译不过。

## 6. 与 spec 定稿（`docs/plugin-spec.md`）的对齐结果

原稿交出去的四项，spec 已给出答案，本稿按此实现：

1. **`capabilities`**：spec §3 的 **5 slug** 标签表（`browse` / `search` / `play` / `playHeaders` / `imageDecrypt`，无 `webview`），见第 3 节；确认页不显示原始 slug，未知 slug 原样 + 「未识别能力」，不阻断安装。capabilities 仅告知、不是权限闸门。
2. **声明的 host 集合**：spec §4 = `host(baseUrl)` ∪ `imageCipherHosts`（去重保序），不加 `hosts` 数组。② 块遍历这个集合，并在块尾补一行「其他域名仅允许 https」——spec §4 已明确这个集合是**允许明文 `http` 的主机集合**，不是域名白名单（任意主机的 `https` 不受限），不写这句用户会误以为插件只能连这几个域名。配合 endpoint `request.url` 的 host 必须等于 `host(baseUrl)` 与重定向逐跳校验，可能收到明文请求的主机不超出确认页所示。
3. **`requiresWebview`**：spec §2.1 从规范与 `PluginMeta` 删除；旧 manifest 写 `requiresWebview: true` 时按 `unsupported_feature` **直接拒绝导入**，确认页进入阻断态（见第 3 节），文案「此插件需要 WebView，当前版本不支持」；`false` 或缺省忽略。
4. **`minAppVersion`**：spec §2，按 `versionCode` 比较（当前 79），缺省 0 不限制；不满足时确认页进入阻断态（见第 3 节），只留「关闭」，文案带所需版本与当前版本「需要应用版本 ≥ %1$d，当前 %2$d」。
5. `imageCipherKey` / `imageCipherIv` **永不进确认页**，只展示它们作用的 host（spec §2、§4）。
6. **生效顺序**：先做 `requiresWebview: true` 的检查（`unsupported_feature`），再比 `minAppVersion`；两者都命中时展示 WebView 阻断（改不了设备能力，先讲最根本的原因）。

## 7. 验收（与 M1-1 / M1-3 联动）

- 手工：装一个 `baseUrl` 为 http 的包 → 确认页出现明文警告；装另一个同名包 → 出现覆盖提示；
- 手工：装一个声明了未知 capability 的包 → 该 capability 显示为未识别而不是消失，且仍可安装；
- 手工：装一个带旧字段 `requiresWebview: true` 的包 → 确认页进入阻断态，展示「此插件需要 WebView，当前版本不支持」，只留「关闭」，不展示「安装」；带 `requiresWebview: false` 或缺省的包正常进入可安装态；
- 手工：装一个 `minAppVersion: 90` 的包 → 阻断态文案为「需要应用版本 ≥ 90，当前 79」，只留「关闭」；
- 手工：装一个 `capabilities` 含 `browse`/`search`/`play`/`playHeaders`/`imageDecrypt` 的包 → ③ 块按标签表显示 5 条本地化文案；再加一个自定义 slug → 显示为「`xxx`（未识别能力）」且仍可安装；
- 手工：构造一个超上限 zip → 提示必须是"文件过多/包过大 + 上限"，不能是泛化的"导入失败"；
- 删除：点删除图标先出确认框，取消不删，确认后列表更新且 Snackbar 提示切回首页源；
- 单测（若 UI 层有测试脚手架）：`minAppVersion` 高于当前版本时不展示安装按钮；capabilities 映射表对每个枚举值都有文案。

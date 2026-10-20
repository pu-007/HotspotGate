# HotspotGate 设计规范 · 潮汐（Tide）

App（Jetpack Compose）和 Web 后台（React + Tailwind）共用这一份规范。
两端的 token 值必须逐一对应：改了一边，另一边跟着改。

---

## 1. 原则

1. **一眼看清状态**。打开就该知道三件事：热点开着没有、现在多快、谁在用。
   这三件事放在首屏的英雄卡里，其余信息往下排。
2. **安静，但不寡淡**。大面积留白和浅色卡片负责「安静」，
   一块深青色英雄卡和彩色设备图标负责「有记忆点」。全屏只允许一个深色大色块。
3. **数字是主角**。读数用大字号、等宽数字（tabular），单位小一号、颜色淡一档。
4. **动作就近**。操作挨着它影响的对象放：关热点在英雄卡上，改设备名在设备详情里，
   不要再出现「整页表单 + 底部一个保存按钮」。
5. **危险操作要拦一下，普通操作不要拦**。关热点、断数据、切数据卡要确认；
   开关类设置即点即生效。

---

## 2. 色彩

### 2.1 浅色

| Token | 值 | 用途 |
|---|---|---|
| `bg` | `#F2F5F7` | 页面底色 |
| `surface` | `#FFFFFF` | 卡片 |
| `sunken` | `#EBF0F3` | 凹陷区：分段控件轨道、输入框底、进度条轨道 |
| `hover` | `#F5F8FA` | 行悬停 / 按压底色 |
| `border` | `#E3E9EE` | 卡片描边 |
| `borderStrong` | `#D2DBE2` | 输入框描边、强调分隔 |
| `text` | `#0E1726` | 主文字 |
| `text2` | `#4A5868` | 次要文字 |
| `text3` | `#7A8796` | 说明、标签 |
| `text4` | `#A6B1BC` | 占位、禁用 |
| `brand` | `#0B3D4A` | 品牌深青：英雄卡底、主按钮、开关开启态 |
| `brandHover` | `#0F4B5B` | 主按钮按下 / 悬停 |
| `onBrand` | `#FFFFFF` | 品牌底上的主文字 |
| `onBrand2` | `#A8D9E0` | 品牌底上的次文字 |
| `glow` | `#5EEAD4` | 波形线、品牌底上的高亮 |
| `accent` | `#0E7490` | 链接、选中、进度条、速率读数 |
| `accentSoft` | `#E1F1F4` | 选中项背景、提示底 |
| `accentText` | `#0B5E73` | `accentSoft` 上的文字 |
| `success` / `successSoft` / `successText` | `#12A150` / `#E3F6EA` / `#0B7A3B` | 正常 |
| `warning` / `warningSoft` / `warningText` | `#D27A06` / `#FDF1DC` / `#8A4F04` | 警告 |
| `danger` / `dangerSoft` / `dangerText` | `#D93025` / `#FCE8E6` / `#A1231B` | 错误、破坏性 |
| `live` | `#34D399` | 「运行中」呼吸点 |
| `controlOn` | `#0B3D4A` | 开关打开时的轨道 |
| `thumb` | `#FFFFFF` | 分段控件选中块 |
| `navActive` | `#0B3D4A` | 导航选中项的图标与文字 |
| `scrim` | `rgb(14 23 38 / .32)` | 弹窗、抽屉下面的遮罩 |

### 2.2 深色（跟随系统，也可在设置里手动切）

| Token | 值 |
|---|---|
| `bg` | `#0A1116` |
| `surface` | `#111B21` |
| `sunken` | `#18242B` |
| `hover` | `#16222A` |
| `border` | `#1E2B33` |
| `borderStrong` | `#2B3B45` |
| `text` | `#E7EEF2` |
| `text2` | `#A9B7C1` |
| `text3` | `#7D8D98` |
| `text4` | `#55646E` |
| `brand` | `#0F4F5F` |
| `brandHover` | `#145C6E` |
| `onBrand` | `#FFFFFF` |
| `onBrand2` | `#9ED5DD` |
| `glow` | `#5EEAD4` |
| `accent` | `#2BB3C9` |
| `accentSoft` | `#0F2B33` |
| `accentText` | `#7FD3E0` |
| `success` / `successSoft` / `successText` | `#2BC46B` / `#0E2A1B` / `#6EE2A0` |
| `warning` / `warningSoft` / `warningText` | `#E8A23A` / `#2C2110` / `#F2C27A` |
| `danger` / `dangerSoft` / `dangerText` | `#F0645A` / `#301614` / `#F5A39C` |
| `live` | `#34D399` |
| `controlOn` | `#2BB3C9` |
| `thumb` | `#23323B` |
| `navActive` | `#7FD3E0` |
| `scrim` | `rgb(0 0 0 / .56)` |

深色下这三个派生色不能直接沿用浅色的取法：品牌深青 `#0F4F5F` 当开关开启色时跟关闭态的灰几乎一样暗，
当导航文字时对比度不够；分段控件如果用卡片色做选中块，反而比轨道还暗，看起来像凹进去了。

### 2.3 设备类型色

设备头像是圆角方块（App 40dp / Web 36px，圆角 12），浅底 + 同色系深色图标。

| 类型 | 浅色 bg / fg | 深色 bg / fg |
|---|---|---|
| MAC | `#DDF3F0` / `#0F766E` | `#0E2B29` / `#5FD4C4` |
| IPHONE、IPAD、APPLE_OTHER | `#E7EAFE` / `#4338CA` | `#1B1E3D` / `#A5B0FA` |
| ANDROID | `#E2F5E4` / `#15803D` | `#0F2A17` / `#6FD58E` |
| WINDOWS | `#DFF1FC` / `#0369A1` | `#0C2533` / `#6CC4F0` |
| LINUX | `#FCF0D7` / `#A16207` | `#2B2110` / `#EBC06A` |
| UNKNOWN | `#ECEFF3` / `#475569` | `#1A242B` / `#A0AEB9` |

离线设备：头像整体降到 50% 不透明度，名字用 `text2`。

---

## 3. 字体

- App：系统字体（Roboto + Noto Sans CJK）。所有数字开 `tnum`（等宽数字）。
- Web：`-apple-system, BlinkMacSystemFont, "SF Pro Text", "PingFang SC", "Hiragino Sans GB",
  "Microsoft YaHei", "Segoe UI", Roboto, sans-serif`；等宽 `ui-monospace, "SF Mono", Menlo, Consolas, monospace`。
  数字一律 `font-variant-numeric: tabular-nums`。

| 层级 | App (sp / 行高 / 字重) | Web (px / 行高 / 字重) | 用途 |
|---|---|---|---|
| display | 40 / 44 / 600，字距 -1 | 44 / 48 / 600，字距 -0.02em | 英雄卡网速 |
| h1 | 26 / 32 / 700 | 24 / 32 / 650 | 页面标题 |
| h2 | 20 / 26 / 600 | 18 / 26 / 600 | 弹窗标题、大卡片标题 |
| h3 | 16 / 22 / 600 | 15 / 22 / 600 | 卡片标题、列表主文字 |
| body | 15 / 22 / 400 | 14 / 22 / 400 | 正文 |
| callout | 14 / 20 / 400 | 13 / 20 / 400 | 次要正文 |
| caption | 12 / 16 / 400 | 12 / 16 / 400 | 标签、说明 |
| micro | 11 / 14 / 500 | 11 / 14 / 500 | 角标、坐标轴 |
| metric | 22 / 28 / 600 | 24 / 30 / 600 | 统计卡数值 |

单位跟数字放一起时：单位小两档、颜色降到 `text3`（品牌底上用 `onBrand2`）。

---

## 4. 形状、间距、阴影

| | App | Web |
|---|---|---|
| 英雄卡圆角 | 28dp | 24px |
| 卡片圆角 | 22dp | 18px |
| 内部块 / 设备头像 | 12dp | 12px |
| 按钮 / 输入框 | 14dp | 10px |
| 标签 / 胶囊 | 全圆 | 全圆 |
| 页面左右边距 | 16dp | 移动 16px / 桌面 32px |
| 卡片内边距 | 18dp | 20px |
| 卡片间距 | 12dp | 16px |

- 浅色卡片：1px `border` 描边 + 极轻投影 `0 1px 2px rgba(14,23,38,.04)`。
- 英雄卡：不描边，带品牌色投影 `0 18px 40px -18px rgba(11,61,74,.55)`；
  右上角叠一层 `glow` 色的径向光晕（不透明度 18%，半径约卡片宽度 70%），给深色块一点质感。
- 浮层（弹窗 / 菜单 / 抽屉）：`0 24px 60px -12px rgba(14,23,38,.25)`。
- 深色主题下投影几乎看不见，靠描边区分层次。

---

## 5. 动效

| Token | 值 |
|---|---|
| fast | 120ms |
| base | 220ms |
| slow | 360ms |
| standard | `cubic-bezier(0.2, 0, 0, 1)` |
| emphasized | `cubic-bezier(0.16, 1, 0.3, 1)` |
| exit | `cubic-bezier(0.4, 0, 1, 1)` |

- 可按压元素：按下缩到 0.97，松手回弹（App 用 spring，dampingRatio 0.7）。
- 卡片首屏进入：淡入 + 上移 8，依次错开 40ms，最多错开 6 个。
- 数值：网速、流量这类读数一律**逐位滚动**（里程表）：每一位是一个裁剪格子，
  字符变化时新字从下方滑入、旧字向上滑出（数值变小时方向相反），行程六成字高、配合淡入淡出，
  弹簧（阻尼 0.86）或 `emphasized` 约 360ms。只有变了的那一位动；小数点、单位不参与滚动，
  单位换档（KB/s ↔ MB/s）单独淡入淡出。数字一律等宽（tabular），位宽不变。
  实现上每一位只用绘制层的位移和透明度，别给每一位包一个重量级的过渡容器——
  首页同时有几十位数字，每次刷新一起启动过渡会把主线程卡住。
- 运行中状态点：外圈呼吸扩散（2s 循环）。
- 实时波形：**位置完全由时间决定**，不要用「新数据到来 → 重置平移动画」——数据更新和动画重置不在同一帧，
  会先跳一格再弹回，每次刷新抖一下。公式：`x = 宽度 − (现在 − 延迟 − 采样时刻) × 宽度 / 窗口`，
  窗口 120 秒，延迟取一到两个采样间隔（新点在画面外滑进来）。最后一个点之后补一个同高的点延到右边缘，
  数据迟到时线平着走而不是在半空断掉。Web 端跑在另一台设备上，「现在」要换算成手机时钟
  （用 `traffic.capturedAt` 估出两端时钟差）。
  纵轴按 `1、1.5、2、3、4、5、6、8 × 10ⁿ` 分档，只算可见窗口内的峰值，跨档时才用约 900ms 过渡到新刻度。
- 分段控件 / 底部导航：选中块在选项间滑动，不是瞬间跳。
- 按网速排的设备列表用**粘滞排序**：记住上一次的顺序，下面那台比上面那台快出 1.5 倍、再多 2 KB/s 才往上挪；
  新连上的排在后面再参与比较。直接按实时网速排的话，几台空闲设备会因为几百 B/s 的抖动每两秒互换一次。
  首页头像、首页列表、设备页共用同一份顺序（App 在根界面算一次，Web 是 `useStickyOrder`）。
  真换位时（App）行从旧位置滑到新位置，弹簧约 320ms；往上超车的那行压在上层滑过去，
  行要垫卡片底色，否则交错时两行字会叠在一起。
- 尊重「减弱动态效果」：关掉位移与缩放，只保留透明度。

---

## 6. 组件

| 组件 | 规格要点 |
|---|---|
| HeroCard | `brand` 底，28/24 圆角。从上到下：状态行（呼吸点 + 运行中 · 频段 · 运行时长）→ SSID → 大号下行网速 + 上行 → 实时波形（高 64）→ 底部胶囊行（后台地址、在线设备数）。右上角「⋯」菜单：重启热点、关闭热点。热点关闭时整块换成「热点已关闭」+ 主按钮「开启热点」 |
| StatTile | `surface` 卡片；caption 标签 → metric 数值 → caption 说明，可选底部 4px 进度条或迷你波形 |
| DeviceRow | 头像（类型色）+ 名字（h3）+ 副标题（caption：在线时长 / IP）+ 右侧实时速率（`accent`，空闲时 `text3` 显示「空闲」）+ chevron |
| SegmentedControl | `sunken` 轨道，选中块 `surface` + 轻投影，滑动切换 |
| Switch | 轨道 52×32（App）/ 40×24（Web），开 `brand`、关 `borderStrong`，滑块白色带投影 |
| Button | primary（`brand` 底）/ secondary（`surface` 底 + `borderStrong` 描边）/ tonal（`accentSoft` 底 `accentText` 字）/ ghost / danger（`danger` 底）。高度 App 52·44·36，Web 40·36·30 |
| ListGroup / ListRow | 设置页用。圆角分组卡，行高 60（App）/ 52（Web），左侧 32 彩色图标块（圆角 9，白色图标），标题 + 副标题，右侧值 / chevron / 开关，行间 1px 分隔线从文字起始处开始 |
| Banner | 圆角 16，soft 底 + 同色系图标与文字，可带一个行内按钮 |
| EmptyState | 56 圆形图标底（`sunken`）+ h3 标题 + callout 说明 + 可选按钮，居中 |
| BottomSheet（App）/ Sheet（Web 右侧抽屉，移动端改底部） | 设备详情与编辑都在这里，不跳新页面 |
| Dialog | 只用于确认。标题 + 一句话后果 + 两个按钮（取消 / 动作），破坏性动作用 danger |
| Toast | 底部浮起胶囊，`text` 底反色字（深色主题反过来），2.6s 自动消失 |
| AreaChart | 平滑曲线（monotone），线宽 2，下方 `accent` 渐变填充（顶部 22% → 底部 0），上下行双序列时上行用 `text4` 虚线 |
| RingProgress | SIM 用量环，线宽 10，轨道 `sunken`，进度 `accent`；≥80% `warning`，超限 `danger` |
| SignalBars | 4 格，高度递增，已亮 `text`，未亮 `border` |

图标统一用 Lucide，线宽 1.75。

---

## 7. App 信息结构

底部导航 4 项：**概览 · 设备 · SIM · 设置**。导航栏白底（深色时 `surface`），选中项图标 + 文字变 `brand`，上方有滑动的小指示条。

### 概览
1. 顶栏：左侧问候语（早上好 / 下午好 / 晚上好）+ 「HotspotGate」；右侧圆形按钮，点开**扫码页**
2. 告警横幅（没 root、热点出错、Web 服务起不来、gate.lan 未就绪）
3. HeroCard
4. 两格 StatTile：「今日流量」（热点转发量）·「数据卡本月用量」（带进度条，点进 SIM 页）
5. 流量趋势卡：AreaChart + 分段控件（1 小时 / 24 小时 / 7 天）
6. 在线设备卡：按网速粘滞排序（见第 5 节）的前 4 台，标题右侧「全部」跳设备页

### 扫码页（全屏）
`brand` 底，屏幕亮度临时调到最高。顶部分段控件切换「连 Wi-Fi」/「打开后台」：
- 连 Wi-Fi：白色圆角卡片里的大二维码 + SSID + 密码（可显隐、可复制）+「分享二维码」
- 打开后台：后台地址二维码（优先 `http://gate.lan:8080`）+ 地址文本 + 复制

### 设备
- 标题 + 分段控件：在线 / 全部（全部 = 历史上连过的设备，含离线，按最后在线时间排序）
- 设备按网速粘滞排序；分设备流量不可用时顶部一条 Banner 解释原因
- 点设备弹 BottomSheet：大头像 + 名字（可直接改）→ 实时速率与本次 / 累计流量 → 最近 24 小时用量小图 → IP、MAC、识别依据 → 标签、分组编辑

### SIM
每张卡一张大卡片：运营商 + 制式标签 + 「数据卡」标签 → 信号格 + dBm → RingProgress（已用 / 上限，中间显示百分比）+ 周期起止 → 操作区：
分段控件「5G 优先 / 仅 4G」、开关「移动数据」、按钮「设为数据卡」「流量上限」「校准用量」。告警（超限、制式残缺、5G 弱）放在卡片顶部。

### 设置
iOS 式分组列表，开关即时生效，编辑类进二级页或底部弹窗：
- **热点**：网络名称、密码、加密方式、频段 → 「热点设置」二级页，保存时若热点在运行则询问是否立即重启
- **后台访问**：后台地址（可复制）、固定域名（开关 + 域名）、Web 端口、登录保护（开关 + 账号密码）
- **运行**：开机自启、自动开启热点、掉线自动恢复
- **统计**：刷新间隔、精确分设备流量
- **外观**：跟随系统 / 浅色 / 深色
- **关于**：版本、root 状态、AP 网卡、网关 IP

---

## 8. Web 后台信息结构

- **≥1024px**：左侧固定侧边栏 248px（Logo、导航、底部热点状态小卡 + 退出登录），右侧内容区最大宽 1180px
- **<1024px**：顶栏（Logo + 状态胶囊）+ 底部 Tab 栏，单栏内容

页面（URL hash 路由：`#/`、`#/devices`、`#/traffic`、`#/sim`、`#/settings`）：
1. **概览**：HeroCard（桌面端横向铺开：左边网速和波形，右边 Wi-Fi 二维码）→ 四格 StatTile（今日流量、在线设备、运行时长、数据卡用量）→ 两栏：流量趋势（24 小时）| 在线设备
2. **设备**：搜索框 + 在线 / 全部 筛选；桌面端表格（设备、IP、实时速率、本次流量、累计流量、在线时长），移动端卡片列表；点行打开右侧 Sheet 详情编辑
3. **流量**：大图表（1 小时 / 6 小时 / 24 小时 / 7 天 / 30 天，可切换下行 / 上行 / 合计）+ 设备用量排行（横向条形）
4. **SIM**：卡片网格，内容同 App
5. **设置**：热点（改 SSID、密码、频段、加密，保存需确认重启）、后台访问（地址、固定域名开关与域名）、运行与统计（开关即时生效）、关于。登录凭据只能在手机 App 里改，这里只显示状态并说明原因

---

## 9. 文案

- 中文，口语，直接说结果：「已保存」而不是「保存成功！」，不用感叹号
- 按钮动词开头、两到四个字：「开启热点」「复制地址」「设为数据卡」
- 错误先说发生了什么，再说怎么办：「端口 8080 被占用，去设置里换一个」
- 空状态是邀请不是道歉：「还没有设备连接」+「让对方扫码就能加入」
- 数字和单位之间空一格：`2.4 MB/s`、`3 台`

---

## 10. 接口契约（`/api/state` 与 SSE 帧同构）

```jsonc
{
  "hotspot": {
    "enabled": true, "busy": false,
    "ssid": "HotspotGate",
    "security": "WPA2", "securityValue": "WPA2",       // 显示名 / 枚举名
    "band": "5 GHz", "bandValue": "5",                 // 显示名（短）/ 2 | 5 | any
    "gatewayIp": "10.222.39.193", "interface": "wlan2",
    "webUrl": "http://10.222.39.193:8080",             // IP 入口
    "domainUrl": "http://gate.lan:8080",               // 固定域名入口；未开启或未就绪为 null
    "clientCount": 2, "rootAvailable": true,
    "uptimeMs": 7384000,                               // 服务连续运行时长
    "error": null
  },
  "access": {
    "domain": "gate.lan", "domainEnabled": true,
    "domainActive": true, "domainError": null,
    "port": 8080, "authEnabled": false
  },
  "traffic": {
    "totalRx": 0, "totalTx": 0,                        // 本次热点会话累计（客户端视角）
    "rxRate": 0, "txRate": 0,                          // 字节/秒，已平滑
    "todayRx": 0, "todayTx": 0,                        // 今日 0 点起热点转发量
    "perClientAvailable": true, "capturedAt": 0
  },
  "rates": [{ "t": 1760400000000, "rx": 2516582, "tx": 190464 }],  // 最近约 3 分钟，升序，供实时波形
  "clients": [{
    "id": "aa:bb:..", "name": "MacBook Air", "ip": "10.222.39.135", "mac": "aa:bb:..",
    "connectedMillis": 0, "firstSeenAt": 0, "lastSeenAt": 0,
    "rxBytes": 0, "txBytes": 0, "rxRate": 0, "txRate": 0,
    "lifetimeRxBytes": 0, "lifetimeTxBytes": 0,
    "trafficAvailable": true, "online": true,
    "kind": "MAC", "kindLabel": "Mac", "kindEvidence": "mDNS model", "model": "MacBookAir10,1",
    "group": null, "tags": []
  }],
  "sims": [{ /* 字段同旧版 SimInfo */ }],
  "settings": {
    "autoStartOnBoot": true, "autoEnableHotspot": true, "keepHotspotAlive": true,
    "preciseClientTraffic": false, "refreshIntervalMs": 2000
  },
  "server": { "port": 8080, "refreshIntervalMs": 2000, "version": "2.0.0" }
}
```

旧版的全局 `quota` 字段与 `/api/quota/*` 已删除：流量上限统一按 SIM 卡设置。

### 端点

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/state` | 完整状态 |
| GET | `/api/stream` | SSE，每帧一份完整状态 |
| GET | `/api/qr.png` | Wi-Fi 二维码 |
| GET | `/api/devices` | `{ devices: [...] }` 全部设备档案（含离线），按最后在线时间倒序。字段：`mac, name, kind, kindLabel, model, group, tags, lastIp, firstSeenAt, lastSeenAt, online, lifetimeRxBytes, lifetimeTxBytes` |
| POST | `/api/devices/<mac>/rename` · `/tags` · `/group` | 同旧版 |
| POST | `/api/devices/<mac>/forget` | 删除离线设备的档案；在线设备返回 400 |
| GET | `/api/traffic/history?range=1h\|6h\|24h\|7d\|30d&mac=` | `{ bucketMs, points: [{t, rx, tx}] }`，空桶已补零 |
| GET | `/api/traffic/usage?range=` | `{ devices: [{mac, name, kind, rx, tx, total}] }` |
| POST | `/api/hotspot/enable` · `disable?confirm=yes` · `restart?confirm=yes` · `config?confirm=yes` | 同旧版 |
| POST | `/api/settings` | 部分更新 `settings` 里的字段，即时生效 |
| POST | `/api/access/domain` | `{ enabled?, domain? }`，域名不合法返回 400 |
| POST | `/api/sim/<subId>/...` | 同旧版 |
| GET/POST | `/api/auth/session` · `login` · `logout` | 同旧版 |

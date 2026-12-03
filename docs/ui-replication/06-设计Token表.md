# 06 · 设计 Token 表（初稿）

> 单一真源。所有界面只准引用 Token，不准写 `Color(0xFF…)` / `16.dp` / `300`（Token 定义处除外）。
> 原版颜色有两类：**主题色**（用户可换，运行时注入 CSS 变量）与**固定语义色**（设置窗口表面、状态色）。两类都必须原样保留语义。

---

## 1. 主题色（用户可换）

内置两套，取自 `src/services/baseThemes.ts`：

| Token | 午夜墨染（dark） | 日光素白（light） | 原版变量 | 用途 |
|---|---|---|---|---|
| `color/bg` | `#09090B` (zinc-950) | `#F5F5F4` (stone-100) | `--bg-color` | 页面底 |
| `color/primary` | `#F4F4F5` (zinc-100) | `#1C1917` (stone-900) | `--text-primary` | 主文字、图标 |
| `color/accent` | `#F4F4F5` (zinc-100) | `#EA580C` (orange-600) | accentColor | 强调、进度、选中 |
| `color/secondary` | `#71717A` (zinc-500) | `#44403C` (stone-700) | secondaryColor | 次文字 |
| `color/on-accent` | `#17171A` 或 `#FFFFFF`（按对比度取） | 同左 | `--st-on-accent` | 强调色上的文字 |

> 现有 Android `FoliaTheme.kt` 已正确采用这两套值（0xFF09090B / 0xFF7FA6FF 除外——注意：**现有代码的 accent 是 `#7FA6FF` 蓝，而原版午夜墨染的 accent 是 `#F4F4F5` 白**）。这是必须修的偏差。

## 2. 语义色（设置窗口固定表面）

`settings/kit/kitTheme.ts:26-46`，浅/深两套：

| Token | 浅色 | 深色 | 用途 |
|---|---|---|---|
| `surface/window` | `#F3F3F4` | `#1A1A1D` | 设置窗底 |
| `surface/side` | `#E9E9EB` | `#141416` | 左侧栏 |
| `surface/card` | `#FFFFFF` | `#232327` | 行卡片 |
| `surface/menu` | `#FFFFFF` | `#2B2B30` | 菜单/下拉 |
| `surface/raise` | `#FFFFFF` | `#45454C` | 抬升层 |
| `surface/knob` | `#FFFFFF` | `#ECECEE` | 开关拇指 |
| `surface/preview` | `#ECECEF` | `#151517` | 预览底 |
| `state/ok` | `#1E9A5C` | `#56C98D` | 成功 |
| `state/warn` | `#B97A10` | `#E3A949` | 警告 |
| `state/error` | `#D04444` | `#EF6F6F` | 错误 |
| `text/t1` | primary 100% | 同 | 一级文字 |
| `text/t2` | primary 62% | 同 | 二级文字 |
| `text/t3` | primary 42% | 同 | 三级文字 |
| `line/1` | primary 8% | 同 | 细分隔线 |
| `line/2` | primary 16% | 同 | 强分隔线 |
| `fill/1` | primary 7% | 同 | 行底色/hover |
| `fill/2` | primary 12% | 同 | 次级填充 |
| `track` | primary 17% | 同 | 滑轨底 |

> 百分比是 `color-mix(in srgb, var(--text-primary) X%, transparent)`，不是固定灰。Compose 用 `primary.copy(alpha = X)` 等价。**不要把 62% 写成某个灰色常量**，否则换主题就错。

## 3. 字体

| Token | 值 | 出处 |
|---|---|---|
| `font/sans` | `ui-sans-serif, system-ui, "Noto Sans CJK SC", "Source Han Sans SC", "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", …` | `index.css:18-21` |
| `font/serif` | `ui-serif, Georgia, Cambria, "Times New Roman", "Noto Serif CJK SC", …` | `:20-21` |
| `font/weight-normal` | 400 | Tailwind 默认 |
| `font/weight-medium` | 500 | `font-medium` |
| `font/weight-semibold` | 600 | `font-semibold` |
| `font/weight-bold` | 700 | `font-bold` |

**安卓映射**：`FontFamily.SansSerif` / `FontFamily.Serif`；中文回退由系统负责。不引入第三方字体文件（原版也没有内置字体，见 `fontStacks.ts`）。

## 4. 字号 / 行高（已取证的部分）

| Token | 字号 | 行高 | 用途 | 出处 |
|---|---|---|---|---|
| `type/row` | 13px | 20px | 设置行主文字 | `kit/Row.tsx:109` |
| `type/row-sm` | 14px | 20px | 设置行强调 | `:115` |
| `type/hint` | 12px | 18px | 行说明 | `:139` |
| `type/note` | 12px | 19px | 行注释 | `:154` |
| `type/tag` | 11px | 18px | 行标签 | `:118` |
| `type/summary` | 13px | 36px | 页头摘要 | `PageHeader.tsx:50` |
| `type/queue-title` | 13px | 19px | 队列标题 | `QueueTab.tsx:95` |
| `type/queue-sub` | 12px | 17px | 队列副标题 | `:104` |
| `type/tab` | 12px / 14px(md) | — | 首页一级页签 | `Grid3DHomeTabs.tsx:57` |
| `type/panel-tab` | 13px | — | 面板页签 | `TabDock.tsx:52` |

> 未取证的页面文案字号（首页标题、播放页大标题等）在阶段三逐组件补，不估算。

## 5. 间距 / 尺寸

| Token | 值 | 用途 | 出处 |
|---|---|---|---|
| `space/1` | 4px | 基础 | Tailwind scale |
| `space/2` | 8px | 控件内 | 同上 |
| `space/3` | 12px | 行内 | 同上 |
| `space/4` | 16px | 卡片内 | 同上 |
| `space/6` | 24px | 区块 | 同上 |
| `space/8` | 32px | 页面 | 同上 |
| `size/toggle-w` | 40px | 开关宽 | `kit/Toggle.tsx:25` |
| `size/toggle-h` | 24px | 开关高 | 同上 |
| `size/icon-btn` | 32px | 页头图标钮 | `PageHeader.tsx:43` |
| `size/play-btn` | 48px | 播放键 | `FloatingPlayerControls.tsx:1076` |
| `size/queue-row` | 40px | 队列行（浮岛） | `queueDragGeometry.ts:9` |
| `size/settings-win-w` | 960px | 设置窗（≥md） | `SettingsModal.tsx:1208` |
| `size/settings-side-w` | 212px | 左侧栏 | 同上 |
| `size/settings-win-h` | 90vh / 86vh(md) | 设置窗高 | 同上 |

## 6. 圆角

| Token | 值 | 用途 | 出处 |
|---|---|---|---|
| `radius/sm` | 6px | 标签 | `rounded`（4px）与 `rounded-md`(6) 混用，待统一到 6 |
| `radius/md` | 8px | 图标钮 | `PageHeader.tsx:43` |
| `radius/lg` | 10px | 行/输入 | `Row`/`TextField` |
| `radius/xl` | 12px | 卡片/设置窗 | `Group.tsx:11`、`SettingsModal` `rounded-2xl`(16) |
| `radius/pill` | 999px | 胶囊/页签 | `rounded-full` |
| `radius/capsule` | 28px（高 56 时） | 迷你胶囊 | 现有 Android；原版为 `rounded-full` |

> 原版 `rounded-2xl` = 16px。上表 `radius/xl` 的 12px 与 16px 需按使用处区分：**设置窗 16px、卡片 12px**。

## 7. 阴影 / 模糊 / 描边

| Token | 值 | 用途 | 出处 |
|---|---|---|---|
| `shadow/window` | `0 36px 90px rgba(0,0,0,.5), 0 0 0 1px var(--st-line2)` | 设置窗 | `SettingsModal.tsx:1209` |
| `shadow/capsule` | Tailwind `shadow-2xl` | 播放胶囊 | `FloatingPlayerControls.tsx:829` |
| `shadow/titlebar-btn` | `0 8px 24px rgba(0,0,0,.28)` | 标题栏圆钮 | `AppShell.tsx:250` |
| `effect/glass` | `backdrop-blur-md`（12px）/ `backdrop-blur-xl`（24px） | 顶栏 / 胶囊 | `Grid3DHomeTabs.tsx:39`、胶囊 |
| `effect/glow` | 由视觉层决定 | 本轮暂缓 | — |

**安卓**：`Modifier.shadow(elevation, shape, ambientColor, spotColor)`；模糊用 `Modifier.blur(radius)`（API 31+；低版本降级为半透明纯色，需在 08 号文档写明降级策略）。

## 8. 图标

| 项 | 值 | 出处 |
|---|---|---|
| 图标库 | lucide-react（线性，stroke 2） | `package.json` 依赖、各组件 import |
| 常用尺寸 | 14 / 15 / 16 / 18 / 20 / 24 | `Grid3DHomeTabs` 14、`QueueTab` 15、`TabDock` 16、胶囊 20 |
| 安卓映射 | `material-icons-extended` 已有依赖，但**形状不同**；需按 lucide 路径自绘 vector 资源（`ImageVector` 静态资源，不是 Canvas 运行时绘制） | — |

> 图标是「资源」，用 `painterResource`/`ImageVector` 静态定义，不属于红线 A3 的 `Canvas` 手绘控件。

## 9. 动效 Token

见 05 号文档；此处只给命名：

```
motion/fast      120ms
motion/move      220ms
motion/unfold    300ms
motion/show      480ms
motion/ease/out      cubic-bezier(.22,1,.36,1)
motion/ease/standard cubic-bezier(.4,0,.2,1)
motion/ease/inOut    cubic-bezier(.65,0,.35,1)
```

## 10. 响应式断点

| 断点 | 原版行为 | 安卓 |
|---|---|---|
| `<640px` | 单列；首页页签 `scale-90`；设置切紧凑导航 | 手机竖屏 |
| `<900px` | bravais 缝默认收成书脊 | 小屏/分屏 |
| `<1100px` | 墙面缩放 0.64 | 大屏手机/折叠 |
| `≥1100px` | 缩放 0.76，设置双栏 | 平板/横屏 |

**安卓断点**（WindowSizeClass 等价物，不引入新依赖，用 `BoxWithConstraints` 的宽度阈值）：

| 名称 | 宽度 |
|---|---|
| compact | < 600dp |
| medium | 600–840dp |
| expanded | ≥ 840dp |

> 原版断点是 CSS px，安卓是 dp；按 08 号的换算（1 CSS px ≈ 1 dp，视口宽度除以 density）处理，并在真机校准一次。

---

## 11. 验收方式

1. 全量 grep：`app/src/main/kotlin` 下除 `ui/token/` 外不得出现 `Color(0xFF`、`.dp`、`.sp` 字面量；
2. 主题切换截图对比：同一界面在午夜/日光下的 18 个关键颜色点取样，与原版取色一致；
3. 色值表由 Token 文件单一导出，UI 组件只读 `FoliaTheme.colors.*`。

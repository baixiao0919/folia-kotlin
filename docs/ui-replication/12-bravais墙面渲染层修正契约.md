# 12 · bravais 墙面渲染层修正契约（对 11 号 §4 / §13.5 的勘误）

> 版本：v1.0（2026-12-04）
> 性质：**勘误 + 重写**。11 号把 bravais 墙面当成了「背景墙 + 前景卡片」两层叠加，落地时还画成了「砖块纹理墙 + 瀑布流卡片墙」。源码确认：**这是错的**。
> 依据（本轮通读，sonnet 侧）：
> - `library/suites/bravais/BravaisStage.tsx`（stage 根节点与层栈）
> - `library/suites/bravais/BravaisWall.tsx`（墙 = 底板 + 磁贴）
> - `library/suites/bravais/BravaisTile.tsx`（磁贴 = 卡片）
> - `library/suites/bravais/BravaisBlockPlates.tsx`（块底板）
> - `library/suites/bravais/bravaisLook.ts`（透光纯规则）
> - `library/suites/bravais/bravaisWallShape.ts` + `bravaisConstants.ts`（slot 网格几何）
> - `library/suites/bravais/bravaisFrame.ts`（世界层 transform）
> - `library/suites/bravais/bravais.css` + `components/wall/wall.css`（层与墙面 CSS）
> - `library/core/suite/suite.contract.ts`（`reportPlayerOcclusion` / `reportPlayerBackdrop` 协议）
> - `stores/useLibraryPlayerOcclusionStore.ts`、`hooks/useLibraryOcclusionSettled.ts`（宿主播放页遮挡）

---

## 0. 修正的一句话

> **墙（底板/墙面）和卡片（磁贴）在同一个「世界层」里，共享同一套 transform（缩放 / 平移 / 倾斜），不是「背景墙层 + 前景卡片层」两层叠加。**
>
> 卡片看起来「浮」在墙上、有层次感，是因为墙是**透光**的——墙的 z 轴下面还垫着一层**播放页背景（visualizer）**，从窗洞 / 透明磁贴里透出来。那不是卡片叠在墙上，是**更深的播放页背景透了出来**。

一句话区分两种错法：

| 错误理解（11 号落地） | 正确结构（源码） |
|---|---|
| 背景墙（砖块纹理）一层，卡片墙（瀑布流）叠在上面 | 墙 = 纯色底 + slot 网格；卡片 = 填在 slot 里的磁贴，**同一世界层** |
| 卡片浮在墙上方，靠阴影制造层次 | 卡片与墙同平面；层次感来自**墙后透出的播放页背景** |
| 墙是砖块 + 圆角 + 砖缝 | 墙是 slot 网格（128 格 + 8 缝），空槽位是发丝线空画框 |

---

## 1. 正确层级结构（从源码的 DOM 还原）

`BravaisStage.tsx` 返回的结构（缩写）：

```
宿主播放页（player / visualizer）                    ← z 轴最底，bravais 墙之下
└─ <section class="lattice-root bravais-root">        ← stage 根节点（实色档在这画墙面底）
   ├─ .bravais-handoff-veil                            ← 仅交接关窗时（可选）
   ├─ .lattice-field.bravais-field                     ← 世界场（相机作用域，overflow: clip）
   │   ├─ .lattice-world[data-bravais-half=left]       ← 世界层左半
   │   │   ├─ BravaisBlockPlates                       ← 透光档的块底板（磁贴之下）
   │   │   └─ BravaisTile × N                          ← 磁贴 = 卡片
   │   ├─ .lattice-world[data-bravais-half=right]      ← 世界层右半（同上）
   │   └─ BravaisWallHint                              ← 空墙说明（两半墙之上、缝之下）
   ├─ BravaisSeam                                      ← 缝 / 信息条（z-index 5）
   └─ BravaisStageChrome                               ← 左上返回 / 右下工具
```

**关键证据（源码原话）：**

- `BravaisWall.tsx`：两个 `<div class="lattice-world">` 里，先 `<BravaisBlockPlates>` 再 `{left}`/`{right}`（磁贴）。**底板与磁贴在同一个 world 层。**
- `BravaisWall.tsx` 注释：「透光档（B12b）：每一半先画各自块的实色底板（BravaisBlockPlates，在磁贴之下），底板随世界层一起平移。」
- `BravaisBlockPlates.tsx` 注释：「放在世界层里、磁贴之下……随相机平移」。
- `bravais.css`（块底板）：「每个已挂载的块一张内联 SVG，在世界层里、磁贴之下，随相机平移」。

**结论：墙（底板）和卡片（磁贴）之间没有「层」的隔断——它们在同一个 `.lattice-world` 里，共享 transform。**

---

## 2. 墙的本质：slot 网格，不是砖块

- `bravaisConstants.ts`：`BRAVAIS_METRICS = { cellSize: 128, gap: 8 }`——与 Lattice 同一套格子。
- `bravaisWallShape.ts`：墙由「块（block = 12 slot）」组成，块与块隔一道 GAP（8dp）。12×8 块场。
- **实色档的「墙面」= 根节点背景**：`wall.css` 的 `.lattice-root` 是 `radial-gradient`（accent 14% / secondary 20% 两团光晕）+ `--bg-color`，不是任何纹理。
- **空槽位 = 发丝线空画框**：`bravais.css` 的 `.lattice-poster.bravais-tile-face.is-wall { box-shadow: inset 0 0 0 1px ...7% }`。

> 所以「墙」在视觉上是：**纯色底 + 两团主题光晕 + 空槽位的发丝线框 + 有内容槽位的封面卡**。**没有砖块、砖缝、圆角砖**——11 号落地的「168×118dp 错缝砖块 + 8dp 圆角」是错误发明，全部作废。

---

## 3. 卡片 = 磁贴 = 墙上的 slot（四种面）

`bravaisLook.ts` 定义磁贴的面（`BravaisTileKind`）：

| 面 | 含义 | 透光档表现 |
|---|---|---|
| `content` | 显示一项（封面 + 标题 + 徽标） | 全透明档不画封面，只留标题 |
| `wall` | 实色空画框（墙面） | 发丝线框 |
| `window` | 窗（结构位 / 空槽位） | 挖洞露出下面的 visualizer |
| `heading` | 探索形状的 section 标题 | 只有字，不可点 |

`BravaisTile.tsx` 的磁贴结构：**外框**（`.bravais-tile`，`translate3d(x,y,0)` 定位尺寸，不转）+ **内容层**（`.lattice-poster`，海报本身，翻牌时绕 Y 轴转）。翻牌是内容层上 WAAPI 动画，React 只在转到 90° 换内容时渲染一次。

> 卡片不是「叠在墙上的独立卡」，它就是墙这个 slot 网格里的一个槽位（slot）。卡片与空画框、窗是**同一个槽位系统里的不同状态**。

---

## 4. 播放页背景层 + 透光协议（「叠加感」的真正来源）

### 4.1 三层透光档位

| 档位 | 墙面怎么画 | 播放页 |
|---|---|---|
| `solid` 实色 | 根节点画墙面（光晕 + 底色） | 完全盖住，宿主可卸载 visualizer |
| `partial` 部分透明 | 根节点 `background: transparent`，墙面由世界层里的块底板铺，窗位挖洞 | 从窗洞透出 |
| `clear` 全透明 | 同上；内容磁贴不画封面只留标题（也是窗） | 从窗 + 透明磁贴透出 |

### 4.2 透光纯规则（`bravaisLook.ts`）

```kotlin
fun occludesPlayerFor(look: LibraryWallLook, seamClear: Boolean): Boolean =
    look == LibraryWallLook.SOLID && !seamClear          // 实色 + 缝不透明 → 完全盖住

fun opensBackdropFor(look: LibraryWallLook, seamClear: Boolean): Boolean =
    look != LibraryWallLook.SOLID || seamClear           // 透光档 / 透明缝 → 透出播放页
```

### 4.3 宿主协议（墙与播放页的耦合方式，经回调，不是 DOM 叠层）

- stage 通过 `suite.contract.ts` 的 `reportPlayerOcclusion(occludes)` / `reportPlayerBackdrop({lyrics, blur})` 报给宿主。
- 宿主 `useLibraryPlayerOcclusionStore.ts` 只认「当前挂载的 stage」的报告；App 读 `selectLibraryOccludesPlayer` 决定**要不要卸载墙下的 visualizer**。
- `useLibraryOcclusionSettled.ts`：实色盖住后**延迟 300ms 稳定**才卸载（等首页 0.25s 淡入结束），一变回透光**立即重挂**。
- `reportPlayerBackdrop` 报的是「墙后画面怎么画」：歌词文字、模糊（对应 Wall Look 的 `backdropLyrics` / `backdropBlur`）。

> **这是「播放页背景」与 bravais 墙之间唯一的耦合方式**：不是把播放页的封面塞进墙里当背景图，而是「墙透光 → 宿主保留墙下的 visualizer → 从窗洞露出」。墙不透明时宿主直接把 visualizer 卸载，省渲染。

---

## 5. 世界层 transform（每帧直写，不经过 React）

`bravaisFrame.ts` 的 `computeBravaisFrame` 算出每帧要写进 DOM 的几何：

- 两个世界层各一份 `{ x, y, scale }`（`left` / `right`），按缝锚点把墙切成左右（横缝时切成上下）。
- `withTilt`：世界层 transform 前面加 `translate(pivot) rotate(deg) translate(-pivot)`，绕缝右缘、视口半高转。倾斜角：home 0° / collection −4° / poster −10°。
- **墙、底板、磁贴一起随这个 transform 平移 / 缩放 / 倾斜**——因为它们在同一个 world 层。

> 高频东西（相机平移、缝开合、翻牌）都不经过 React：帧状态 + 直接写 DOM。Kotlin 复刻时，这一层应对应 Compose 的 `graphicsLayer` / `Modifier.graphicsLayer`（同一坐标系变换），而不是「背景 Box + 独立滚动列表」。

---

## 6. 11 号落地代码的错误清单（全部作废，重做）

| 文件 | 11 号落地做法 | 错误点 | 正确做法 |
|---|---|---|---|
| `ui/feature/bravais/BravaisWallBackdrop.kt` | 砖块 + 缝 + 窗洞的独立背景层 | 墙是 slot 网格 + 纯色底，无砖块 | 删除；墙面 = 根节点纯色底（光晕） |
| `ui/feature/bravais/BravaisHomeSurface.kt` | 氛围层（封面模糊）+ 墙面背景 + 瀑布墙三层 | 「背景墙 + 前景卡片」两层叠加 | 一个世界层：slot 磁贴 + 透光底板 |
| `ui/kit/FoliaMasonryWall.kt` | 瀑布流卡片墙 | bravais 卡片是墙上的 slot，不是瀑布流 | 换成 slot 网格布局 + 磁贴 |
| `ui/screen/home/BravaisHomeScreen.kt` | 墙背景 + 竖栏 + 瀑布墙组装 | 同上，层结构错 | 按 §1 层级重写 |

**废弃判定**：这四处的核心错在「分层」，不是「调参」。改参数救不回来，必须按本契约重写渲染结构。

---

## 7. Kotlin 契约修正（正确模型，替换 11 号 §9 的 bravais 部分）

```kotlin
// ===== 世界层：墙 + 卡片同一层（共享 transform），不是两层叠加 =====

/** slot 网格度量（bravaisConstants.BRAVAIS_METRICS）。 */
object BravaisMetrics {
    const val CELL = 128f        // 格宽 / 高（dp）
    const val GAP = 8f           // 缝隙（dp）
    const val BLOCK_SLOTS = 12   // 一块 = 12 个 slot（12×8 块场）
}

/** 磁贴的面（bravaisLook.BravaisTileKind）。卡片只是其中一种面。 */
enum class BravaisTileKind { CONTENT, WALL, WINDOW, HEADING }

/** 墙上的一个槽位：卡片就画在这里，不是独立浮层。 */
data class BravaisSlot(
    val key: String,                 // 块 + 槽位键，翻牌 / 键盘走位按它
    val column: Int, val row: Int, val slotIndex: Int,
    val x: Float, val y: Float,      // 世界坐标（dp）
    val width: Float, val height: Float,
)

/** 世界层的一边（按缝锚点切成 LEFT / RIGHT；横缝时是上 / 下）。 */
enum class BravaisHalf { LEFT, RIGHT }

/**
 * 一块墙 = 底板 + 磁贴，同在**一个世界层**，共享同一份 transform。
 * 底板在磁贴之下（z 序），但两者没有「层」的隔断——一起平移 / 缩放 / 倾斜。
 */
data class BravaisWorldHalf(
    val half: BravaisHalf,
    val plates: List<BravaisBlockPlate>,   // 透光档的实色底板（磁贴之下）
    val tiles: List<BravaisTile>,          // 磁贴 = 卡片
    val transform: BravaisWorldTransform,
)

/** 世界层 transform（bravaisFrame.computeBravaisFrame）：scale + translate + tilt。 */
data class BravaisWorldTransform(
    val scale: Float,                       // 相机缩放档位 × 用户倍率
    val x: Float, val y: Float,             // 平移（含让缝开口的半 GAP）
    val tiltDeg: Float,                     // 0 / -4 / -10
    val tiltPivotX: Float, val tiltPivotY: Float,  // 绕缝右缘、视口半高
)

/** 播放页背景协议（宿主，墙之下）。 */
fun occludesPlayerFor(look: LibraryWallLook, seamClear: Boolean): Boolean =
    look == LibraryWallLook.SOLID && !seamClear

fun opensBackdropFor(look: LibraryWallLook, seamClear: Boolean): Boolean =
    look != LibraryWallLook.SOLID || seamClear
```

**渲染层结构（Compose 对应）：**

```
BravaisStage
├─ 根节点（实色档：纯色底 + 两团光晕；透光档：background = 透明）
├─ 世界场（相机作用域，clip）
│   ├─ 世界层·左（Modifier.graphicsLayer：scale/translate/rotate）
│   │   ├─ 块底板（透光档，磁贴之下）
│   │   └─ 磁贴 × N
│   ├─ 世界层·右（同上）
│   └─ 空墙说明
├─ 缝 / 信息条（z 最高，浮层）
└─ StageChrome（返回 / 工具）
```

---

## 8. 耦合规范补充（并入 11 号 §7）

新增两条**禁止**（会出 bug 的耦合）：

| # | 禁止 | 后果 |
|---|---|---|
| B8 | 把「墙」和「卡片」拆成两个独立渲染层（背景 Box + 前景滚动列表） | 无法共享 transform，缩放 / 倾斜 / 相机平移对不齐 → 视觉撕裂 |
| B9 | 把播放页封面当「墙的背景图」塞进 bravais（氛围层做法） | 播放页与墙耦合成数据依赖，实色档也无法卸载 visualizer；破坏透光语义 |

新增一条**允许**（交互层需要）：

| # | 允许 | 说明 |
|---|---|---|
| A6 | stage 通过 `reportPlayerOcclusion` / `reportPlayerBackdrop` 回调与宿主播放页协作 | 这是 sonnet 既有的协议边界，墙与播放页唯一的耦合方式 |

---

## 9. 落地顺序修正（替换 11 号 §12 的 ⑤）

11 号把「bravais 墙面渲染」整体推迟为二期。本契约修正为：**⑤ 的渲染结构必须按本契约重写，且分两步：**

1. **⑤a 世界层骨架（本期可做）**：slot 网格 + 一个 `.lattice-world`（先单 half，无缝）+ 磁贴 content/wall/window 三面 + 根节点纯色底。这一步就能复现「图 3 有内容 / 图 1 空态」的**正确层级观感**（卡片与墙同平面，空槽发丝线）。
2. **⑤b 深水区（仍属二期）**：缝开合、左右两 half 分切、相机缩放 / 倾斜 / 翻牌、透光底板的 evenodd 挖洞、播放页遮挡协议对接。这些依赖世界层 transform 到位后才有意义。

> 关键顺序变化：**先做「同层」骨架，再谈缝和倾斜**。11 号先画「砖块墙」的路线作废——砖块墙本身就是一个错误的基础假设，往下做只会越错越多。

---

## 附：一页速查

```
层级（从后到前）：
  播放页(visualizer) → stage根节点(实色档画墙面底) → 世界场
    → 世界层(底板+磁贴 同层 共享transform) → 缝(z5) → chrome

墙 = slot 网格(128+8，块=12slot)，空槽=发丝线框；无砖块
卡片 = 磁贴 = slot 的四种面(content/wall/window/heading)
「叠加感」= 墙透光(solid 外) → 墙下播放页背景从窗洞透出
透光协议：occludesPlayerFor(solid&&!clear) / opensBackdropFor(!solid||clear)
世界层 transform：每帧直写 graphicsLayer(scale+translate+rotate)，不经过 React
```

---

## 10. 落地记录（v1.1，2026-12-04）

> 本节记录 ⑤a「世界层骨架」的实际落地与三处**登记偏差**。11 号 §13.5 判废的四个文件已按本契约重写。

### 10.1 交付清单

| 契约位置 | 交付 | 文件 |
|---|---|---|
| §2 slot 网格 + §3 四种面 | 度量 / 4 套模板 × 4 镜像 / 槽位坐标 / 无限拼贴 / 洗牌窗位 / 面规则（纯逻辑，可单测） | `domain/model/BravaisWall.kt` |
| §5 世界层 transform | `BravaisWorldTransform`（scale + translate + tilt，墙与磁贴共用一份） | 同上 |
| §7 渲染层结构 | 根节点底（实色档两团光晕）→ 块底板（evenodd 挖洞）→ 磁贴 → 手势 | `ui/feature/bravais/BravaisStage.kt` |
| §6 判废重写 | 删除砖块墙 `BravaisWallBackdrop.kt`、瀑布流 `FoliaMasonryWall.kt` | — |
| 外壳 | 墙面 + 竖栏（压在墙上）+ 空墙说明，去掉「氛围层」 | `ui/feature/bravais/BravaisHomeSurface.kt` |
| 自检 | 模板铺满 / 朝向稳定 / 拼贴覆盖 / 窗位前缀 / 缩放断点 / 透光面 | `domain/src/test/.../BravaisWallTest.kt` |

### 10.2 三处登记偏差（语义不变）

1. **只有一个世界层（左半）**。`left/right` 两半是按缝锚点切的，⑤a 没有缝，切成两半只会多一份同样的墙。
   `BravaisWorldHalf` 的模型已在 `BravaisWorldTransform` 之上留好，⑤b 加缝时按锚点分切即可，磁贴不用改。
2. **transform 落在布局换算里，而不是 `graphicsLayer`**。`screen = world × scale + pan` 对墙、底板、磁贴用同一个
   `BravaisWorldTransform`；把 scale 交给 `graphicsLayer` 会让整层先光栅化再缩放，文字发糊。⑤b 引入倾斜与相机补间时
   再换成 `graphicsLayer`（那时整层要一起转，文字清晰度让位于帧率）。
3. **CLEAR 档不画块底板**。源码里底板的洞是 evenodd 挖的，全透明档每张内容磁贴都是洞，底板等于没有；
   这一档的实际观感取决于墙下的播放页 visualizer，而原生目前还没有『透出来』的那一层（⑤b 的遮挡协议）。

### 10.3 不变量自检（对应 §8）

| 门禁 | 结果 |
|---|---|
| 墙与卡片是否共用一份 transform | 是：`buildPlan` 里磁贴与底板都走 `transform.screenX/Y`，没有第二套坐标 |
| 是否还有「背景墙 + 前景列表」两层 | 无：`BravaisWallBackdrop` / `FoliaMasonryWall` 已删除 |
| 是否把播放页封面当墙背景（B9） | 无：`BravaisStage` 不读任何封面当底图 |
| 是否还有砖块 / 砖缝 | 无：块 = 12 slot 模板，空槽是 1px 发丝线框 |
| 纯逻辑层是否混入 Compose | 0（`domain/model/BravaisWall.kt` 只有 kotlin.math） |

### 10.4 验收命令

```bash
export ANDROID_HOME=<sdk>
./gradlew :domain:test          # 新增 BravaisWallTest（11 个用例）
./gradlew :app:assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
```

### 10.5 与 sonnet 仍存的差距（⑤b）

| 项 | 现在 | sonnet |
|---|---|---|
| 缝 / 信息条 | 无 | 三级开口（full 300 / home 120 / spine 64）+ 8 种材质 + 边缘标签 |
| 世界层分切 | 单层 | 按缝锚点切左右（横缝切上下），各自让出半个开口 |
| 相机 | 只平移（拖动） | 平移 + 惯性 + 缩放档位 × 用户倍率 + 聚焦/海报让位 |
| 倾斜 | 无 | home 0° / collection −4° / poster −10°，绕缝右缘、视口半高 |
| 翻牌 / 入场 | 无（直接换内容） | 150+210ms 绕 Y 轴翻牌、整墙波次、降低动态效果改 180ms 淡入 |
| 透光底板 | 部分透明档已用 evenodd 挖洞 | 同 + 与窗同帧的聚焦让位（reflow） |
| 播放页遮挡 | 无 | `reportPlayerOcclusion` / `reportPlayerBackdrop` 对接宿主 visualizer |
| 聚焦卡 / 键盘走位 / 收藏眼 | 无 | 6×6 展开、方向键走位、批量选择 |

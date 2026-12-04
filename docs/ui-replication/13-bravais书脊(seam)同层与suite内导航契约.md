# 13 · bravais 书脊（seam）同层与 suite 内导航契约

> 状态：**待落地**（只写契约，未动代码）
> 前序：本契约修正 11 号的「左侧竖栏」与 12 号漏掉的「点歌单跳主题」两处，术语沿用 12 号（wall / 磁贴 / seam / 世界场）。
> 一句话：**左侧那个「书脊」不是侧边栏，是墙面裂开的一道缝（seam）；点歌单是在 bravais 这一套主题内部翻到 collection 那一层，不是在两套主题之间跳来跳去。**

---

## 0. 结论速览

| # | 你的判断 | 源码事实 |
|---|---|---|
| 1 | 左侧书脊要和下面的墙在一块 | 书脊 = **seam（信息条）**，从墙的竖向缝隙「裂开」，与墙**同一世界、同一材质、同一倾斜**。当前 `BravaisRail`（52dp 独立竖栏）是错误发明，判废。 |
| 2 | 点歌单应继续墙面，而不是跳网格 | surface（home / collection / artist / account）是**一套主题内部的层**，不是主题。bravais 声明了 collection，点歌单进入 bravais 的 collection 墙（-4° 倾斜），**不切 suite**。只有未声明的 surface（account）才回退 grid。 |

---

## 1. 两个认知错误 → 正确模型

### 1.1 「书脊」是墙的一部分，不是侧边栏

| 维度 | 错误（当前实现 / 旧理解） | 正确（sonnet） |
|---|---|---|
| 身份 | 独立竖栏 `BravaisRail`，压在墙上 | **seam**：墙裂开的缝，开口宽度就是缝宽 |
| 层级 | 墙 + 独立 rail 两个根 | root → field（墙）∥ seam（缝）∥ chrome，缝与 field 平级、同在 root 下 |
| 材质 | 自造透明/深色底 | 与墙同一份 **seam paper**（见 §5） |
| 变换 | 竖栏固定不参与 | 缝**随整层倾斜**（home 0° / collection -4° / poster -10°） |
| 内容来源 | 自造 `BravaisSection` 单字入口 | 缝里的 **tabs（首页页签）/ 竖排标题 / 元数据 / 工具**，全部来自 layer 的 `seam` 描述 |

### 1.2 导航是「套内切层」，不是「切主题」

| 维度 | 错误（当前实现） | 正确（sonnet） |
|---|---|---|
| 概念 | `Screen.Collection` 永远渲染 grid 的 `CollectionScreen` | surface 由 **active suite 的 registry** 解析 |
| 点歌单 | 跳去 grid 主题 | push `collection` surface → bravais 的 `BravaisCollection`（仍铺墙，-4°） |
| 切主题的时机 | （误以为）进歌单会切 | **只有**用户在设置里显式切 suite 时才切 |
| 未实现 surface | — | 才回退 grid（bravais 未声明 account） |

---

## 2. 源码证据链

### 2.1 缝与墙的层级（BravaisStage.tsx return，559–683 行）

```
<section class="lattice-root bravais-root">                    ← 根
  {backdropOpen && <div class="bravais-handoff-veil"/>}        ← 交接关窗（透光档墙下实色）
  <div class="lattice-field bravais-field">                    ← 世界场：接收相机手势
    <BravaisWall/>        ← 墙（左/右两半，底板 + 磁贴，随相机 transform）
    <BravaisWallHint/>    ← 空墙说明
  </div>
  <BravaisSeam/>                                               ← 缝：屏幕定位，随整层倾斜
  <BravaisStageChrome/>                                        ← 工具按钮
</section>
```

- 缝**不在世界场里**（不随相机平移/缩放），但与 field 平级、同在 root 下——所以它和墙**不是两层叠放**，而是墙的左缘「裂开」出的那道开口。
- 缝随整层倾斜：`bravais.css` 里 `.bravais-seam[data-bravais-seam-tilted]` 把 `transform-origin` 挪到 `0 var(--bravais-seam-tilt-bleed)`（屏幕原点 + 40vh 出血），与墙的倾斜绕**同一根轴**。

### 2.2 缝的三级开口（bravaisSeamLevel.ts）

```
full  = 完整信息条（集合页 300px / 首页窄缝 120px）
spine = 书脊（64px）
hidden = 折叠到屏幕侧边只剩悬浮标签
默认：宽屏 full，窄屏(<900px) spine
```

### 2.3 点歌单不切主题（entry.ts + suite.contract.ts）

- `suite.contract.ts`：`LibrarySurfaceId = 'home' | 'collection' | 'artist' | 'account'`。
- `entry.ts`：bravais 的 `surfaces = { home, collection, artist }`——**collection 就在 bravais 里**，点歌单由 `BravaisCollection` 渲染（仍铺墙，`BRAVAIS_TILT_DEG.collection = -4`），全程不碰 `switchLibrarySuite`。

---

## 3. seam（书脊）几何与档位

> 全部数值来自 `bravaisConstants.ts` / `bravaisSeamLevel.ts`（原型 `dev/prototypes/bravais`）。

| 常量 | 值 | 说明 |
|---|---|---|
| `cellSize` / `gap` | 128 / 8 | 与墙、Lattice 同一格（沿用 12 号） |
| `SEAM_FULL_WIDTH` | 300 px | 完整信息条（集合页） |
| `SEAM_HOME_WIDTH` | 120 px | 首页窄缝 |
| `SEAM_SPINE_WIDTH` | 64 px | 书脊 |
| `SEAM_ROW_FULL_HEIGHT` | 212 px | 横向缝：完整信息条 |
| `SEAM_ROW_HOME_HEIGHT` | 72 px | 横向缝：首页窄缝 |
| `SEAM_ROW_SPINE_HEIGHT` | 52 px | 横向缝：书脊 |
| `NARROW_VIEWPORT_PX` | 900 px | 窄于它默认收成书脊 |
| `TILT_DEG` | home 0 / collection −4 / poster −10 | 绕缝右缘 + 视口半高 |

**档位解析（纯规则，可直接单测）：**

```
resolveSeamOpenWidth(surface, level, axis='x'):
  hidden → 0
  spine  → axis=='y' ? 52 : 64
  full   → axis=='y' ? (home?72:212) : (home?120:300)

defaultSeamLevel(viewportWidth):
  viewportWidth < 900 ? spine : full

resolveSeamVariant(surface, level):
  hidden → none
  home   → (level==spine ? home-spine : home)
  其它   → (level==spine ? spine : full)
```

---

## 4. seam 内容规格（按 surface × 档位）

> 竖排一律 `writing-mode: vertical-rl`（右→左竖排）。「竖排标题字号」用同一算法收窄。

**竖排标题字号算法：**

```
verticalTitleSize(title, base, min) = max(min, min(base, round(320 / max(1, title.length))))
```

### 4.1 首页窄缝（`home`，120px）

```
Column(居中, gap 18, padding 上22 左右10)
├─ 页签 tabs（竖排，gap 8）
│    font 14 / 700 / letter-spacing 0.2em / writing-mode vertical-rl
│    选中：主色字 + currentColor 14% 底
│    禁用：opacity 0.35
├─ Spacer(weight 1)
└─ 工具图标列（底部：搜索 / 设置 / ⋯ / 展开）
```

- 页签来自 `homeModel`：歌单 / 电台 / 专辑 / 探索 / 本地 / Navidrome（文案走 i18n，**不在 UI 里写死**）。
- `home-spine`（64px）是同一套内容的紧凑版：gap 12、padding 上16 左右8、字号 12、letter-spacing 0.1em。

### 4.2 集合 · 完整信息条（`full`，300px）

```
Column(gap 14, padding 上22 左右22)
├─ 面包屑 crumbs（font 11 / letter-spacing 0.08em）+ 返回(32×32 圆)
├─ 过滤输入位（filter，可选）
├─ 标题区域（整块 = 「收起信息条」按钮）
│    上引号 ”（靠右）· 竖排大标题 · 下引号 “（靠左）
│    竖排大标题：font-weight 800 / letter-spacing 0.04em / vertical-rl
│    字号 = verticalTitleSize(title, 52, 26)
│    引号 font 28 / line-height 0.6 / opacity 0.35
├─ 分隔线 rule
├─ 元数据 meta（竖排 font 11 / letter-spacing 0.1em）
└─ 播放全部 / 随机 / 加入队列
```

### 4.3 集合 · 书脊（`spine`，64px）

```
Column(居中)
├─ 返回 back（32×32 圆，bg white 8%，日光 black 5%）
├─ 折叠 fold（36×36 圆角 12）
├─ 竖排标题（verticalTitleSize(title, 30, 18)，点它展开回 full）
├─ 计数 count（竖排 font 11）
├─ 过滤图标（有 query 时强调色）
├─ Spacer(weight 1)
├─ 播放 play（随机 shuffle 随播放出现）
└─ 展开 expand
```

---

## 5. seam 材质与排版 Token

| Token | 值 |
|---|---|
| seam paper（纸色） | `color-mix(bg 90%, text 10%)`（`--bg-color` / `--text-primary`） |
| 透光档纸 | `color-mix(bg 80%, transparent)`（`is-see-through`） |
| 阴影 | `0 24px 64px rgb(0 0 0 / 42%)`（日光 `rgb(42 35 27 / 18%)`） |
| 图标按钮 | 36×36，圆角 12，hover：border `currentColor 26%` + bg `16%`，图标 16×16 |
| 返回按钮 | 32×32 圆 999，bg `white 8%`（日光 `black 5%`） |
| 页签选中 | 主色字 + `currentColor 14%` 底，圆角 12 |

> 「始终透明」缝的纱 + 横条不透明等材质规则已在 12 号 §10.2 记过，本轮只需竖缝的纸色与阴影，其余不重复。

---

## 6. 渲染层级结构（Kotlin 落地映射）

```
Box(modifier = fillMaxSize)                       // root
├─ Box(lattice-field)                             // 世界场：BravaisWall（12 号已落地）+ 空墙说明
│     .graphicsLayer { 相机 transform }           // 相机 = 平移 + 缩放，不含倾斜
├─ BravaisSeam(level, variant, content)           // 缝：屏幕定位，左缘 x=0，宽 = 开口宽度
│     .graphicsLayer { 整层倾斜 tilt }            // 与墙共享同一个 tilt（绕缝右缘 + 视口半高）
└─ BravaisStageChrome                             // 工具按钮（悬浮）
```

**关键约束（这一版要遵守，避免重蹈 12 号的「两层叠放」）：**

1. 缝的倾斜与墙的倾斜是**同一个值**（同一处 `resolveBravaisTiltDeg(surface)`），不是各算各的。
2. 缝**不**进世界场（不随相机平移/缩放）；但缝的**开口宽度**影响墙的排版（墙左半让出开口，见 12 号 §7）。
3. 缝的内容（页签 / 竖排标题 / 工具）**只从 layer.seam 描述读**，UI 组件不自己发明入口。

---

## 7. suite 内导航（surface 路由）

### 7.1 概念

```
active suite（全局，用户在设置里选）
  └─ 导航栈（screen 层）：
        home      → bravais 首页墙（0°）
        collection → bravais 集合墙（-4°）
        artist    → bravais 歌手墙（海报）
        account   → 未声明 → 回退 grid
```

### 7.2 落地点

- `MainActivity` 的 `Screen.Collection` 不再无条件渲染 `CollectionScreen`（grid）。
- 改为：`when (activeSuite) { BRAVAIS -> BravaisCollectionScreen; GRID -> CollectionScreen }`。
- 首页 `HomeScreen` 已有 suite 分流（12 号），`onOpenCollection` 保持同一套回调，**只换 collection 那一屏的渲染器**。
- 切 suite 的唯一入口仍是 `LibrarySuiteViewModel.select()`（11 号已落地），导航永不写它。

---

## 8. 判废清单

| 文件 / 概念 | 处置 |
|---|---|
| `BravaisRail.kt`（52dp 独立竖栏） | **删除**，由 `BravaisSeam` 取代 |
| `BravaisSection` 单字入口（歌/推/专/本/… 自造） | **删除**，页签来自 homeModel 的 tabs |
| `RailGlyph` 圆形色块选中样式 | **删除**，改成缝内 tabs 竖排样式 |
| `MainActivity.Screen.Collection` 恒渲染 grid | **改**：按 active suite 路由（§7.2） |
| 竖栏 `statusBarsPadding/navigationBarsPadding` 自让开 | 缝的底距走播放条安全区（`bottomPx`），不是竖栏自己猜 |

---

## 9. 耦合禁令（追加到全局禁令表）

- **B10**：书脊（seam）不得独立于墙渲染成侧边栏——必须从墙裂开、与墙同材质、共享同一份倾斜；缝内容只读 `layer.seam`。
- **B11**：surface 导航不得切 suite——suite 全局 active，导航只在当前 suite 内切 surface；`onOpenCollection` 只换 collection 渲染器，不写 suite 状态。
- （沿用）B9：不得把播放页封面当墙背景图；B8：不得拆成「背景墙 + 前景列表」两层。

---

## 10. 落地顺序

1. **缝同层骨架**：`BravaisSeam`（三个档位 + 变体 + 竖排标题 + 页签竖排 + 材质），与 12 号的墙共用 `resolveBravaisTiltDeg`。
2. **surface 路由**：`MainActivity` 按 active suite 渲染 collection；`BravaisCollectionScreen`（复用 12 号的墙，tilt=-4°）。
3. **数据接缝**：homeModel 的 tabs / 集合的 title·meta·tracks 投影进 `layer.seam`（11 号 Wall Look + 12 号 BravaisWall 之上）。
4. **细节对齐**：竖排字号算法、引号对角、计数、播放/随机/展开、折叠标签（hidden 悬浮恢复）。
5. **验收**：手机竖屏默认 spine（64px 书脊）→ 点它展开 full → 点歌单墙 −4° 倾斜且仍在 bravais。

> 倾斜、缝开合动画、翻牌等动效参数见 05 号文档；本契约只钉「层级 + 几何 + 路由」，动效不在这里展开。

---

## 11. 落地记录（v1.1，2026-12-04）

> 本节记录 §10 五步的实际落地、四处**登记偏差**与验收结果。判废清单 §8 已全部执行。

### 11.1 交付清单

| 契约 | 落地 | 文件 |
|---|---|---|
| §3 档位 / 宽度 / 倾斜 | 纯规则（含窄屏系数、竖排字号、surface 路由） | `domain/model/BravaisSeam.kt` |
| §4 / §5 缝的三套内容与材质 | 首页窄缝 / 书脊 / 完整信息条 + 竖排文字 | `ui/feature/bravais/BravaisSeam.kt` |
| §6 同层渲染 | 缝与墙在同一个旋转层里，墙从缝右缘起铺；缝的投影落在墙上 | `ui/feature/bravais/BravaisStage.kt` |
| §7 suite 内导航 | `Screen.Collection` 按 active suite 分流到 `BravaisCollectionScreen` | `MainActivity.kt` |
| §7 集合墙 | 曲目磁贴 + 集合缝（标题 / 计数 / 播放 / 随机），tilt −4° | `ui/screen/home/BravaisCollectionScreen.kt` |
| §8 判废 | 删除 `BravaisRail.kt`、`BravaisSection.glyph`、`RailGlyph` 圆点选中 | — |
| 自检 | 缝宽 / 档位 → 变体 / 竖排字号 / 倾斜 / 路由 | `domain/src/test/.../BravaisSeamTest.kt` |

### 11.2 四处登记偏差

1. **窄屏缝宽 ×0.5（§3 的 300/120/64 是桌面稿尺寸）。**
   参考视频 576×1280（设备约 393dp 宽）实测：书脊 88 设备 px ≈ **32dp**（= 64/2），
   展开后的信息条约 231px ≈ **150dp**（= 300/2）。所以加 `NARROW_SCALE = 0.5f`，
   否则 64dp 在手机上占到 16%，比原版胖一倍。宽屏仍用原值。
2. **倾斜由「墙 + 缝」共用一个旋转层，而不是缝单独 transform。**
   §6 写的是给缝单独 `graphicsLayer { tilt }`；实现上把整层（世界场 + 缝）放进同一个
   `rotationZ`，绕 `(缝右缘, 视口半高)` 旋转——这才是「同一份倾斜」最不容易写错的形式
   （两个 transform 各算各的，迟早会出现缝和墙错位的 bug）。
   倾斜后四角会露底：只给**世界场**补 1.12 倍放大（锚点仍是缝右缘），缝本身不放大。
3. **缝是「墙让出开口」而不是「墙从缝下穿过」。**
   §6.2 明确墙左半让出开口，所以缝下面是舞台底色而不是封面。
   参考视频里缝是玻璃、透出模糊封面——那层是 stage 的播放页 backdrop，
   属 12 号 §10.5 的 ⑤b，本轮没有（缝纸仍是 86% 不透明的主题纸）。
4. **页签 4 个而不是 7 个。**
   视频里是 `歌 推 专 本 A 听 模`（含在线音源 / 本机 / 模式），本构建只有
   歌单 / 专辑 / 文件夹 / 歌手 四组本地数据。页签由 `BravaisSection` 投影，
   文案不再自造单字，新增分组只要加一条投影。

### 11.3 不变量自检（对应 §9）

| 门禁 | 结果 |
|---|---|
| 缝是否独立于墙渲染（B10） | 否：缝在 `BravaisStage` 的世界层容器内，与墙共用同一个 `rotationZ` |
| 缝内容是否读 `layer.seam`（B10 后半） | 是：`BravaisSeamModel` 由 screen 从 homeModel / card 投影，组件不自造入口 |
| 导航是否写 suite（B11） | 否：`AppNav` 只读 `suiteViewModel.active`；切 suite 的唯一入口仍是设置页 |
| 是否还有 `BravaisRail` / 自造单字 | 0 命中（文件已删除） |
| 纯逻辑层是否混入 Compose | 0（`domain/model/BravaisSeam.kt` 只有 kotlin.math） |

### 11.4 验收

```bash
./gradlew :domain:test        # BravaisSeamTest（9 个用例）+ BravaisWallTest（11 个）
./gradlew :app:assembleDebug  # app/build/outputs/apk/debug/app-debug.apk
```

手机竖屏（<900dp）默认书脊 32dp → 点「展开」到 150dp 信息条 → 点歌单：
仍是墙面、整层 −4°、缝变成完整信息条（标题 + 计数 + 播放/随机），返回回到首页墙。

### 11.5 与 sonnet 仍存的差距（⑤b / 后续）

| 项 | 现在 | sonnet |
|---|---|---|
| 缝的玻璃 | 86% 不透明主题纸 | 透出 stage backdrop（模糊封面） |
| 缝的手势 | 只能点按钮 | 拖缝边缘改宽度、折叠成侧边悬浮标签 |
| 折叠档（hidden） | 规则已实现，UI 未接 | 侧边只剩悬浮标签，点它恢复 |
| 信息条内容 | 标题 / 计数 / 播放 / 随机 | 面包屑、过滤输入、元数据、加入队列、折叠标签 |
| 三层（home / collection / poster） | home + collection | 还有 poster（−10°、缝折叠、整面海报墙） |

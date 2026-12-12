# 爆炸特效 API

## 普通榴弹／破片预设

`ExplosionEffects.fragmentation(vacuum, zeroGravity)` 是与大火球高爆效果独立的普通榴弹预设。
中心闪光尺寸参数为 1.05，持续 4 tick，并配至多 3 个短促的橙色火团；近景以 32 个非发光金属破片为主，
搭配 6 个极短的细小火星，简化版保留 12 个破片和 2 个火星。不播放大火球、热晕、星芒、长拖尾或大范围冲击环。
破片初速为 30–46，寿命为 4–7 tick；相较初版提高约 4–5 倍初速并缩短寿命，避免漂浮、缓慢散开的观感。
靠近碰撞面时选择 `fragmentation_surface`：闪光沿真实碰撞面定向，镜头斜视或翻滚不会使贴片旋转进墙里。
小火团在表面外侧留出贴片半径所需的空间，沿法线向外喷出，碰到其他方块即消失；破片仍从原爆点飞散。
Photon 绘制顶点使用 `±size`，而粒子碰撞盒使用 `size/2`；外侧间距按实际绘制半对角线计算，不能按碰撞盒估算。
接触检测只查询已加载碰撞形状，八个贴墙组合与八个空爆组合使用相同画质和环境规则。
有大气时另有至多 3 个很小的灰烟团，真空中不播放烟雾；失重时运动层不施加重力。
它与高爆效果共用距离、画质和同屏播放预算，无 Photon 或超出预算时仅回退为少量原版细小火星。

```java
var visual = ExplosionEffects.fragmentation(vacuum, zeroGravity);
// 和高爆一样，传给原版爆炸的两个视觉参数；伤害、声音和方块交互仍由调用方选择。
```

无参 `fragmentation()` 默认有大气、有重力；实际武器需传入爆点环境。
战斗模组为后续 HES／榴弹提供 `GrenadeExplosionVisuals.at(serverLevel, impactPosition)`，读取局部氧气和重力区域。
目前尚未实现 HES 的弹体和发射逻辑，此接口不自动将已有导弹改成榴弹。

预览（只播放视觉）：

```text
/particle next_boundary_cornerstone:fragmentation ~ ~1 ~ 0 0 0 0 1 force
/particle next_boundary_cornerstone:fragmentation{vacuum:true,zero_gravity:true} ~ ~1 ~ 0 0 0 0 1 force
```

生成器基于现有高爆导出资源中的合法发射器结构，独立生成破片资源，不重写高爆预设。
在 `tools/photon/gen` 下运行（JDK 21 或更新版本）：

```powershell
javac -encoding UTF-8 -d . Nbt.java Gen.java Verify.java FragmentationGen.java FragmentationVerify.java
java -cp . FragmentationGen ..\..\..
java -cp . FragmentationVerify ..\..\..
```

输出 `fragmentation[_surface][_vacuum][_lite][_zero_g]` 十六个主体、四个烟雾资源、同名 Photon 工程及金属破片贴图。
验证包含工程／导出一致、贴图引用、闪光与火团大小／寿命、破片速度／寿命与占比、无长拖尾和真空／失重参数。

## 高爆预设

基石 0.0.6-test 提供 `cn.rbq108.nextboundarycornerstone.api.ExplosionEffects.highExplosive()`。
请在粒子注册完成后的游戏逻辑里调用。返回值可用于原版爆炸包和粒子包，特效会根据每位客户端的距离、粒子设置和同屏负载降级。

## 与爆炸一起播放

在服务端命中时，把同一个粒子传给原版爆炸的小型和大型特效参数。调用方选择爆炸威力、声音和方块交互模式。

```java
var effect = ExplosionEffects.highExplosive();
level.explode(projectile, null, null, x, y, z, 2.0F, false,
        Level.ExplosionInteraction.NONE, effect, effect, SoundEvents.GENERIC_EXPLODE);
```

## 单独播放

```java
level.sendParticles(ExplosionEffects.highExplosive(), x, y, z, 1, 0, 0, 0, 0);
```

也可用 `/particle next_boundary_cornerstone:high_explosive ~ ~1 ~ 0 0 0 0 1 force` 预览。
这一用法只播放画面，使用原版粒子包的送达规则。

## 编辑与客户端

基石客户端可单独安装 Photon Editor 2.2.8 和 LDLib2 2.2.42。开发环境将这两个模组放进 `run/mods`，用
`bash gradlew runClient` 启动，进入创造模式单人世界后运行 `/photon_editor`。
源工程位于 [tools/photon](../tools/photon)，导出资源位于
[assets/next_boundary_cornerstone/fx](../src/main/resources/assets/next_boundary_cornerstone/fx)。
两档工程使用相同的基石贴图。导出更新后需重载客户端资源。
同一客户端最多同时播放四个 Photon 前景爆炸。近景爆炸开始后八 tick 内，周围三格内的新爆点优先使用简化版，
以限制半透明烟雾的重叠。

联机时 Photon 由各客户端自行安装。基石在客户端将 Photon 2.2.8 的命令通道设为可选，
因此带 Photon 的客户端可以连接只运行基石的服务端。未安装 Photon 的客户端会使用轻量的原版爆点。
附属模组依赖基石并调用上述接口即可，Photon 和 LDLib2 只参与基石的可选客户端渲染。

## 环境差分与连射

普通 API `highExplosive()` 保留原有粒子 ID；它只携带类型，客户端默认按有大气、有重力播放，
在 `next_boundary_industry:space` 中按真空、失重播放。它无法识别维度内的局部环境区域。
实际武器应在服务端按**爆点位置**读取环境，使用带参数的 API：

```java
var visual = ExplosionEffects.highExplosive(vacuum, zeroGravity,
        Optional.of(ResourceLocation.fromNamespaceAndPath("next_boundary_fighting", "high_explosive_debris")));
// 不需要弹体碎屑时，第三个参数使用 Optional.empty()。
```

该 API 使用 `high_explosive_context` 粒子，在原版粒子/爆炸包内携带真空、失重两个独立标志和可选碎屑资源 ID，
不依赖玩家穿戴背包或观察者的位置。服务器和客户端需使用支持该粒子的新版本基石。
战斗模组导弹从工业模组的氧气区域和重力区域读取环境：主世界重力区域代表失重区，太空中则代表人工重力区；
主世界氧气命令区域代表真空，太空中则按区域内实际气压判断是否有大气。

- 有重力：拖尾火星、金色拉丝和弹体碎屑受向下重力影响。
- 失重：所有运动层重力为零，没有下坠和热浮升；有初始向下速度的碎屑仍可向下飞行。
- 真空：运动层关闭空气阻力，去掉上升烟雾、漂浮余烬和冲击壳，火团更短促地向外扩张。
- 大气：保留火球、热晕、白热闪光、星芒、金色拉丝和拖尾火星；烟雾与缓慢余烬独立播放。

近景版和简化版均保留拖尾火星（分别 16 / 6 个），不会因切换简化版而整层消失。
同一爆点三格内的近景抑制只持续 8 tick（正常速度约 0.4 秒），不再持续到烟雾消失。
前景最多 4 个爆炸，短时间内最多 2 个近景；烟雾另有 4 个名额，超出时终止最旧烟雾。
弹体碎屑和表面尘屑与主体共用同一个前景名额。距离、粒子设置和原版回退仍然生效。

## 地面与表面效果

主体资源中不再包含固定高度的水平冲击环。
有大气时，客户端向下检测 2.5 格内的碰撞表面，仅在朝上的地面播放透明度混合的土色尘浪；
尘浪位于表面上方少许，不发光。空爆不播放它。
真空中不播放冲击环，改为检测六个轴向 1.5 格内的最近表面，沿该表面法线喷射短寿命尘屑；
空旷真空中没有表面尘屑。检测使用已加载区块，不请求远端区块。
尘屑目前使用统一灰褐色贴图，未按被击中方块的材质染色。

## 资源与编辑

基石的主体有大气/真空、近景/简化、有重力/失重八个组合。
命名顺序是 `high_explosive[_vacuum][_lite][_zero_g]`，烟雾、地面尘浪和表面尘屑则各自独立。
附属模组拥有弹体碎屑；碎屑 ID 同样按 `base[_vacuum][_lite][_zero_g]` 选择，缺少碎屑资源不会阻止主体播放。
战斗模组的导弹碎屑位于它自己的 `assets/next_boundary_fighting/fx/`，没有重新放回基石。
辉光依赖 Photon 的 `enable_bloom`；关闭时仍能播放，但没有泛光。

调试环境标志可使用：

```text
/particle next_boundary_cornerstone:high_explosive_context{vacuum:true,zero_gravity:true,debris:"next_boundary_fighting:high_explosive_debris"} ~ ~1 ~ 0 0 0 0 1 force
```

## 重新生成

在基石的 `tools/photon/gen` 下使用 JDK 21 或更新版本：

```powershell
javac -encoding UTF-8 -d . Nbt.java Gen.java Verify.java
java -cp . Gen ..\..\.. orig\high_explosive.fx ..\..\..\..\next_boundary_fighting
java -cp . Verify ..\..\.. ..\..\..\..\next_boundary_fighting
```

生成器第三个参数为战斗模组目录；省略时只生成基石资源。
输出 `.fx`（gzip NBT）及同名 `.fxproj`（未压缩 NBT），两份数据相同；固定种子保证可重复生成。
`Verify` 检查工程/导出一致、贴图引用、UUID、失重重力、真空阻力、简化版火星及主体无冲击环。
在 Photon 编辑器中手改工程后须重新导出 `.fx` 并重载资源；再运行生成器会覆盖手动修改。

生成器必须使用原始备份 `orig/high_explosive.fx`，不能使用输出目录中的新版本。
`orig/` 和 `.class` 均不入库。新检出缺少备份时，可从重做前的提交恢复：

```powershell
$templateRoot = (Resolve-Path ..\..\..).Path
New-Item -ItemType Directory -Force orig | Out-Null
$templateArchive = Join-Path (Get-Location) 'orig\templates.zip'
git -C $templateRoot archive --format=zip --output=$templateArchive 39ea55863813b0329268a367ef668098e47d2bbd src/main/resources/assets/next_boundary_cornerstone/fx
Expand-Archive -LiteralPath $templateArchive -DestinationPath orig\snapshot -Force
Copy-Item orig\snapshot\src\main\resources\assets\next_boundary_cornerstone\fx\*.fx orig\
```

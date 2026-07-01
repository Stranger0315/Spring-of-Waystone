# Spring of Waystone

一个基于 [Waystones](https://www.curseforge.com/minecraft/mc-mods/waystones) 传送石碑的附属模组，为传送石碑增加保护光环和可扩展的中继节点网络。

## 特性

### 保护光环
- **生命恢复**：石碑周围 3×3×3 区域内玩家持续获得生命恢复效果
- **禁止怪物生成**：石碑周围 11×11×11 区域内怪物无法生成
- **怪物排斥**：保护区外的怪物会被推开，无法靠近石碑

### 中继节点网络
- **中继节点方块**：无 GUI 的功能性方块，用于扩展保护范围
- **石碑控制杖**：无耐久限制的工具，用于建立节点连接
- **连接规则**：
  - 石碑到首个中继节点：最大 16 格
  - 中继节点之间：最大 8 格
  - 每个方向最大深度：3 层
- **动态范围**：根据连接的中继节点自动计算最小包围圆，动态扩展保护范围

### 可视化
- 右键石碑/中继节点预览保护边界
- 连接成功时自动显示更新后的边界粒子
- 火焰粒子标记怪物保护区，绿色粒子标记生命恢复区

## 依赖

| 模组 | 版本 | 说明 |
|------|------|------|
| [Balm](https://www.curseforge.com/minecraft/mc-mods/balm) | 21.0.45+ (1.21.1 NeoForge) | 前置 |
| [Waystones](https://www.curseforge.com/minecraft/mc-mods/waystones) | 21.1.34+ (1.21.1 NeoForge) | 前置 |

## 安装

1. 安装 **Minecraft 1.21.1** 和 **NeoForge 21.1+**
2. 下载并安装 [Balm](https://www.curseforge.com/minecraft/mc-mods/balm) 和 [Waystones](https://www.curseforge.com/minecraft/mc-mods/waystones)
3. 将本模组的 jar 文件放入 `mods` 文件夹

## 使用方法

### 基本操作
| 操作 | 说明 |
|------|------|
| 右键传送石碑 | 预览当前保护边界（粒子效果） |
| Shift + 右键传送石碑 | 将石碑坐标绑定到控制杖 |
| 右键中继节点 | 将中继节点连接到已绑定的石碑 |

### 连接中继节点
1. 放置一个传送石碑
2. 手持**石碑控制杖**，**Shift + 右键**石碑进行绑定
3. 在 16 格内放置**中继节点方块**
4. 右键中继节点完成连接
5. 可以继续连接更多中继节点（节点间最大 8 格，深度最多 3 层）

### 绑定中继节点
- **Shift + 右键**已连接的中继节点将其绑定
- 再右键另一个未连接的中继节点建立连接

## 合成配方

### 中继节点
| 材料 | 位置 |
|------|------|
| 紫水晶碎片 | 第一行中间 |
| 石砖 ×2 | 第二行左右 |
| 末影珍珠 | 正中心 |
| 黑曜石 ×3 | 第三行全部 |

### 石碑控制杖
| 材料 | 位置 |
|------|------|
| 紫水晶碎片 | 第一格 |
| 回响碎片 | 第二格 |
| 烈焰棒 | 第三格 |

## 配置

配置文件位于 `config/waystone-common.toml`：

| 配置项 | 默认值 | 说明 |
|--------|--------|------|
| `baseMonsterRadius` | 11 | 基础怪物保护半径 |
| `baseHealRadius` | 3 | 基础生命恢复半径 |
| `regenAmplifier` | 4 | 生命恢复效果等级（4 = 恢复 V） |
| `repelStrength` | 0.15 | 怪物排斥力度 |
| `regenIntervalTicks` | 20 | 恢复检查间隔（tick） |

## 开发

```bash
# 克隆仓库
git clone https://github.com/Stranger0315/Spring-of-Waystone.git

# 构建
./gradlew build

# 运行测试客户端
./gradlew runClient
```

### 开发环境
- Minecraft 1.21.1
- NeoForge 21.1.233
- Java 21
- Gradle 9.2.1

## 许可

MIT License

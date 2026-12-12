# Tmusic

Minecraft 游戏内音乐播放器，支持音乐室同步收听与全服点歌。

本项目是 [Concerto](https://github.com/GregTaoo/Concerto) 的深度修改版。因为改动量过大（客户端界面、服务端点歌与审核流程、权限与封禁系统等均作了重写），已不适合作为原项目的普通补丁存在，故以新名称独立分发。

## 致谢

- 原作者：GregTao，项目地址 https://github.com/GregTaoo/Concerto
- 本修改版作者：tcs，源码地址 https://github.com/TaCraft-Sociality/Tmusic
- 酷狗音乐支持由 ming-sc 贡献
- 感谢原项目的赞助者与贡献者

本项目沿用原项目的 [GPL-3.0 协议](LICENSE)。原项目的版权声明与许可条款保留在 LICENSE 中，未作删改。

## 与原版的区别

- 移除客户端本地登录，歌曲搜索与点歌全部走服务端
- 点歌默认全服共享，无需邀请或权限
- 全服共享歌单：玩家提交歌曲，管理组审核通过后加入
- 封禁管理：可禁止指定玩家点歌和投票切歌
- 界面与命令大幅精简

## 支持的平台与版本

Fabric 客户端支持 Minecraft 26.3 与 26.4，分别使用 `Tmusic-mc26.3-fabric` 与 `Tmusic-mc26.4-fabric`。版本共用 core 及大部分 common 源码；仅 `versions/common/<版本>/` 中 34 个界面/命令文件按版本区分。其他加载器仍按原有分支构建。

## 源码结构

- `core/`：平台无关的播放、配置、网络与资源。
- `common/`：共享客户端逻辑（50 个文件）。
- `versions/common/26.3/`、`versions/common/26.4/`：各自 34 个版本相关源码文件，构建时分别覆盖进对应 Fabric 模块。
- `fabric-26.3/`、`fabric-26.4/`：两个独立 Fabric 入口模块，生成各自的 jar。

## 安装

- 客户端：Minecraft 26.3 安装 `Tmusic-mc26.3-fabric`；26.4 安装 `Tmusic-mc26.4-fabric`
- 其他加载器：沿用原分支产物

## 服务端配置

Cookie、空闲歌单、权限等配置位于 `Tmusic/` 目录。服务端需要配置网易云 Cookie 才能搜索与点歌。

主要命令：

```
/tmusic-server reload
/tmusic-server reload-cookie
/tmusic-server freetime add <链接>
/tmusic-server freetime list
/tmusic-server freetime update <组ID>
/tmusic-server freetime clear
/tmusic-server freetime clearshared
/tmusic-server add permban|permverify|permall <玩家>
/tmusic-server remove permban|permverify|permall <玩家>
```

## 许可

基于 GNU GPL v3.0 发布，完整条款见 [LICENSE](LICENSE)。本 modifications 与原作者无关，原作者不对本修改版承担责任。

未经授权不得在付费或商业平台发布。使用者需自行遵守各音乐平台的服务条款，因使用产生的侵权责任自负。

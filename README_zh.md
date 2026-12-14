<div align="center">
  <img src="src/main/resources/assets/flashbackexportextras/icon.png" width="128" alt="Totem Doll icon">
  <h1>Flashback Export Extras</h1>
  <p>
    Flashback Export Extras 是一个 Fabric 模组扩展，用于增强 Flashback 的 Minecraft 回放导出功能。
  </p>
</div>

[English](README.md) | 中文

## 功能简介

- 导出深度图。
- 导出包含颜色和 `Depth.Z` 通道的多层 OpenEXR。
- 可导出场景线性 HDR 颜色，用于 OpenEXR 后期处理。
- 在安装 HDR mod 时可以导出 HDR10 视频。
- 可以用 GLB、USDA、JSON、JSX 和 Lua 格式导出摄像机路径，供 Blender、After Effects 与 Fusion 使用。

OpenEXR 输出主要用于 Blender、After Effects 等软件进行合成和后期处理。颜色、深度和摄像机路径按照相同的帧编号导出，便于逐帧匹配。

## Flashback 依赖

- Minecraft 1.21–1.21.11：Flashback 0.39.10 或更新的 0.39.x 版本。
- Minecraft 26.1–26.2：Flashback 0.43.6 或更新的 0.43.x 版本。

请安装与 Minecraft 版本对应的 Flashback 文件。更早的 Flashback 版本不再受支持。
